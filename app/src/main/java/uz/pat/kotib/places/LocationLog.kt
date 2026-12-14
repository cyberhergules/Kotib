package uz.pat.kotib.places

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.SavedPlace
import uz.pat.kotib.data.Visit
import uz.pat.kotib.util.Perms
import uz.pat.kotib.util.Prefs
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Yurgan joylar tarixi. Har ~15 daqiqada joylashuv olinadi (tejamkor rejim).
 * Manzillarimdan biriga yaqin bo'lsa — o'sha nom, aks holda tuman/shahar.
 * Bir joyda turgan vaqt bitta yozuv bo'ladi (kelgan — ketgan), shuning uchun baza deyarli o'smaydi.
 */
object LocationLog {

    private const val WORK = "location_log"

    /** Bitta yozuv bazada taxminan shuncha joy egallaydi (indeks bilan) */
    const val BYTES_PER_VISIT = 120

    fun schedule(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        if (!Prefs(ctx).placeLog) {
            wm.cancelUniqueWork(WORK)
            return
        }
        wm.enqueueUniquePeriodicWork(
            WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<LocationLogWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    fun distance(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Float {
        val r = FloatArray(1)
        Location.distanceBetween(aLat, aLng, bLat, bLng, r)
        return r[0]
    }

    fun nearest(places: List<SavedPlace>, lat: Double, lng: Double): SavedPlace? =
        places.map { it to distance(lat, lng, it.lat, it.lng) }
            .filter { (p, d) -> d <= p.radius }
            .minByOrNull { it.second }?.first

    /** Tuman yoki shahar nomi (internet bo'lmasa — null) */
    @Suppress("DEPRECATION")
    fun district(ctx: Context, lat: Double, lng: Double): String? = try {
        val a = Geocoder(ctx, Locale("uz")).getFromLocation(lat, lng, 1)?.firstOrNull()
        listOfNotNull(a?.subLocality ?: a?.subAdminArea, a?.locality ?: a?.adminArea)
            .distinct().joinToString(", ").ifBlank { null }
    } catch (_: Exception) {
        null
    }

    @SuppressLint("MissingPermission")
    private suspend fun location(ctx: Context): Location? = suspendCancellableCoroutine { cont ->
        try {
            LocationServices.getFusedLocationProviderClient(ctx)
                .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        } catch (_: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }

    suspend fun tick(ctx: Context) {
        if (!Prefs(ctx).placeLog || !Perms.fineLocation(ctx)) return
        val loc = location(ctx) ?: return
        val now = System.currentTimeMillis()
        val dao = AppDb.get(ctx).dao()
        val all = dao.savedPlacesNow()
        // 1 km ichidagi barcha manzillarim — "shu yerda bo'ldim"
        val near = all.filter { distance(it.lat, it.lng, loc.latitude, loc.longitude) <= it.radius }
        if (near.isNotEmpty()) dao.touchPlaces(near.map { it.id }, now)
        val place = nearest(all, loc.latitude, loc.longitude)
        val last = dao.lastVisit()
        // Shu joyda hali ham turibman — oxirgi yozuvni uzaytiramiz
        if (last != null && now - last.end < 45 * 60_000L) {
            val same = if (place != null) last.placeId == place.id
            else last.placeId == null && distance(last.lat, last.lng, loc.latitude, loc.longitude) < 400
            if (same) {
                dao.extendVisit(last.id, now)
                return
            }
        }
        val label = place?.name ?: district(ctx, loc.latitude, loc.longitude)
            ?: String.format(Locale.US, "%.4f, %.4f", loc.latitude, loc.longitude)
        dao.insertVisit(Visit(placeId = place?.id, label = label, lat = loc.latitude, lng = loc.longitude, start = now, end = now))
    }
}

class LocationLogWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        LocationLog.tick(applicationContext)
        return Result.success()
    }
}
