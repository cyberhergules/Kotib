package uz.pat.kotib.trips

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Expense
import uz.pat.kotib.data.WorkTrip
import uz.pat.kotib.data.imageList
import uz.pat.kotib.widget.KotibWidget
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume

/** Ish yo'li (taksi) yozuvlari bilan ishlash */
object TripRepo {

    private fun dir(ctx: Context): File = File(ctx.filesDir, "trips").apply { mkdirs() }

    /** Galereyadagi rasmni ilova xotirasiga nusxalaydi (keyin o'chirilsa ham saqlanib qoladi) */
    fun copyImage(ctx: Context, uri: Uri): String? = try {
        val f = File(dir(ctx), UUID.randomUUID().toString() + ".jpg")
        ctx.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
        if (f.exists() && f.length() > 0) f.absolutePath else null
    } catch (_: Exception) {
        null
    }

    /** Rasm olingan vaqt (bo'lmasa — hozir) */
    fun imageTime(ctx: Context, uri: Uri): Long {
        try {
            ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATE_TAKEN), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) {
                    val t = c.getLong(0)
                    if (t > 0) return t
                }
            }
        } catch (_: Exception) {
        }
        return System.currentTimeMillis()
    }

    /** Saqlaydi va kerak bo'lsa umumiy harajatlarga ham yozadi (Yo'l haqqi, naqd) */
    suspend fun save(ctx: Context, trip: WorkTrip, alsoExpense: Boolean): Long {
        val dao = AppDb.get(ctx).dao()
        var t = trip
        val linked = t.expenseId
        if (alsoExpense && t.amount > 0) {
            val e = Expense(
                id = linked ?: 0L,
                amount = t.amount,
                category = "Yo'l haqqi",
                merchant = "TAKSI (ish)" + (if (t.route.isNotBlank()) " " + t.route.uppercase() else ""),
                card = "NAQD",
                source = "MANUAL",
                timestamp = t.timestamp,
                note = "Ish yo'li — kompensatsiya",
            )
            if (linked == null || dao.expense(linked) == null) {
                val newId = dao.insertExpense(e.copy(id = 0))
                t = t.copy(expenseId = newId)
            } else {
                dao.updateExpense(e)
            }
        } else if (!alsoExpense && linked != null) {
            dao.deleteExpenseById(linked)
            t = t.copy(expenseId = null)
        }
        val id = dao.upsertTrip(t)
        KotibWidget.refresh(ctx)
        return if (t.id == 0L) id else t.id
    }

    suspend fun delete(ctx: Context, trip: WorkTrip) {
        val dao = AppDb.get(ctx).dao()
        trip.expenseId?.let { dao.deleteExpenseById(it) }
        trip.imageList().forEach { try { File(it).delete() } catch (_: Exception) { } }
        dao.deleteTrip(trip)
        KotibWidget.refresh(ctx)
    }

    /** Kichik ko'rinish uchun rasmni yuklaydi */
    fun thumb(path: String, maxSize: Int): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var sample = 1
        while (o.outWidth / sample > maxSize * 2 || o.outHeight / sample > maxSize * 2) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (_: Exception) {
        null
    }
}

/** Skrinshotdagi summani o'qishga urinadi (Yandex Go va boshqalar) */
object Ocr {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun text(ctx: Context, uri: Uri): String = suspendCancellableCoroutine { cont ->
        try {
            val image = InputImage.fromFilePath(ctx, uri)
            recognizer.process(image)
                .addOnSuccessListener { if (cont.isActive) cont.resume(it.text) }
                .addOnFailureListener { if (cont.isActive) cont.resume("") }
        } catch (_: Exception) {
            if (cont.isActive) cont.resume("")
        }
    }

    private val withCurrency = Regex(
        """(\d{1,3}(?:[  .,]\d{3})+|\d{3,7})\s*(?:сум|cym|CYM|сyм|sum|SUM|so['‘’`ʻ]?m|UZS|uzs)""",
    )
    private val grouped = Regex("""(?<![\d.,])(\d{1,3}(?:[  ]\d{3})+)(?![\d])""")

    /** Matndan taksi narxini taxmin qiladi: avval "сум" yonidagi raqam, bo'lmasa eng katta guruhlangan son */
    fun amount(text: String): Long? {
        fun num(s: String) = s.replace(Regex("[  .,]"), "").toLongOrNull()
        val withCur = withCurrency.findAll(text).mapNotNull { num(it.groupValues[1]) }
            .filter { it in 1_000L..3_000_000L }.toList()
        if (withCur.isNotEmpty()) return withCur.max()
        val g = grouped.findAll(text).mapNotNull { num(it.groupValues[1]) }
            .filter { it in 1_000L..3_000_000L }.toList()
        return g.maxOrNull()
    }
}
