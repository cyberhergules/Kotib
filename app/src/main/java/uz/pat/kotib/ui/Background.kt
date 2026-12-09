package uz.pat.kotib.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uz.pat.kotib.util.Prefs
import java.io.File

/** Sahifalar foni: bitta rasm hamma sahifalarga, ustida xiralik qatlami (matn o'qilishi uchun) */
object BgState {
    var path by mutableStateOf("")
    var dim by mutableStateOf(0.55f)
    var version by mutableIntStateOf(0)
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        val p = Prefs(ctx)
        path = p.bgPath
        dim = p.bgDim
        loaded = true
    }

    fun setDim(ctx: Context, v: Float) {
        dim = v
        Prefs(ctx).bgDim = v
    }

    /** Rasmni ilova papkasiga kichraytirib nusxalaydi (eng uzun tomoni 1600px) */
    suspend fun set(ctx: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var sample = 1
            while (maxOf(o.outWidth, o.outHeight) / sample > 3200) sample *= 2
            var bmp = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@withContext false
            val longest = maxOf(bmp.width, bmp.height)
            if (longest > 1600) {
                val k = 1600.0 / longest
                bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt(), (bmp.height * k).toInt(), true)
            }
            val f = File(ctx.filesDir, "fon.jpg")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            Prefs(ctx).bgPath = f.absolutePath
            withContext(Dispatchers.Main) {
                path = f.absolutePath
                version++
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clear(ctx: Context) {
        try { File(ctx.filesDir, "fon.jpg").delete() } catch (_: Exception) { }
        Prefs(ctx).bgPath = ""
        path = ""
        version++
    }
}

/** Fon rasmi + xiralik qatlami. Rasm yo'q bo'lsa — hech narsa chizmaydi */
@Composable
fun AppBackground() {
    val ctx = LocalContext.current
    BgState.load(ctx)
    val path = BgState.path
    val version = BgState.version
    val img by produceState<ImageBitmap?>(null, path, version) {
        value = if (path.isBlank()) null else withContext(Dispatchers.IO) {
            try { BitmapFactory.decodeFile(path)?.asImageBitmap() } catch (_: Exception) { null }
        }
    }
    val bmp = img ?: return
    Box(Modifier.fillMaxSize()) {
        Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = BgState.dim)))
    }
}

fun hasBackground(): Boolean = BgState.path.isNotBlank()
