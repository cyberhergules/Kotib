package uz.pat.kotib.places

import android.content.Context
import android.location.Geocoder
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.Locale

/**
 * Ulashilgan joydan koordinata topish: Yandex Maps, Google Maps, 2GIS havolalari, "geo:" yoki oddiy "41.31, 69.27".
 * Havolada koordinata bo'lmasa — sahifaning o'zidan, u ham bo'lmasa — manzil bo'yicha (Geocoder).
 */
object PlaceResolver {

    data class Shared(val name: String, val address: String, val url: String?, val raw: String)
    data class Point(val lat: Double, val lng: Double, val how: String)

    private val urlRe = Regex("https?://\\S+")

    fun isPlace(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("geo:") || listOf("yandex", "maps", "goo.gl", "2gis", "openstreetmap", "osm.org").any { it in t && "http" in t } ||
            GeoManager.parseCoords(text) != null
    }

    /** "Korzinka\nManzil...\nhttps://..." → nomi, manzili, havolasi */
    fun parseShared(text: String, subject: String? = null): Shared {
        val url = urlRe.find(text)?.value?.trimEnd('.', ',', ')')
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("http") && !it.startsWith("geo:") }
            .map { it.replace(urlRe, "").trim() }.filter { it.isNotEmpty() }
        val name = (subject?.takeIf { it.isNotBlank() && !it.startsWith("http") } ?: lines.firstOrNull() ?: "").take(60)
        val address = lines.drop(if (subject.isNullOrBlank()) 1 else 0).joinToString(", ").take(200)
        return Shared(name, address, url, text)
    }

    private fun ok(lat: Double, lng: Double) = lat in -90.0..90.0 && lng in -180.0..180.0 && !(lat == 0.0 && lng == 0.0)

    /** Matn yoki havoladagi aniq koordinata (bo'lsa) */
    fun fromText(raw: String): Point? {
        val s = try { URLDecoder.decode(raw, "UTF-8") } catch (_: Exception) { raw }
        val num = "(-?\\d{1,3}\\.\\d+)"
        // Yandex: ll=uzunlik,kenglik ; pt=uzunlik,kenglik ; whatshere[point]=uzunlik,kenglik (uzunlik birinchi!)
        val yandex = s.contains("yandex", ignoreCase = true)
        listOfNotNull(
            if (yandex) Regex("[?&](?:ll|pt|sll)=$num,$num") else null,
            if (yandex) Regex("whatshere\\[point\\]=$num,$num") else null,
            Regex("\"coordinates\"\\s*:\\s*\\[\\s*$num\\s*,\\s*$num\\s*\\]"),
        ).forEach { re ->
            re.find(s)?.let { m ->
                val lng = m.groupValues[1].toDouble()
                val lat = m.groupValues[2].toDouble()
                if (ok(lat, lng)) return Point(lat, lng, "Yandex havolasidan")
            }
        }
        // Google: !3dKENGLIK!4dUZUNLIK ; @kenglik,uzunlik ; q=kenglik,uzunlik ; center=...
        listOf(
            Regex("!3d$num!4d$num"),
            Regex("@$num,$num"),
            Regex("[?&](?:q|query|center|destination|daddr|ll)=$num,\\s*$num"),
            Regex("geo:$num,$num"),
        ).forEach { re ->
            re.find(s)?.let { m ->
                val lat = m.groupValues[1].toDouble()
                val lng = m.groupValues[2].toDouble()
                if (ok(lat, lng)) return Point(lat, lng, "havoladan")
            }
        }
        // 2GIS: /geo/.../uzunlik,kenglik yoki m=uzunlik,kenglik
        Regex("2gis.*?(?:m=|/)$num,$num").find(s)?.let { m ->
            val lng = m.groupValues[1].toDouble()
            val lat = m.groupValues[2].toDouble()
            if (ok(lat, lng)) return Point(lat, lng, "2GIS havolasidan")
        }
        // Oddiy "41.31, 69.27" (havola bo'lmasa)
        if (!s.contains("http")) GeoManager.parseCoords(s)?.let { return Point(it.first, it.second, "koordinatadan") }
        return null
    }

    /** Havolani ochib (qisqa havolalar yo'naltiriladi), manzil va sahifadan koordinata qidiradi. IO oqimida chaqiring. */
    fun fromUrl(url: String): Point? {
        var current = url
        var body = ""
        try {
            for (i in 0 until 6) {
                fromText(current)?.let { return it }
                val c = URL(current).openConnection() as HttpURLConnection
                c.instanceFollowRedirects = false
                c.connectTimeout = 8_000
                c.readTimeout = 10_000
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36")
                c.setRequestProperty("Accept-Language", "ru,uz;q=0.8,en;q=0.6")
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc.isNullOrBlank()) break
                    current = URL(URL(current), loc).toString()
                    continue
                }
                if (code in 200..299) {
                    body = c.inputStream.bufferedReader().use { it.readText() }.take(2_000_000)
                }
                c.disconnect()
                break
            }
        } catch (_: Exception) {
        }
        if (body.isEmpty()) return null
        // Sahifadagi xarita rasmi (og:image) yoki joy ma'lumotlari
        val html = body.replace("&amp;", "&")
        fromText(html)?.let { return it.copy(how = it.how.replace("havolasidan", "sahifasidan")) }
        return null
    }

    /** Manzil bo'yicha taxminiy joy (telefonning Geocoder xizmati) */
    @Suppress("DEPRECATION")
    fun fromAddress(ctx: Context, shared: Shared): Point? {
        if (!Geocoder.isPresent()) return null
        val queries = listOf(
            listOf(shared.name, shared.address).filter { it.isNotBlank() }.joinToString(", "),
            shared.address,
            listOf(shared.name, shared.address, "Toshkent").filter { it.isNotBlank() }.joinToString(", "),
        ).filter { it.length >= 4 }.distinct()
        for (q in queries) {
            for (loc in listOf(Locale("ru"), Locale("uz"), Locale.ENGLISH)) {
                try {
                    val a = Geocoder(ctx, loc).getFromLocationName(q, 1)?.firstOrNull() ?: continue
                    if (ok(a.latitude, a.longitude)) return Point(a.latitude, a.longitude, "manzil bo'yicha (taxminiy)")
                } catch (_: Exception) {
                }
            }
        }
        return null
    }

    /** Hammasi ketma-ket: matn → havola → manzil */
    fun resolve(ctx: Context, shared: Shared): Point? =
        fromText(shared.raw) ?: shared.url?.let { fromUrl(it) } ?: fromAddress(ctx, shared)
}
