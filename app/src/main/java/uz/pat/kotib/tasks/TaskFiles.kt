package uz.pat.kotib.tasks

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.util.LruCache
import android.util.Size
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Task
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Vazifaga biriktirilgan rasm, video va ovozli yozuvlar.
 * Fayllar ilovaning ichki papkasida (files/vazifa/) saqlanadi, vazifada — yo'llari, har biri yangi qatorda.
 */
object TaskFiles {

    enum class Kind { IMAGE, VIDEO, AUDIO }

    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif")
    private val VIDEO_EXT = setOf("mp4", "3gp", "mkv", "webm", "mov", "m4v")

    fun dir(ctx: Context): File = File(ctx.filesDir, "vazifa").apply { mkdirs() }

    fun list(s: String): List<String> = s.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

    fun join(l: List<String>): String = l.joinToString("\n")

    fun kind(path: String): Kind {
        val ext = path.substringAfterLast('.', "").lowercase()
        return when (ext) {
            in IMAGE_EXT -> Kind.IMAGE
            in VIDEO_EXT -> Kind.VIDEO
            else -> Kind.AUDIO
        }
    }

    fun mime(path: String): String = when (val ext = path.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "mp4", "m4v" -> "video/mp4"
        "3gp" -> "video/3gpp"
        "mov" -> "video/quicktime"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    /** "rasm_20261209_165012_123.jpg" kabi yangi fayl */
    fun newFile(ctx: Context, prefix: String, ext: String): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(dir(ctx), "${prefix}_${stamp}_${(100..999).random()}.$ext")
    }

    fun uri(ctx: Context, file: File): Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)

    /** Galereyadan tanlangan rasm/videoni ilova papkasiga ko'chiradi. Rasm kichraytiriladi (2048px) va to'g'ri buriladi. */
    suspend fun import(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val cr = ctx.contentResolver
        val mime = cr.getType(uri).orEmpty()
        try {
            when {
                mime.startsWith("image/") -> {
                    val out = newFile(ctx, "rasm", "jpg")
                    if (saveImage({ cr.openInputStream(uri) }, out)) out.path else null
                }
                mime.startsWith("video/") || mime.startsWith("audio/") -> {
                    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                        ?: if (mime.startsWith("video/")) "mp4" else "m4a"
                    val out = newFile(ctx, if (mime.startsWith("video/")) "video" else "ovoz", ext)
                    cr.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } } ?: return@withContext null
                    if (out.length() > 0) out.path else null.also { out.delete() }
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Kameradan olingan rasmni joyida kichraytiradi va buradi */
    suspend fun finishCameraPhoto(file: File): Boolean = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() == 0L) return@withContext false
        val tmp = File(file.parentFile, file.name + ".tmp")
        val ok = saveImage({ file.inputStream() }, tmp)
        if (ok) {
            file.delete()
            tmp.renameTo(file)
        } else {
            tmp.delete()
        }
        ok
    }

    private fun saveImage(open: () -> InputStream?, out: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
        var sample = 1
        while (bounds.outWidth / sample > 4096 || bounds.outHeight / sample > 4096) sample *= 2
        var bmp = open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return false
        val rotation = try {
            open()?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) {
            0f
        }
        val longest = maxOf(bmp.width, bmp.height)
        val k = if (longest > 2048) 2048f / longest else 1f
        if (k < 1f || rotation != 0f) {
            val m = Matrix().apply {
                postScale(k, k)
                postRotate(rotation)
            }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        return out.length() > 0
    }

    // ---------- Ko'rish ----------

    private val thumbs = LruCache<String, Bitmap>(40)

    fun thumb(path: String): Bitmap? {
        thumbs.get(path)?.let { return it }
        val f = File(path)
        if (!f.exists()) return null
        val b = try {
            when (kind(path)) {
                Kind.IMAGE -> ThumbnailUtils.createImageThumbnail(f, Size(256, 256), null)
                Kind.VIDEO -> ThumbnailUtils.createVideoThumbnail(f, Size(256, 256), null)
                Kind.AUDIO -> null
            }
        } catch (_: Exception) {
            null
        }
        if (b != null) thumbs.put(path, b)
        return b
    }

    /** Video/ovoz davomiyligi: "0:42" */
    fun duration(path: String): String? = try {
        val r = MediaMetadataRetriever()
        r.setDataSource(path)
        val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        r.release()
        ms?.let { mmss(it / 1000) }
    } catch (_: Exception) {
        null
    }

    fun mmss(sec: Long): String = "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"

    /** Rasm yoki videoni telefonning o'z ko'ruvchisida ochadi */
    fun open(ctx: Context, path: String) {
        val f = File(path)
        if (!f.exists()) {
            Toast.makeText(ctx, "Fayl topilmadi", Toast.LENGTH_SHORT).show()
            return
        }
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri(ctx, f), mime(path))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(i)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(ctx, "Ochadigan ilova topilmadi", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- Tozalash ----------

    /** Hech bir vazifada ishlatilmayotgan fayllarni o'chiradi */
    suspend fun cleanup(ctx: Context, paths: Collection<String>) = withContext(Dispatchers.IO) {
        if (paths.isEmpty()) return@withContext
        val dao = AppDb.get(ctx).dao()
        val base = dir(ctx).canonicalPath
        for (p in paths.toSet()) {
            val f = File(p)
            if (!f.canonicalPath.startsWith(base)) continue
            if (dao.tasksUsingFile(p) == 0) {
                f.delete()
                thumbs.remove(p)
            }
        }
    }
}

fun Task.fileList(): List<String> = TaskFiles.list(files)
