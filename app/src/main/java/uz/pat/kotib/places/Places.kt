package uz.pat.kotib.places

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.util.Notifier
import uz.pat.kotib.util.Perms

object GeoManager {

    private fun pi(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 0, Intent(ctx, GeofenceReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

    /** Barcha faol joy eslatmalarini qayta ro'yxatdan o'tkazadi */
    @SuppressLint("MissingPermission")
    suspend fun registerAll(ctx: Context) {
        val app = ctx.applicationContext
        val client = LocationServices.getGeofencingClient(app)
        val places = AppDb.get(app).dao().activePlacesNow()
        try {
            client.removeGeofences(pi(app))
        } catch (_: Exception) {
        }
        if (places.isEmpty() || !Perms.fineLocation(app) || !Perms.bgLocation(app)) return
        val fences = places.take(90).map { p ->
            Geofence.Builder()
                .setRequestId(p.id.toString())
                .setCircularRegion(p.lat, p.lng, p.radius)
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                .build()
        }
        val req = GeofencingRequest.Builder()
            .setInitialTrigger(0)
            .addGeofences(fences)
            .build()
        try {
            client.addGeofences(req, pi(app))
        } catch (_: Exception) {
        }
    }

    /** Hozirgi joylashuvni oladi */
    @SuppressLint("MissingPermission")
    fun currentLocation(ctx: Context, onResult: (Double, Double) -> Unit, onError: (String) -> Unit) {
        if (!Perms.fineLocation(ctx)) {
            onError("Joylashuv ruxsati berilmagan")
            return
        }
        try {
            LocationServices.getFusedLocationProviderClient(ctx)
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
                .addOnSuccessListener { loc ->
                    if (loc != null) onResult(loc.latitude, loc.longitude) else onError("Joylashuv aniqlanmadi. GPS yoqilganini tekshiring.")
                }
                .addOnFailureListener { onError("Xatolik: ${it.message}") }
        } catch (e: Exception) {
            onError("Xatolik: ${e.message}")
        }
    }

    /** Google Maps havolasi yoki "41.31, 69.27" ko'rinishidagi matndan koordinata */
    fun parseCoords(text: String): Pair<Double, Double>? {
        val m = Regex("(-?\\d{1,2}\\.\\d{3,})\\s*,\\s*(-?\\d{1,3}\\.\\d{3,})").find(text) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull() ?: return null
        val lng = m.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        return lat to lng
    }
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        if (event.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        val ids = event.triggeringGeofences?.mapNotNull { it.requestId.toLongOrNull() } ?: return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDb.get(app).dao()
                ids.forEach { id -> dao.place(id)?.takeIf { it.active }?.let { Notifier.place(app, it) } }
            } finally {
                pending.finish()
            }
        }
    }
}
