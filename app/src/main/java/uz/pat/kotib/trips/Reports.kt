package uz.pat.kotib.trips

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.WorkDay
import uz.pat.kotib.data.WorkTrip
import uz.pat.kotib.data.imageList
import uz.pat.kotib.ui.fmtHours
import uz.pat.kotib.ui.fmtMult
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.util.som
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Buxgalter uchun oylik hisobot: qo'shimcha ish kunlari va ish yo'li (taksi) harajatlari */
object Reports {

    data class Data(
        val month: YearMonth,
        val name: String,
        val work: List<WorkDay>,
        val trips: List<WorkTrip>,
        val includeWork: Boolean,
        val includeTrips: Boolean,
        val multiplier: Float = 2f,
    )

    private val dmy = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    suspend fun load(ctx: Context, month: YearMonth, includeWork: Boolean, includeTrips: Boolean): Data {
        val dao = AppDb.get(ctx).dao()
        val work = if (includeWork) dao.workDaysNow(month.atDay(1).toString(), month.plusMonths(1).atDay(1).toString()) else emptyList()
        val trips = if (includeTrips) dao.tripsNow(T.monthStart(month), T.monthEnd(month)) else emptyList()
        return Data(month, Prefs(ctx).employeeName.trim(), work, trips, includeWork, includeTrips, Prefs(ctx).overtimeMultiplier)
    }

    private fun wd(d: LocalDate) = T.weekdays[d.dayOfWeek.value - 1]

    fun title(d: Data): String = "Hisobot — ${T.monthName(d.month)}"

    /** Telegram / email uchun oddiy matn */
    fun text(d: Data): String = buildString {
        appendLine(title(d))
        if (d.name.isNotBlank()) appendLine("Xodim: ${d.name}")
        appendLine()
        if (d.includeWork) {
            appendLine("QO'SHIMCHA ISH KUNLARI")
            if (d.work.isEmpty()) appendLine("— yo'q")
            d.work.forEachIndexed { i, w ->
                val date = LocalDate.parse(w.date)
                val extra = listOfNotNull(
                    if (w.amount > 0) w.amount.som() else null,
                    w.note.ifBlank { null },
                ).joinToString(", ")
                appendLine("${i + 1}. ${date.format(dmy)} (${wd(date)}) — ${fmtHours(w.hours)} soat" + (if (extra.isNotEmpty()) " — $extra" else ""))
            }
            val money = d.work.sumOf { it.amount }
            val hrs = d.work.sumOf { it.hours }
            appendLine("Jami: ${d.work.size} kun, ${fmtHours(hrs)} soat" + (if (money > 0) ", ${money.som()}" else ""))
            appendLine("Haq koeffitsienti: ${fmtMult(d.multiplier)} — to'lanadigan soat: ${fmtHours(hrs * d.multiplier)}")
            appendLine()
        }
        if (d.includeTrips) {
            appendLine("ISH YO'LI HARAJATLARI (TAKSI, KOMPENSATSIYA)")
            if (d.trips.isEmpty()) appendLine("— yo'q")
            d.trips.forEachIndexed { i, t ->
                val date = T.toDate(t.timestamp)
                appendLine(
                    "${i + 1}. ${date.format(dmy)} ${T.time(t.timestamp)} — ${t.amount.som()}" +
                        (if (t.route.isNotBlank()) " — ${t.route}" else "") +
                        (if (t.compensated) " (qoplangan)" else ""),
                )
            }
            val pending = d.trips.filter { !it.compensated }.sumOf { it.amount }
            appendLine("Jami: ${d.trips.size} ta, ${d.trips.sumOf { it.amount }.som()}")
            if (pending > 0) appendLine("Qoplanishi kerak: ${pending.som()}")
        }
    }.trim()

    /** Telegram botingizga: qisqa matn, barcha skrinshotlar (har birining ostida sana va summa) va PDF */
    fun telegram(ctx: Context, d: Data) {
        val p = Prefs(ctx)
        val token = p.tgToken
        val chat = p.tgChat
        if (token.isBlank() || chat == 0L) throw IllegalStateException("Telegram ulanmagan (Sozlamalar → Telegram)")
        uz.pat.kotib.util.Telegram.sendText(token, chat, text(d))
        if (d.includeTrips) {
            val photos = d.trips.flatMap { t ->
                val cap = "${T.toDate(t.timestamp).format(dmy)} ${T.time(t.timestamp)} — ${t.amount.som()}" +
                    (if (t.route.isNotBlank()) " — ${t.route}" else "")
                t.imageList().mapNotNull { path ->
                    uz.pat.kotib.sync.DataSync.compress(path)?.let { uz.pat.kotib.util.Telegram.Photo(it, cap) }
                }
            }
            uz.pat.kotib.util.Telegram.sendPhotos(token, chat, photos)
        }
        uz.pat.kotib.util.Telegram.sendDocument(token, chat, pdf(ctx, d), title(d))
    }

    /** Jadval va skrinshotlar bilan PDF */
    fun pdf(ctx: Context, d: Data): File {
        val doc = PdfDocument()
        val W = 595
        val H = 842
        val margin = 40f
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var y = 0f

        val titleP = Paint().apply { textSize = 18f; typeface = Typeface.DEFAULT_BOLD; color = Color.BLACK; isAntiAlias = true }
        val headP = Paint().apply { textSize = 12f; typeface = Typeface.DEFAULT_BOLD; color = Color.BLACK; isAntiAlias = true }
        val textP = Paint().apply { textSize = 11f; color = Color.BLACK; isAntiAlias = true }
        val mutedP = Paint().apply { textSize = 10f; color = Color.DKGRAY; isAntiAlias = true }
        val lineP = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.8f }

        fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
            y = margin
        }

        fun ensure(space: Float) {
            if (page == null || y + space > H - margin) newPage()
        }

        fun line(text: String, p: Paint, gap: Float = 6f) {
            ensure(p.textSize + gap)
            y += p.textSize
            page!!.canvas.drawText(text, margin, y, p)
            y += gap
        }

        fun row(cols: List<String>, xs: List<Float>, p: Paint) {
            ensure(p.textSize + 10f)
            y += p.textSize
            cols.forEachIndexed { i, c ->
                val maxW = (if (i + 1 < xs.size) xs[i + 1] else (W - margin)) - xs[i] - 6f
                var s = c
                while (s.isNotEmpty() && p.measureText(s) > maxW) s = s.dropLast(1)
                page!!.canvas.drawText(if (s.length < c.length) s.dropLast(1) + "…" else s, xs[i], y, p)
            }
            y += 5f
            page!!.canvas.drawLine(margin, y, W - margin, y, lineP)
            y += 4f
        }

        newPage()
        line(title(d), titleP, 4f)
        if (d.name.isNotBlank()) line("Xodim: ${d.name}", textP)
        line("Tayyorlangan: ${LocalDate.now().format(dmy)}", mutedP, 14f)

        if (d.includeWork) {
            line("Qo'shimcha ish kunlari", headP, 8f)
            val xs = listOf(margin, margin + 28f, margin + 110f, margin + 200f, margin + 250f, margin + 340f)
            row(listOf("№", "Sana", "Kun", "Soat", "Summa", "Izoh"), xs, headP)
            d.work.forEachIndexed { i, w ->
                val date = LocalDate.parse(w.date)
                row(
                    listOf("${i + 1}", date.format(dmy), wd(date), fmtHours(w.hours), if (w.amount > 0) w.amount.som() else "—", w.note),
                    xs, textP,
                )
            }
            val money = d.work.sumOf { it.amount }
            val hrs = d.work.sumOf { it.hours }
            line(
                "Jami: ${d.work.size} kun, ${fmtHours(hrs)} soat" + (if (money > 0) ", ${money.som()}" else ""),
                headP, 4f,
            )
            line("Haq koeffitsienti: ${fmtMult(d.multiplier)} — to'lanadigan soat: ${fmtHours(hrs * d.multiplier)}", textP, 18f)
        }

        if (d.includeTrips) {
            line("Ish yo'li harajatlari (taksi) — kompensatsiya", headP, 8f)
            val xs = listOf(margin, margin + 28f, margin + 120f, margin + 210f, margin + 400f)
            row(listOf("№", "Sana", "Summa", "Yo'nalish / izoh", "Holat"), xs, headP)
            d.trips.forEachIndexed { i, t ->
                row(
                    listOf(
                        "${i + 1}",
                        T.toDate(t.timestamp).format(dmy) + " " + T.time(t.timestamp),
                        t.amount.som(),
                        listOf(t.route, t.note).filter { it.isNotBlank() }.joinToString(" · "),
                        if (t.compensated) "Qoplangan" else "Kutilmoqda",
                    ),
                    xs, textP,
                )
            }
            val pending = d.trips.filter { !it.compensated }.sumOf { it.amount }
            line("Jami: ${d.trips.size} ta, ${d.trips.sumOf { it.amount }.som()}", headP, 4f)
            if (pending > 0) line("Qoplanishi kerak: ${pending.som()}", headP, 14f)

            // Har bir skrinshot alohida sahifada
            d.trips.forEachIndexed { i, t ->
                t.imageList().forEach { path ->
                    val bmp = TripRepo.thumb(path, 900) ?: return@forEach
                    newPage()
                    line(
                        "${i + 1}. ${T.toDate(t.timestamp).format(dmy)} — ${t.amount.som()}" +
                            (if (t.route.isNotBlank()) " — ${t.route}" else ""),
                        headP, 10f,
                    )
                    val availW = W - 2 * margin
                    val availH = H - margin - y
                    val scale = minOf(availW / bmp.width, availH / bmp.height)
                    val w = bmp.width * scale
                    val h = bmp.height * scale
                    val left = margin + (availW - w) / 2
                    page!!.canvas.drawBitmap(bmp, null, RectF(left, y, left + w, y + h), null)
                    bmp.recycle()
                }
            }
        }

        page?.let { doc.finishPage(it) }
        val dir = File(ctx.cacheDir, "reports").apply { mkdirs() }
        val safeName = d.name.ifBlank { "Xodim" }.replace(Regex("[^A-Za-z0-9А-Яа-яЁёʻ‘' _-]"), "").replace(' ', '_')
        val file = File(dir, "Hisobot_${safeName}_${d.month}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun share(ctx: Context, d: Data, file: File?) {
        val text = text(d)
        val i = Intent(Intent.ACTION_SEND)
            .putExtra(Intent.EXTRA_SUBJECT, title(d) + (if (d.name.isNotBlank()) " — ${d.name}" else ""))
            .putExtra(Intent.EXTRA_TEXT, text)
        if (file != null) {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
            i.setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            i.setType("text/plain")
        }
        ctx.startActivity(Intent.createChooser(i, "Buxgalterga yuborish").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/**
 * Buxgalterga qo'shimcha ish hisoboti — foydalanuvchining odatiy shaklida, summasiz:
 *
 * Полный день (9:00 до 18:00)
 * 03.10.2026
 *
 * По часу
 * 03.10.2026 18:00 до 21:00
 */
object WorkReport {
    private val dmy = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    /** "09:00" -> "9:00" */
    fun short(t: String): String = if (t.length == 5 && t[0] == '0') t.substring(1) else t

    private fun minutes(t: String): Int? {
        val p = t.split(":")
        val h = p.getOrNull(0)?.toIntOrNull() ?: return null
        val m = p.getOrNull(1)?.toIntOrNull() ?: 0
        return h * 60 + m
    }

    /** Oraliq soati; tugash boshlanishdan kichik bo'lsa — yarim tundan o'tgan (22:00 до 2:00 = 4 soat) */
    fun hoursBetween(start: String?, end: String?): Double {
        val s = start?.let { minutes(it) } ?: return 0.0
        val e = end?.let { minutes(it) } ?: return 0.0
        var diff = e - s
        if (diff <= 0) diff += 24 * 60
        return diff / 60.0
    }

    fun text(days: List<WorkDay>, workStart: String, workEnd: String): String {
        val sorted = days.sortedBy { it.date }
        val full = sorted.filter { it.fullDay }
        val hourly = sorted.filter { (it.startTime != null && it.endTime != null) || (!it.fullDay && it.hours > 0) }
        return buildString {
            if (full.isNotEmpty()) {
                appendLine("Полный день (${short(workStart)} до ${short(workEnd)})")
                full.forEach { appendLine(LocalDate.parse(it.date).format(dmy)) }
            }
            if (hourly.isNotEmpty()) {
                if (full.isNotEmpty()) appendLine() // bo'limlar orasida bitta bo'sh qator
                appendLine("По часу")
                hourly.forEach { w ->
                    val d = LocalDate.parse(w.date).format(dmy)
                    val s = w.startTime
                    val e = w.endTime
                    if (s != null && e != null) appendLine("$d ${short(s)} до ${short(e)}")
                    else appendLine("$d — ${fmtHours(w.hours)} ч")
                }
            }
        }.trimEnd()
    }

    suspend fun load(ctx: Context, month: YearMonth): String {
        val dao = AppDb.get(ctx).dao()
        val days = dao.workDaysNow(month.atDay(1).toString(), month.plusMonths(1).atDay(1).toString())
        val p = Prefs(ctx)
        return text(days, p.workStart, p.workEnd)
    }

    fun share(ctx: Context, text: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        ctx.startActivity(Intent.createChooser(i, "Buxgalterga yuborish").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
