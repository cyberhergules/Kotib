package uz.pat.kotib.sms

import android.content.Context
import android.net.Uri
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Category
import uz.pat.kotib.data.Expense
import uz.pat.kotib.util.T
import uz.pat.kotib.widget.KotibWidget
import java.io.InputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream

/** Do'kon nomi bo'yicha avtomatik kategoriya (foydalanuvchi qoidasi bo'lmasa) */
object Categorizer {
    private val IC = RegexOption.IGNORE_CASE
    private val rules: List<Pair<Regex, String>> = listOf(
        Regex("game|kiber|cyber|playstation|\\bps\\b|ps ?club|computer club", IC) to "Game club",
        Regex("burger|kfc|evos|lavash|\\bosh\\b|choyxona|kafe|cafe|coffee|restoran|restaurant|pizza|food|bellissimo|max ?way|oqtepa|chicken|donar|shashlik|kebab", IC) to "Kafe/restoran",
        Regex("korzinka|makro|havas|supermarket|market|baraka|carrefour|magnit|oziq|produkt|grocery|\\bmart\\b", IC) to "Oziq-ovqat",
        Regex("yandex ?go|yandex\\.taxi|taxi|taksi|mytaxi|uklon|metro|avtobus|\\bbus\\b|ttz|transport|benzin|azs|agzs|metan|propan|gaz quyish", IC) to "Yo'l haqqi",
        Regex("perevod|перевод|p2p|o['‘’`ʻ]?tkazma|transfer|card ?to ?card|karta ?kartaga", IC) to "O'tkazma",
        Regex("beeline|ucell|uzmobile|mobiuz|uztelecom|internet|sarkor|turon ?telecom|comnet", IC) to "Aloqa va internet",
        Regex("apteka|dorixona|pharm|klinika|clinic|stomat|\\bmed", IC) to "Sog'liq",
        Regex("образ|ta['‘’`ʻ]?lim|universitet|university|institut|kontrakt|school|maktab|kurs|academy|akademiya", IC) to "Ta'lim",
        Regex("elektr|hududgaz|gaz ta['‘’`ʻ]?minot|suv ?ta['‘’`ʻ]?minot|kommunal|issiqlik|chiqindi|toza hudud|uy-joy", IC) to "Uy-joy va kommunal",
        Regex("netflix|spotify|youtube|google ?play|apple\\.com|itunes|telegram premium|subscription|obuna", IC) to "Obunalar",
        Regex("kino|cinema|teatr|theatre|\\bpark\\b|bowling|magic city", IC) to "Ko'ngilochar",
        Regex("kiyim|zara|lc ?waikiki|defacto|koton|shoes|poyabzal|fashion", IC) to "Kiyim",
    )

    private val emojis = mapOf("Ta'lim" to "🎓")

    /** Umumiy nomlar (QR to'lov, o'tkazma) — ular uchun "do'konni eslab qolish" qoidasi tuzilmaydi */
    private val generic = Regex("qr|perevod|перевод|p2p|o['‘’`ʻ]?tkazma|noma['‘’`ʻ]?lum|click|payme|paynet|uzum", IC)

    fun isGeneric(merchant: String): Boolean = generic.containsMatchIn(merchant)

    fun guess(merchant: String): String? = rules.firstOrNull { it.first.containsMatchIn(merchant) }?.second

    /** Kategoriya bazada bo'lmasa (masalan, "Ta'lim"), qo'shib qo'yadi */
    suspend fun ensure(ctx: Context, name: String) {
        val dao = AppDb.get(ctx).dao()
        if (dao.categoriesNow().none { it.name == name }) {
            dao.upsertCategory(Category(name, emojis[name] ?: "🏷", 60))
        }
    }
}

/** Minimal .xlsx o'quvchi: birinchi varaqni satrlar ro'yxati sifatida qaytaradi */
object XlsxReader {
    fun read(input: InputStream): List<List<String>> {
        var shared: List<String> = emptyList()
        var sheetXml: ByteArray? = null
        var sheetName: String? = null
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name
                when {
                    name == "xl/sharedStrings.xml" -> shared = parseShared(zip.readBytes())
                    name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") -> {
                        // eng kichik raqamli varaq (odatda sheet1.xml)
                        if (sheetName == null || name < sheetName!!) {
                            sheetName = name
                            sheetXml = zip.readBytes()
                        }
                    }
                }
            }
        }
        val bytes = sheetXml ?: return emptyList()
        return parseSheet(bytes, shared)
    }

    private fun parser(bytes: ByteArray): XmlPullParser =
        Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(bytes.inputStream(), "UTF-8")
        }

    private fun parseShared(bytes: ByteArray): List<String> {
        val out = ArrayList<String>()
        val p = parser(bytes)
        val sb = StringBuilder()
        var inSi = false
        var inT = false
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "si" -> { inSi = true; sb.setLength(0) }
                    "t" -> inT = inSi
                }
                XmlPullParser.TEXT -> if (inT) sb.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "t" -> inT = false
                    "si" -> { inSi = false; out.add(sb.toString()) }
                }
            }
        }
        return out
    }

    private fun colIndex(ref: String): Int {
        var n = 0
        for (ch in ref) {
            if (ch.isLetter()) n = n * 26 + (ch.uppercaseChar() - 'A' + 1) else break
        }
        return n - 1
    }

    private fun parseSheet(bytes: ByteArray, shared: List<String>): List<List<String>> {
        val rows = ArrayList<List<String>>()
        val p = parser(bytes)
        var row: MutableMap<Int, String>? = null
        var col = 0
        var type: String? = null
        val value = StringBuilder()
        var inValue = false
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "row" -> row = HashMap()
                    "c" -> {
                        val r = p.getAttributeValue(null, "r")
                        col = if (r != null) colIndex(r) else (row?.keys?.maxOrNull()?.plus(1) ?: 0)
                        type = p.getAttributeValue(null, "t")
                        value.setLength(0)
                    }
                    "v", "t" -> inValue = true
                }
                XmlPullParser.TEXT -> if (inValue) value.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "v", "t" -> inValue = false
                    "c" -> {
                        val raw = value.toString()
                        val v = if (type == "s") shared.getOrNull(raw.trim().toIntOrNull() ?: -1) ?: "" else raw
                        row?.put(col, v)
                    }
                    "row" -> {
                        val r = row
                        if (r != null && r.isNotEmpty()) {
                            val max = r.keys.max()
                            rows.add((0..max).map { r[it] ?: "" })
                        }
                        row = null
                    }
                }
            }
        }
        return rows
    }
}

/** Bank ilovasidan yuklab olingan ko'chirmani (Excel) harajatlarga import qilish */
object StatementImporter {
    data class Result(val added: Int, val duplicates: Int, val failedRows: Int, val total: Int, val error: String? = null)

    private fun find(header: List<String>, vararg keys: String): Int =
        header.indexOfFirst { h -> keys.any { k -> h.contains(k, ignoreCase = true) } }

    private val formats = listOf(
        "yyyy-MM-dd, HH:mm:ss", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm",
        "dd.MM.yyyy HH:mm:ss", "dd.MM.yyyy HH:mm", "dd.MM.yyyy, HH:mm:ss", "dd.MM.yyyy, HH:mm",
        "dd/MM/yyyy HH:mm:ss", "dd/MM/yyyy HH:mm",
    ).map { DateTimeFormatter.ofPattern(it) }

    fun parseDate(s: String, timeStr: String = ""): Long? {
        val t = (s.trim() + (if (timeStr.isNotBlank()) " " + timeStr.trim() else "")).trim()
        if (t.isEmpty()) return null
        formats.forEach { f ->
            try {
                return LocalDateTime.parse(t, f).atZone(T.zone).toInstant().toEpochMilli()
            } catch (_: Exception) {
            }
        }
        listOf("yyyy-MM-dd", "dd.MM.yyyy", "dd/MM/yyyy").forEach { p ->
            try {
                return LocalDate.parse(s.trim(), DateTimeFormatter.ofPattern(p)).atStartOfDay(T.zone).toInstant().toEpochMilli()
            } catch (_: Exception) {
            }
        }
        // Excel sana raqami (1900 tizimi)
        t.toDoubleOrNull()?.let { serial ->
            if (serial > 30_000 && serial < 80_000) {
                val days = serial.toLong()
                val secs = ((serial - days) * 86_400).toLong()
                return LocalDate.of(1899, 12, 30).plusDays(days).atStartOfDay(T.zone).toInstant().toEpochMilli() + secs * 1000
            }
        }
        return null
    }

    private fun money(s: String): Double? =
        s.replace(" ", "").replace(" ", "").replace(",", ".").replace(Regex("[^0-9.\\-]"), "").toDoubleOrNull()

    suspend fun import(ctx: Context, uri: Uri): Result {
        val rows = try {
            ctx.contentResolver.openInputStream(uri)?.use { XlsxReader.read(it) } ?: emptyList()
        } catch (e: Exception) {
            return Result(0, 0, 0, 0, "Faylni o'qib bo'lmadi: ${e.message}")
        }
        val hIdx = rows.indexOfFirst { r ->
            r.any { it.contains("Сумма", true) || it.contains("Summa", true) || it.contains("Amount", true) } &&
                r.any { it.contains("Дата", true) || it.contains("Sana", true) || it.contains("Date", true) }
        }
        if (hIdx < 0) return Result(0, 0, 0, 0, "Jadval sarlavhasi topilmadi (Сумма / Дата ustunlari kerak)")
        val h = rows[hIdx]
        val cAmount = h.indexOfFirst { it.trim().equals("Сумма", true) || it.trim().equals("Summa", true) || it.trim().equals("Amount", true) }
            .let { if (it >= 0) it else find(h, "Сумма", "Summa", "Amount") }
        val cDate = find(h, "Дата", "Sana", "Date")
        val cTime = h.indexOfFirst { it.trim().equals("Время", true) || it.trim().equals("Vaqt", true) || it.trim().equals("Time", true) }
        val cFee = find(h, "Комисс", "Komissiya", "Fee", "Commission")
        val cType = find(h, "Тип операции", "Turi", "Type", "Тип")
        val cMerchant = find(h, "Назначение", "Сервис", "Merchant", "Описание", "Izoh", "Description", "Получатель")
        val cStatus = find(h, "Статус", "Holat", "Status")
        val cCard = find(h, "Номер карты", "Karta", "Card")
        val cId = find(h, "№ платежа", "ID", "Номер операции", "№")
        if (cAmount < 0 || cDate < 0) return Result(0, 0, 0, 0, "Summa yoki sana ustuni topilmadi")

        val dao = AppDb.get(ctx).dao()
        var added = 0
        var dup = 0
        var failed = 0
        val data = rows.drop(hIdx + 1).filter { r -> r.any { it.isNotBlank() } }
        val hasNegatives = data.any { (money(it.getOrNull(cAmount).orEmpty()) ?: 0.0) < 0 }
        for (r in data) {
            fun cell(i: Int) = if (i >= 0) r.getOrNull(i).orEmpty().trim() else ""
            val status = cell(cStatus)
            if (Regex("ошибк|отмен|отклон|error|fail|xato|bekor|rad", RegexOption.IGNORE_CASE).containsMatchIn(status)) {
                failed++
                continue
            }
            val raw = money(cell(cAmount)) ?: continue
            if (raw == 0.0) continue
            val fee = money(cell(cFee)) ?: 0.0
            val typeStr = cell(cType)
            val isIncome = when {
                typeStr.startsWith("+") -> true
                typeStr.startsWith("-") || typeStr.startsWith("−") -> false
                incomeRe.containsMatchIn(typeStr) -> true
                expenseRe.containsMatchIn(typeStr) -> false
                // Turi yo'q: manfiy summalar bo'lsa, musbati — kirim; aks holda hammasi chiqim
                else -> hasNegatives && raw > 0
            }
            val ts = parseDate(cell(cDate), if (cTime >= 0) cell(cTime) else "") ?: continue
            val amount = Math.round(kotlin.math.abs(raw) + (if (isIncome) 0.0 else kotlin.math.abs(fee)))
            val merchant = cell(cMerchant).ifBlank { "Noma'lum" }.uppercase().take(40)
            val card = Regex("(\\d{4})\\s*$").find(cell(cCard))?.groupValues?.get(1)
            val key = "stmt|" + (cell(cId).ifBlank { "$ts|$amount|$merchant" })

            // SMS yoki bank bildirishnomasidan allaqachon yozilganmi?
            val similar = dao.findSimilar(amount, isIncome, ts - 3 * 60_000L, ts + 3 * 60_000L)
                ?: dao.findSimilar(Math.round(kotlin.math.abs(raw)), isIncome, ts - 3 * 60_000L, ts + 3 * 60_000L)
            if (similar != null) {
                dup++
                continue
            }
            val category = if (isIncome) {
                null
            } else {
                dao.ruleFor(merchant)?.category ?: Categorizer.guess(merchant)?.also { Categorizer.ensure(ctx, it) }
            }
            val id = dao.insertExpense(
                Expense(
                    amount = amount,
                    isIncome = isIncome,
                    category = category,
                    merchant = merchant,
                    card = card,
                    source = "STMT",
                    rawText = r.joinToString(" | "),
                    timestamp = ts,
                    note = if (!isIncome && fee > 0) "Komissiya ${Math.round(fee)} so'm" else "",
                    smsKey = key,
                ),
            )
            if (id > 0) added++ else dup++
        }
        KotibWidget.refresh(ctx)
        return Result(added, dup, failed, data.size)
    }

    private val incomeRe = Regex("пополн|зачисл|kirim|credit|income|поступ", RegexOption.IGNORE_CASE)
    private val expenseRe = Regex("списан|оплат|chiqim|debit|расход", RegexOption.IGNORE_CASE)
}
