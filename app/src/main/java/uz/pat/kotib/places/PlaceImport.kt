package uz.pat.kotib.places

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.SavedPlace
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.Telegram

/** Manzil qo'shish: oldingi tarixdan shu atrofda oxirgi bo'lgan vaqtni ham to'ldiradi */
suspend fun uz.pat.kotib.data.KotibDao.addPlace(p: SavedPlace): Long =
    insertSavedPlace(p.copy(lastSeen = maxOf(p.lastSeen, lastVisitNear(p.lat, p.lng) ?: 0L)))

object PlaceImport {
    /**
     * Telegram botiga forward qilingan lokatsiyalarni manzillarga qo'shadi.
     * @return (botda topilgan, yangi qo'shilgan). 30 m ichidagi takrorlar o'tkazib yuboriladi.
     */
    suspend fun fromTelegram(ctx: Context): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val prefs = Prefs(ctx)
        if (prefs.tgToken.isBlank()) throw IllegalStateException("Sozlamalar → Telegram")
        val (locs, next) = Telegram.locations(prefs.tgToken, prefs.tgOffset)
        val dao = AppDb.get(ctx).dao()
        val all = dao.savedPlacesNow().toMutableList()
        var added = 0
        for (l in locs) {
            if (all.any { LocationLog.distance(it.lat, it.lng, l.lat, l.lng) < 30f }) continue
            val p = SavedPlace(
                name = l.name.ifBlank { "Obyekt ${all.count { it.kind == "SITE" } + 1}" },
                kind = "SITE",
                lat = l.lat,
                lng = l.lng,
            )
            all += p.copy(id = dao.addPlace(p))
            added++
        }
        prefs.tgOffset = next
        locs.size to added
    }
}
