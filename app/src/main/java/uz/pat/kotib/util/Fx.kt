package uz.pat.kotib.util

import android.content.Context
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/**
 * Valyuta kursi: Visa / Mastercard to'lovlari dollarda (yoki yevroda) kelsa, so'mga o'giriladi.
 * Avval qo'lda kiritilgan kurs, bo'lmasa — Markaziy bank (cbu.uz) bugungi kursi, bo'lmasa — oxirgi saqlangani.
 */
object Fx {
    private val FALLBACK = mapOf("USD" to 12_800.0, "EUR" to 13_900.0, "RUB" to 140.0)

    fun symbol(ccy: String) = when (ccy) {
        "USD" -> "$"
        "EUR" -> "€"
        "RUB" -> "₽"
        else -> ccy + " "
    }

    /** Tarmoqqa chiqishi mumkin — IO oqimida chaqiring */
    fun rate(ctx: Context, ccy: String): Double {
        val p = Prefs(ctx)
        val manual = p.fxManual(ccy)
        if (manual > 0) return manual
        val today = LocalDate.now().toString()
        val cached = p.fxCached(ccy)
        if (cached > 0 && p.fxDate(ccy) == today) return cached
        fetch(ccy)?.let {
            p.setFxCached(ccy, it, today)
            return it
        }
        return if (cached > 0) cached else FALLBACK[ccy] ?: 0.0
    }

    /** Markaziy bank kursi (https://cbu.uz) */
    fun fetch(ccy: String): Double? = try {
        val c = URL("https://cbu.uz/uz/arkhiv-kursov-valyut/json/$ccy/").openConnection() as HttpURLConnection
        c.connectTimeout = 6_000
        c.readTimeout = 6_000
        val text = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect()
        JSONArray(text).getJSONObject(0).getString("Rate").replace(",", ".").toDoubleOrNull()
    } catch (_: Exception) {
        null
    }
}
