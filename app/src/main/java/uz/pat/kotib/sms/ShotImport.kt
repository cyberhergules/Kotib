package uz.pat.kotib.sms

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Expense
import uz.pat.kotib.util.T
import uz.pat.kotib.widget.KotibWidget
import java.time.LocalDate
import java.time.LocalTime
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Bank ilovasidagi "Tarix" skrinshotidan harajatlarni o'qish (uzun skrinshot ham bo'ladi).
 * Har bir qator: chapda — qayerga (HAMKORBANK ATB) va turi (O'tkazmalar), o'ngda — summa (-20 000 UZS) va vaqt (Kecha 17:41).
 * Sana sarlavhalari: "8 Dekabr, Kecha", "7 Dekabr".
 */
object ShotImport {

    data class Row(
        val ts: Long,
        val amount: Long,
        val isIncome: Boolean,
        val merchant: String,
        val kind: String,
        val category: String?,
        val duplicate: Boolean,
    )

    private data class L(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int, val width: Int) {
        val cy get() = (top + bottom) / 2
        val h get() = bottom - top
        val isRight get() = left > width * 0.45
    }

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    private val months = listOf(
        "yan|янв|jan", "fev|фев|feb", "mar|мар", "apr|апр", "may|ма[йя]", "iyun|июн|jun",
        "iyul|июл|jul", "avg|авг|aug", "sen|сен|sep", "okt|окт|oct", "noy|ноя|nov", "dek|дек|dec",
    )
    private val headerRe = Regex("^(\\d{1,2})\\s+([A-Za-zА-Яа-яЁёʻ'`’]+)")
    private val amountRe = Regex("^([+\\-−–—])?\\s*(\\d{1,3}(?:[ \\u00A0.,]\\d{3})+|\\d{1,9})(?:[.,]\\d{1,2})?\\s*(UZS|uzs|so['ʻ’`]?m|сум|SUM|sum)?$")
    private val timeRe = Regex("^(Bugun|Kecha|Сегодня|Вчера|Today|Yesterday)?\\s*,?\\s*(\\d{1,2})[:.](\\d{2})$", RegexOption.IGNORE_CASE)
    private val kindRe = Regex("^(O['ʻ’`]?tkazma\\w*|To['ʻ’`]?lov\\w*|Boshqa\\w*|Перевод\\w*|Оплат\\w*|Прочее|Платеж\\w*|Пополнен\\w*|Transfer\\w*|Payment\\w*|Other\\w*|Kirim\\w*|Chiqim\\w*)$", RegexOption.IGNORE_CASE)

    private fun monthOf(word: String): Int? {
        val w = word.lowercase()
        months.forEachIndexed { i, re -> if (Regex("^($re)").containsMatchIn(w)) return i + 1 }
        return null
    }

    // ---------------- OCR ----------------

    private suspend fun ocr(bmp: Bitmap): List<com.google.mlkit.vision.text.Text.Line> = suspendCancellableCoroutine { cont ->
        recognizer.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { r -> if (cont.isActive) cont.resume(r.textBlocks.flatMap { it.lines }) }
            .addOnFailureListener { if (cont.isActive) cont.resume(emptyList()) }
    }

    /** Uzun skrinshot bo'laklarga bo'linib o'qiladi (ML Kit katta rasmni kichraytirib yuboradi) */
    private suspend fun lines(ctx: Context, uri: Uri): List<L> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0) return emptyList()
        var sample = 1
        while (o.outWidth / sample > 1400) sample *= 2
        val full = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return emptyList()
        val w = full.width
        val chunk = (w * 2.0).toInt()
        val overlap = (w * 0.25).toInt()
        val out = mutableListOf<L>()
        var y = 0
        while (y < full.height) {
            val h = min(chunk, full.height - y)
            val part = Bitmap.createBitmap(full, 0, y, w, h)
            for (line in ocr(part)) {
                val b = line.boundingBox ?: continue
                // bo'laklar ustma-ust tushgan joyda ikki marta olinmasin
                if (y > 0 && b.top < overlap / 2) continue
                if (y + h < full.height && b.bottom > h - overlap / 2) continue
                out.add(L(line.text.trim(), b.left, b.top + y, b.right, b.bottom + y, w))
            }
            if (y + h >= full.height) break
            y += h - overlap
        }
        return out.sortedWith(compareBy({ it.top }, { it.left }))
    }

    // ---------------- Tahlil ----------------

    private fun money(s: String): Long? = s.replace(Regex("[ \\u00A0.,]"), "").toLongOrNull()

    private fun parse(all: List<L>): List<Triple<Long, Long, Pair<Boolean, Pair<String, String>>>> {
        val today = LocalDate.now()
        val res = mutableListOf<Triple<Long, Long, Pair<Boolean, Pair<String, String>>>>()
        // sana sarlavhalari (y bo'yicha)
        val headers = all.mapNotNull { l ->
            if (l.isRight) return@mapNotNull null
            val m = headerRe.find(l.text) ?: return@mapNotNull null
            val day = m.groupValues[1].toInt()
            val mon = monthOf(m.groupValues[2]) ?: return@mapNotNull null
            var year = today.year
            if (mon > today.monthValue) year -= 1
            val d = try { LocalDate.of(year, mon, day) } catch (_: Exception) { return@mapNotNull null }
            l.top to d
        }
        val used = HashSet<L>()
        for (a in all) {
            if (!a.isRight) continue
            val am = amountRe.find(a.text.replace("−", "-")) ?: continue
            val sign = am.groupValues[1]
            val cur = am.groupValues[3]
            if (sign.isEmpty() && cur.isEmpty()) continue
            val amount = money(am.groupValues[2]) ?: continue
            if (amount <= 0) continue
            // vaqt — summaning tagida
            val t = all.firstOrNull { it !== a && it.isRight && it.top >= a.top + a.h / 2 && it.top <= a.bottom + a.h * 2 && timeRe.containsMatchIn(it.text) }
                ?: continue
            val tm = timeRe.find(t.text) ?: continue
            val hh = tm.groupValues[2].toInt()
            val mm = tm.groupValues[3].toInt()
            if (hh > 23 || mm > 59) continue
            // sana: "Bugun/Kecha" yoki tepadagi eng yaqin sarlavha
            val rel = tm.groupValues[1].lowercase()
            val date = when {
                rel.startsWith("bug") || rel.startsWith("сег") || rel.startsWith("tod") -> today
                rel.startsWith("kech") || rel.startsWith("вчер") || rel.startsWith("yes") -> today.minusDays(1)
                else -> headers.lastOrNull { it.first < a.top }?.second ?: continue
            }
            // qayerga — chapda, summa bilan bir balandlikda
            val merchantLine = all.filter { !it.isRight && it !in used && abs(it.cy - a.cy) < max(a.h, it.h) * 1.2 && !kindRe.matches(it.text) && headerRe.find(it.text) == null }
                .minByOrNull { abs(it.cy - a.cy) } ?: continue
            val merchant = merchantLine.text.uppercase().take(40)
            used.add(merchantLine)
            val kind = all.firstOrNull { !it.isRight && it.top >= (merchantLine.bottom - merchantLine.h / 3) && it.top <= merchantLine.bottom + merchantLine.h * 2 && kindRe.matches(it.text) }?.text.orEmpty()
            val ts = date.atTime(LocalTime.of(hh, mm)).atZone(T.zone).toInstant().toEpochMilli()
            val income = sign == "+"
            res.add(Triple(ts, amount, income to (merchant to kind)))
        }
        // uzun skrinshotda takrorlangan qatorlar (bir xil vaqt, summa, joy) — bittasi qoladi
        return res.distinctBy { "${it.first}|${it.second}|${it.third.first}|${it.third.second.first.take(12)}" }
            .sortedByDescending { it.first }
    }

    /** Skrinshotlardan yozuvlar ro'yxati (bazada borlari "duplicate" deb belgilanadi) */
    suspend fun read(ctx: Context, uris: List<Uri>): List<Row> {
        val all = mutableListOf<Triple<Long, Long, Pair<Boolean, Pair<String, String>>>>()
        for (u in uris) all += parse(lines(ctx, u))
        val dao = AppDb.get(ctx).dao()
        return all.distinctBy { "${it.first}|${it.second}|${it.third.first}|${it.third.second.first.take(12)}" }.map { (ts, amount, rest) ->
            val (income, mk) = rest
            val (merchant, kind) = mk
            val dup = dao.findSimilar(amount, income, ts - 3 * 60_000L, ts + 3 * 60_000L) != null
            val category = when {
                income -> null
                else -> dao.ruleFor(merchant)?.category ?: Categorizer.guess(merchant)
                    ?: if (kind.contains("tkazma", true) || kind.contains("перевод", true)) "O'tkazma" else null
            }
            Row(ts, amount, income, merchant, kind, category, dup)
        }.sortedByDescending { it.ts }
    }

    suspend fun save(ctx: Context, rows: List<Row>, card: String?): Int {
        val dao = AppDb.get(ctx).dao()
        var n = 0
        for (r in rows) {
            r.category?.let { Categorizer.ensure(ctx, it) }
            val id = dao.insertExpense(
                Expense(
                    amount = r.amount,
                    isIncome = r.isIncome,
                    category = r.category,
                    merchant = r.merchant,
                    card = card,
                    source = "STMT",
                    rawText = listOf(r.merchant, r.kind).filter { it.isNotBlank() }.joinToString(" · "),
                    timestamp = r.ts,
                    note = "Skrinshotdan",
                    smsKey = "shot|${r.ts}|${r.amount}|${r.isIncome}|${r.merchant.take(12)}",
                ),
            )
            if (id > 0) n++
        }
        KotibWidget.refresh(ctx)
        return n
    }
}
