package uz.pat.kotib.sms

import kotlin.math.max

/**
 * Bank SMS'idan summa, kirim/chiqim, do'kon nomi va kartani ajratadi.
 * O'zbek, rus va lotin yozuvidagi keng tarqalgan formatlarga mo'ljallangan.
 * Haqiqiy SMS namunalari bilan Sozlamalar -> "SMS tekshirish" orqali sinab ko'rish mumkin.
 */
object SmsParser {

    data class Parsed(
        val amount: Long,
        val isIncome: Boolean,
        val merchant: String,
        val card: String?,
        /** "UZS" yoki chet el valyutasi (Visa / Mastercard): "USD", "EUR", "RUB" */
        val currency: String = "UZS",
        /** Chet el valyutasidagi asl summa (masalan 12.50) */
        val foreign: Double? = null,
    )

    private val IC = RegexOption.IGNORE_CASE

    private const val CUR = """(?:UZS|uzs|Uzs|so['‘’`ʻ]?m|SO['‘’`ʻ]?M|сум|СУМ|Сум|sum|SUM|Sum)"""
    private const val NUM = """(\d{1,3}(?:[ \u00A0.,]\d{3})+|\d+)(?:[.,](\d{1,2}))?"""

    private const val FX = """(USD|usd|\$|EUR|eur|€|RUB|rub|руб|долл)"""
    private const val FNUM = """(\d{1,3}(?:[ \u00A0,]\d{3})*|\d+)(?:[.,](\d{1,2}))?"""
    private val fxAfter = Regex("$FNUM\\s*$FX")
    private val fxBefore = Regex("$FX\\s*:?\\s*$FNUM")

    private val amountAfter = Regex("$NUM\\s*$CUR")
    private val amountBefore = Regex("$CUR\\s*:?\\s*$NUM")

    private val balanceWords = Regex("(balans|баланс|ostatok|остаток|qoldiq|dostupno|доступно|mavjud|limit)", IC)

    private val incomeWords = Regex(
        "(popolnen|пополнен|zachislen|зачислен|postuplen|поступлен|kirim|tushum|tushdi|qabul qilindi|" +
            "o['‘’`ʻ]?tkazma keldi|credit|получен|vozvrat|возврат|to['‘’`ʻ]?ldirildi)",
        IC,
    )
    private val expenseWords = Regex(
        "(oplata|оплата|pokupka|покупка|spisan|списан|xarid|to['‘’`ʻ]?lov|tolov|yechib|yechildi|снят|snyat|" +
            "debit|chiqim|perevod|перевод|o['‘’`ʻ]?tkazma|platezh|платеж|платёж|payment|purchase|withdraw|" +
            "naqdlashtirish)",
        IC,
    )
    /** Turi aniq bo'lmagan operatsiya — chiqim deb olinadi */
    private val neutralWords = Regex("(operatsiya|операци|tranzaksiya|транзакци|transaction|humo|uzcard)", IC)

    /** Tasdiqlash kodi bo'lgan SMS'lar hech qachon yozilmaydi */
    private val otpWords = Regex("(\\bkod\\b|код|\\bcode\\b|parol|пароль|tasdiqlash|подтвержд|hech kimga|никому)", IC)
    private val rejectWords = Regex(
        "(otmen|отмен|bekor qilindi|отклон|rad etildi|declined|ne proshl|не прошл|nedostatochno|недостаточно|yetarli emas)",
        IC,
    )

    private val cardMasked = Regex("(?:[*xX•]+|\\.{2,})\\s?(\\d{4})(?!\\d)")
    private val cardWord = Regex("(?:karta|card|карта|kartadan|kartaga)\\s*:?\\s*(\\d{4})(?!\\d)", IC)

    private val merchantMarker = Regex(
        "(?:^|\\s)(?:v|в|merchant:?|magazin:?|продавец:?|savdo nuqtasi:?|место:?|joy:?)\\s+([A-ZА-ЯЁ0-9\"«][^;,\\n]{2,45})",
    )
    private val merchantTail = Regex(
        "\\s+(?:\\d{1,2}[./:]\\d{2}.*|balans.*|баланс.*|karta.*|card.*|карта.*|\\*.*|UZS.*|сум.*)$",
        IC,
    )
    private val dateLike = Regex("\\d{1,2}[./:]\\d{2}")
    private val afterCard = Regex("[*xX•]+\\d{4}\\s+([A-Z][A-Z0-9 .&'-]{2,40}?)(?=\\s+\\d|\\s*$|[;,]|\\.\\s)")
    private val bankish = Regex("(karta|card|карта|humo|uzcard|visa|master|bank)", IC)

    fun parse(text: String): Parsed? {
        val body = text.replace('\n', ' ').trim()
        if (body.isEmpty()) return null
        if (otpWords.containsMatchIn(body)) return null
        if (rejectWords.containsMatchIn(body)) return null

        var currency = "UZS"
        var foreign: Double? = null
        val amount = findAmount(body) ?: run {
            // Visa / Mastercard: summa dollar (yevro, rubl) da
            val fx = findForeign(body) ?: return null
            currency = fx.first
            foreign = fx.second
            0L
        }
        if (amount <= 0 && foreign == null) return null

        val inc = incomeWords.find(body)?.range?.first
        val exp = expenseWords.find(body)?.range?.first
        val isIncome = when {
            inc == null && exp == null -> if (neutralWords.containsMatchIn(body)) false else return null
            inc == null -> false
            exp == null -> true
            else -> inc <= exp
        }

        val card = cardMasked.find(body)?.groupValues?.get(1)
            ?: cardWord.find(body)?.groupValues?.get(1)

        return Parsed(amount, isIncome, merchant(text), card, currency, foreign)
    }

    /** "USD 12.50", "12.50 USD", "$12.50" → ("USD", 12.5) */
    private fun findForeign(body: String): Pair<String, Double>? {
        data class Cand(val pos: Int, val ccy: String, val value: Double)

        fun ccy(s: String) = when (s.lowercase()) {
            "usd", "$", "долл" -> "USD"
            "eur", "€" -> "EUR"
            else -> "RUB"
        }
        fun num(int: String, frac: String): Double? =
            (int.replace(Regex("[ \u00A0,]"), "") + (if (frac.isNotEmpty()) ".$frac" else "")).toDoubleOrNull()

        val list = mutableListOf<Cand>()
        fxAfter.findAll(body).forEach { m -> num(m.groupValues[1], m.groupValues[2])?.let { list.add(Cand(m.range.first, ccy(m.groupValues[3]), it)) } }
        fxBefore.findAll(body).forEach { m -> num(m.groupValues[2], m.groupValues[3])?.let { list.add(Cand(m.range.first, ccy(m.groupValues[1]), it)) } }
        return list.sortedBy { it.pos }.firstOrNull { c ->
            c.value > 0 && !balanceWords.containsMatchIn(body.substring(max(0, c.pos - 20), c.pos))
        }?.let { it.ccy to it.value }
    }

    private fun findAmount(body: String): Long? {
        data class Cand(val pos: Int, val value: Long)

        val list = mutableListOf<Cand>()
        amountAfter.findAll(body).forEach { m -> toLong(m.groupValues[1])?.let { list.add(Cand(m.range.first, it)) } }
        amountBefore.findAll(body).forEach { m -> toLong(m.groupValues[1])?.let { list.add(Cand(m.range.first, it)) } }
        return list.sortedBy { it.pos }.firstOrNull { c ->
            val before = body.substring(max(0, c.pos - 20), c.pos)
            !balanceWords.containsMatchIn(before)
        }?.value
    }

    private fun toLong(intPart: String): Long? = intPart.replace(Regex("[ \u00A0.,]"), "").toLongOrNull()

    fun merchant(text: String): String {
        merchantMarker.find(text)?.let { m ->
            val s = clean(m.groupValues[1])
            if (s.length >= 3 && s.any { it.isLetter() }) return s
        }
        val parts = text.split(Regex("[;\\n|]|,\\s|\\.\\s|:\\s"))
        for (raw in parts) {
            val s = raw.trim()
                .replace(Regex("^(?:v|в|savdo nuqtasi|merchant|magazin|продавец|место|joy)\\s*:?\\s*", IC), "")
                .trim()
            if (s.length !in 3..40) continue
            if (!s.any { it.isLetter() }) continue
            if (amountAfter.containsMatchIn(s) || amountBefore.containsMatchIn(s)) continue
            if (dateLike.containsMatchIn(s)) continue
            if (expenseWords.containsMatchIn(s) || incomeWords.containsMatchIn(s) || balanceWords.containsMatchIn(s)) continue
            if (neutralWords.containsMatchIn(s) && s.length < 16) continue
            if (bankish.containsMatchIn(s) && s.length < 16) continue
            if (cardMasked.containsMatchIn(s) || cardWord.containsMatchIn(s)) continue
            if (Regex("\\d{5,}").containsMatchIn(s)) continue
            return clean(s)
        }
        afterCard.find(text)?.let { m ->
            val s = clean(m.groupValues[1])
            if (s.length >= 3 && !Regex("^(UZS|SUM|HUMO|UZCARD)").containsMatchIn(s)) return s
        }
        return "Noma'lum"
    }

    private fun clean(s: String): String =
        s.replace(merchantTail, "")
            .trim(' ', '.', ',', ':', '"', '«', '»')
            .uppercase()
            .take(40)
}
