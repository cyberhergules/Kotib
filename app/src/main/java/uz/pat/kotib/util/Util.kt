package uz.pat.kotib.util

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 1250000 -> "1 250 000 so'm" */
fun Long.som(): String = String.format(Locale.US, "%,d", this).replace(',', ' ') + " so'm"

fun Long.grouped(): String = String.format(Locale.US, "%,d", this).replace(',', ' ')

object T {
    val zone: ZoneId get() = ZoneId.systemDefault()

    fun dayStart(d: LocalDate = LocalDate.now()): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()
    fun dayEnd(d: LocalDate = LocalDate.now()): Long = dayStart(d.plusDays(1))
    fun monthStart(m: YearMonth = YearMonth.now()): Long = dayStart(m.atDay(1))
    fun monthEnd(m: YearMonth = YearMonth.now()): Long = dayStart(m.plusMonths(1).atDay(1))
    fun toDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    fun time(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))

    val months = listOf(
        "Yanvar", "Fevral", "Mart", "Aprel", "May", "Iyun",
        "Iyul", "Avgust", "Sentabr", "Oktabr", "Noyabr", "Dekabr",
    )
    val weekdays = listOf("Dushanba", "Seshanba", "Chorshanba", "Payshanba", "Juma", "Shanba", "Yakshanba")
    val weekdaysShort = listOf("Du", "Se", "Ch", "Pa", "Ju", "Sh", "Ya")

    fun monthName(m: YearMonth): String = "${months[m.monthValue - 1]} ${m.year}"

    fun dayTitle(d: LocalDate): String {
        val today = LocalDate.now()
        return when (d) {
            today -> "Bugun"
            today.minusDays(1) -> "Kecha"
            else -> "${d.dayOfMonth} ${months[d.monthValue - 1].lowercase()}, ${weekdays[d.dayOfWeek.value - 1].lowercase()}"
        }
    }

    fun fullToday(): String {
        val d = LocalDate.now()
        return "${weekdays[d.dayOfWeek.value - 1]}, ${d.dayOfMonth} ${months[d.monthValue - 1].lowercase()}"
    }

    fun hm(hour: Int, minute: Int): String = String.format(Locale.US, "%02d:%02d", hour, minute)
}

/** Oddiy sozlamalar (SharedPreferences) */
class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("kotib", Context.MODE_PRIVATE)

    /** Bank SMS jo'natuvchilari, vergul bilan. Bo'sh = hammasi tekshiriladi */
    var senders: String
        get() = sp.getString("senders", "") ?: ""
        set(v) = sp.edit().putString("senders", v).apply()

    /** Kartalar: "1234=Humo, 5678=Uzcard". Bo'sh = barcha kartalar */
    var cards: String
        get() = sp.getString("cards", "") ?: ""
        set(v) = sp.edit().putString("cards", v).apply()

    var city: String
        get() = sp.getString("city", "Toshkent") ?: "Toshkent"
        set(v) = sp.edit().putString("city", v).apply()

    var interests: Set<String>
        get() = sp.getStringSet("interests", setOf("Kino", "Ko'rgazma va shourum")) ?: emptySet()
        set(v) = sp.edit().putStringSet("interests", v).apply()

    /** Qo'shimcha ish uchun soatlik stavka (so'm). 0 = hisoblanmaydi */
    var hourlyRate: Long
        get() = sp.getLong("hourlyRate", 0L)
        set(v) = sp.edit().putLong("hourlyRate", v).apply()

    /** 6 kunlik ish haftasi (faqat yakshanba dam) */
    var sixDayWeek: Boolean
        get() = sp.getBoolean("sixDayWeek", false)
        set(v) = sp.edit().putBoolean("sixDayWeek", v).apply()

    /** To'liq ish kuni vaqti (buxgalter hisobotidagi "Полный день (9:00 до 18:00)") */
    var workStart: String
        get() = sp.getString("workStart", "09:00") ?: "09:00"
        set(v) = sp.edit().putString("workStart", v).apply()

    var workEnd: String
        get() = sp.getString("workEnd", "18:00") ?: "18:00"
        set(v) = sp.edit().putString("workEnd", v).apply()

    /** Qo'shimcha ish haqi koeffitsienti (masalan, 2 — ikki barobar) */
    var overtimeMultiplier: Float
        get() = sp.getFloat("overtimeMultiplier", 2f)
        set(v) = sp.edit().putFloat("overtimeMultiplier", v).apply()

    /** Notion integratsiya kaliti (secret_... / ntn_...) */
    var notionToken: String
        get() = sp.getString("notionToken", "") ?: ""
        set(v) = sp.edit().putString("notionToken", v.trim()).apply()

    var notionTasksDb: String
        get() = sp.getString("notionTasksDb", "4305a08ce5798112aa70fd33deb0e5f7") ?: ""
        set(v) = sp.edit().putString("notionTasksDb", v.trim()).apply()

    var notionStatusDb: String
        get() = sp.getString("notionStatusDb", "4305a08ce57981be84bbd130f48507b0") ?: ""
        set(v) = sp.edit().putString("notionStatusDb", v.trim()).apply()

    // Kompyuter bilan almashinadigan qolgan jadvallar ("Kotib" sahifasi ichida)
    val notionExpensesDb: String get() = sp.getString("notionExpensesDb", "4305a08ce57981b694eed156dba16c7b") ?: ""
    val notionDebtsDb: String get() = sp.getString("notionDebtsDb", "4305a08ce57981d1ab47cd5881b6fde5") ?: ""
    val notionWorkDb: String get() = sp.getString("notionWorkDb", "4305a08ce5798111868bc196d7487f19") ?: ""
    val notionHabitsDb: String get() = sp.getString("notionHabitsDb", "4305a08ce57981b2bd33d17bab954322") ?: ""
    val notionChecksDb: String get() = sp.getString("notionChecksDb", "4305a08ce57981999401f3cf62218639") ?: ""
    val notionTripsDb: String get() = sp.getString("notionTripsDb", "4305a08ce5798108b44cf85dfff3379b") ?: ""

    // ---------- Valyuta kursi (Visa / Mastercard to'lovlari uchun) ----------
    fun fxManual(ccy: String): Double = sp.getString("fx_manual_$ccy", "")?.toDoubleOrNull() ?: 0.0
    fun setFxManual(ccy: String, v: Double?) = sp.edit().putString("fx_manual_$ccy", v?.toString() ?: "").apply()
    fun fxCached(ccy: String): Double = sp.getString("fx_rate_$ccy", "")?.toDoubleOrNull() ?: 0.0
    fun fxDate(ccy: String): String = sp.getString("fx_date_$ccy", "") ?: ""
    fun setFxCached(ccy: String, v: Double, date: String) = sp.edit().putString("fx_rate_$ccy", v.toString()).putString("fx_date_$ccy", date).apply()

    var notionLastSync: Long
        get() = sp.getLong("notionLastSync", 0L)
        set(v) = sp.edit().putLong("notionLastSync", v).apply()

    var notionLastResult: String
        get() = sp.getString("notionLastResult", "") ?: ""
        set(v) = sp.edit().putString("notionLastResult", v).apply()

    /** Yurgan joylarni yozib borish */
    var placeLog: Boolean
        get() = sp.getBoolean("place_log", false)
        set(v) = sp.edit().putBoolean("place_log", v).apply()

    /** O'z Telegram botingiz: kalit, nomi va sizning chatingiz */
    var tgToken: String
        get() = sp.getString("tg_token", "") ?: ""
        set(v) = sp.edit().putString("tg_token", v.trim()).apply()
    var tgBot: String
        get() = sp.getString("tg_bot", "") ?: ""
        set(v) = sp.edit().putString("tg_bot", v).apply()
    /** Telegramdan olingan oxirgi xabar (qayta olinmasligi uchun) */
    var tgOffset: Long
        get() = sp.getLong("tg_offset", 0L)
        set(v) = sp.edit().putLong("tg_offset", v).apply()
    var tgChat: Long
        get() = sp.getLong("tg_chat", 0L)
        set(v) = sp.edit().putLong("tg_chat", v).apply()

    /** Ovozni tushunish uchun Google Gemini API kaliti (aistudio.google.com) */
    var geminiKey: String
        get() = sp.getString("geminiKey", "") ?: ""
        set(v) = sp.edit().putString("geminiKey", v.trim()).apply()

    /** Ishlagan model (yoki qo'lda kiritilgan) */
    var geminiModel: String
        get() = sp.getString("geminiModel", "") ?: ""
        set(v) = sp.edit().putString("geminiModel", v.trim()).apply()

    /** "Fayllar" ustuni qo'shilgan vazifalar bazasi */
    var notionFilesPropDb: String
        get() = sp.getString("notionFilesPropDb", "") ?: ""
        set(v) = sp.edit().putString("notionFilesPropDb", v).apply()

    /** O'chirilgan vazifalarning Notion sahifalari (arxivlash navbati) */
    var notionArchiveQueue: Set<String>
        get() = sp.getStringSet("notionArchive", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("notionArchive", v).apply()

    /** Tez kiritishda standart to'lov turi: "NAQD" yoki karta oxirgi 4 raqami */
    var defaultPay: String
        get() = sp.getString("default_pay", "NAQD") ?: "NAQD"
        set(v) = sp.edit().putString("default_pay", v).apply()

    /** Tez kiritish oynasida oxirgi tanlangan bo'lim: "expense" yoki "task" */
    var quickLastMode: String
        get() = sp.getString("quick_mode", "expense") ?: "expense"
        set(v) = sp.edit().putString("quick_mode", v).apply()

    /** "system", "light" yoki "dark" */
    var theme: String
        get() = sp.getString("theme", "system") ?: "system"
        set(v) = sp.edit().putString("theme", v).apply()

    /** Hisobot uchun: xodimning ismi */
    var employeeName: String
        get() = sp.getString("employeeName", "") ?: ""
        set(v) = sp.edit().putString("employeeName", v).apply()

    /** Ish yo'li harajatlarini umumiy harajatlarga ham yozish */
    var tripsToExpenses: Boolean
        get() = sp.getBoolean("tripsToExpenses", true)
        set(v) = sp.edit().putBoolean("tripsToExpenses", v).apply()

    /** Bildirishnomasi o'qiladigan bank ilovalari (paket nomlari) */
    var bankApps: Set<String>
        get() = sp.getStringSet("bankApps", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("bankApps", v).apply()

    /** Oxirgi o'qilgan bank bildirishnomalari (sozlash uchun): "vaqt|paket|1/0|matn" */
    val notifLog: List<String>
        get() = (sp.getString("notifLog", "") ?: "").split('\u0001').filter { it.isNotBlank() }

    fun logNotif(pkg: String, text: String, ok: Boolean) {
        val line = "${System.currentTimeMillis()}|$pkg|${if (ok) 1 else 0}|${text.replace('\u0001', ' ').take(400)}"
        val list = (listOf(line) + notifLog).take(15)
        sp.edit().putString("notifLog", list.joinToString("\u0001")).apply()
    }

    val cardMap: Map<String, String>
        get() = cards.split(',', ';', '\n').mapNotNull { part ->
            val p = part.trim()
            if (p.isEmpty()) return@mapNotNull null
            val kv = p.split('=', ':')
            val digits = kv[0].filter { it.isDigit() }.takeLast(4)
            if (digits.length != 4) return@mapNotNull null
            val name = kv.getOrNull(1)?.trim().orEmpty().ifEmpty { "*$digits" }
            digits to name
        }.toMap()

    fun senderAllowed(sender: String): Boolean {
        val list = senders.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        return list.isEmpty() || list.any { sender.contains(it, ignoreCase = true) }
    }

    fun cardAllowed(card: String?): Boolean {
        val map = cardMap
        return map.isEmpty() || card == null || map.containsKey(card)
    }

    fun cardLabel(card: String?): String = when {
        card == null -> "Karta"
        card == "NAQD" -> "Naqd"
        else -> cardMap[card] ?: "*$card"
    }

    /** Kalit birinchi marta so'ralganda true qaytaradi (masalan, kuniga bir marta ogohlantirish) */
    // ---------- Diqqat: ijtimoiy tarmoqlardan uzoqlashish ----------
    /** Chalg'ituvchi ilovalar (Instagram, TikTok, YouTube…) */
    var focusApps: Set<String>
        get() = sp.getStringSet("focus_apps", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("focus_apps", v).apply()

    /** Uyqu vaqti: shu oraliqda chalg'ituvchi ilovalar yopiladi */
    var bedOn: Boolean
        get() = sp.getBoolean("bed_on", false)
        set(v) = sp.edit().putBoolean("bed_on", v).apply()
    var bedStart: String
        get() = sp.getString("bed_start", "23:30") ?: "23:30"
        set(v) = sp.edit().putString("bed_start", v).apply()
    var bedEnd: String
        get() = sp.getString("bed_end", "06:30") ?: "06:30"
        set(v) = sp.edit().putString("bed_end", v).apply()

    /** Ochishdan oldin pauza (nafas) va sessiya chegarasi */
    var pauseOn: Boolean
        get() = sp.getBoolean("pause_on", false)
        set(v) = sp.edit().putBoolean("pause_on", v).apply()
    var pauseSeconds: Int
        get() = sp.getInt("pause_sec", 10)
        set(v) = sp.edit().putInt("pause_sec", v).apply()
    var sessionMinutes: Int
        get() = sp.getInt("session_min", 15)
        set(v) = sp.edit().putInt("session_min", v).apply()

    /** Tungi tanaffus: shu oraliqda har [breakEvery] daqiqa ishlatgandan keyin [breakLen] daqiqa yopiladi */
    var breakOn: Boolean
        get() = sp.getBoolean("break_on", false)
        set(v) = sp.edit().putBoolean("break_on", v).apply()
    var breakStart: String
        get() = sp.getString("break_start", "00:00") ?: "00:00"
        set(v) = sp.edit().putString("break_start", v).apply()
    var breakEnd: String
        get() = sp.getString("break_end", "06:00") ?: "06:00"
        set(v) = sp.edit().putString("break_end", v).apply()
    var breakEvery: Int
        get() = sp.getInt("break_every", 10)
        set(v) = sp.edit().putInt("break_every", v).apply()
    var breakLen: Int
        get() = sp.getInt("break_len", 1)
        set(v) = sp.edit().putInt("break_len", v).apply()
    /** Tanaffus tugaydigan vaqt (ms) */
    var breakUntil: Long
        get() = sp.getLong("break_until", 0L)
        set(v) = sp.edit().putLong("break_until", v).apply()

    fun grantUntil(pkg: String): Long = sp.getLong("grant_$pkg", 0L)
    fun grant(pkg: String, minutes: Int) = sp.edit().putLong("grant_$pkg", System.currentTimeMillis() + minutes * 60_000L).apply()
    fun counter(key: String): Int = sp.getInt("cnt_$key", 0)
    fun inc(key: String): Int {
        val n = counter(key) + 1
        sp.edit().putInt("cnt_$key", n).apply()
        return n
    }

    // ---------- Ko'rinish: fon rasmi ----------
    var bgPath: String
        get() = sp.getString("bg_path", "") ?: ""
        set(v) = sp.edit().putString("bg_path", v).apply()
    var bgDim: Float
        get() = sp.getFloat("bg_dim", 0.55f)
        set(v) = sp.edit().putFloat("bg_dim", v).apply()

    // ---------- Maosh: oylik (oyning oxirgi ish kuni) va avans (15-sana) ----------
    var salaryOn: Boolean
        get() = sp.getBoolean("salary_on", false)
        set(v) = sp.edit().putBoolean("salary_on", v).apply()
    var salaryAmount: Long
        get() = sp.getLong("salary_amount", 3_500_000L)
        set(v) = sp.edit().putLong("salary_amount", v).apply()
    var advanceAmount: Long
        get() = sp.getLong("advance_amount", 3_500_000L)
        set(v) = sp.edit().putLong("advance_amount", v).apply()
    var advanceDay: Int
        get() = sp.getInt("advance_day", 15)
        set(v) = sp.edit().putInt("advance_day", v).apply()

    // ---------- Uyg'onish nazorati ----------
    var wakeCheck: Boolean
        get() = sp.getBoolean("wake_check", true)
        set(v) = sp.edit().putBoolean("wake_check", v).apply()
    var wakeMinutes: Int
        get() = sp.getInt("wake_min", 5)
        set(v) = sp.edit().putInt("wake_min", v).apply()
    var wakeSecondStage: Boolean
        get() = sp.getBoolean("wake_stage2", true)
        set(v) = sp.edit().putBoolean("wake_stage2", v).apply()

    fun once(key: String): Boolean {
        if (sp.getBoolean(key, false)) return false
        sp.edit().putBoolean(key, true).apply()
        return true
    }
}

/** Qisqa summa: 200 000 → "200k", 3 500 000 → "3.5M", 25 400 → "25.4k" */
fun Long.short(): String {
    val v = kotlin.math.abs(this)
    fun f(x: Double) = if (x % 1.0 == 0.0) x.toLong().toString() else String.format(java.util.Locale.US, "%.1f", x).trimEnd('0').trimEnd('.')
    return when {
        v >= 1_000_000 -> f(v / 1_000_000.0) + "M"
        v >= 1_000 -> f(Math.round(v / 100.0) / 10.0) + "k"
        else -> v.toString()
    }
}
