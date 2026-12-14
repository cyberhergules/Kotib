package uz.pat.kotib.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.tasks.TaskFiles
import java.io.File

/**
 * Vazifa oynasidagi "Rasm/video · Kamera · Ovoz" qatori va biriktirilgan fayllar.
 * [added] — shu oynada yangi qo'shilganlar (bekor qilinsa o'chiriladi).
 */
@Composable
fun AttachmentEditor(
    files: List<String>,
    onFiles: (List<String>) -> Unit,
    added: MutableList<String>,
    onRecording: (Boolean) -> Unit = {},
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableIntStateOf(0) }
    // Lambda ichida eng so'nggi ro'yxat (ketma-ket qo'shilganda yo'qolmasligi uchun)
    val current = remember { mutableListOf<String>() }
    if (current != files) {
        current.clear()
        current.addAll(files)
    }

    fun add(path: String) {
        added += path
        current += path
        onFiles(current.toList())
    }

    // ---------- Galereyadan ----------
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy += uris.size
        scope.launch {
            var failed = 0
            for (u in uris) {
                val p = TaskFiles.import(ctx, u)
                if (p != null) add(p) else failed++
                busy--
            }
            if (failed > 0) Toast.makeText(ctx, "$failed ta fayl qo'shilmadi", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- Kamera ----------
    var cameraFile by remember { mutableStateOf<File?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile ?: return@rememberLauncherForActivityResult
        cameraFile = null
        if (!ok) {
            f.delete()
            return@rememberLauncherForActivityResult
        }
        busy++
        scope.launch {
            if (TaskFiles.finishCameraPhoto(f)) add(f.path) else f.delete()
            busy--
        }
    }

    // ---------- Ovoz yozish ----------
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recFile by remember { mutableStateOf<File?>(null) }
    var recStart by remember { mutableLongStateOf(0L) }
    var recSec by remember { mutableLongStateOf(0L) }

    fun stopRec(keep: Boolean) {
        val r = recorder ?: return
        recorder = null
        onRecording(false)
        val ok = try {
            r.stop()
            true
        } catch (_: RuntimeException) {
            false // juda qisqa yozuv
        }
        r.release()
        val f = recFile
        recFile = null
        if (keep && ok && f != null && f.length() > 0) add(f.path) else f?.delete()
    }

    fun startRec() {
        val f = TaskFiles.newFile(ctx, "ovoz", "m4a")
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64_000)
            r.setAudioSamplingRate(44_100)
            r.setAudioChannels(1)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release()
            f.delete()
            Toast.makeText(ctx, "Mikrofon ishlamadi", Toast.LENGTH_SHORT).show()
            return
        }
        recFile = f
        recStart = System.currentTimeMillis()
        recSec = 0
        recorder = r
        onRecording(true)
    }

    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRec() else Toast.makeText(ctx, "Mikrofonga ruxsat kerak", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(recorder) {
        while (recorder != null) {
            recSec = (System.currentTimeMillis() - recStart) / 1000
            delay(250)
        }
    }

    // ---------- Ovozni tinglash ----------
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf<String?>(null) }

    fun stopPlay() {
        player?.let {
            try {
                it.stop()
            } catch (_: Exception) {
            }
            it.release()
        }
        player = null
        playing = null
    }

    fun togglePlay(path: String) {
        if (playing == path) {
            stopPlay()
            return
        }
        stopPlay()
        try {
            val mp = MediaPlayer()
            mp.setDataSource(path)
            mp.setOnCompletionListener { stopPlay() }
            mp.prepare()
            mp.start()
            player = mp
            playing = path
        } catch (_: Exception) {
            Toast.makeText(ctx, "Yozuvni ochib bo'lmadi", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopPlay()
            stopRec(keep = false)
        }
    }

    Column(Modifier.fillMaxWidth()) {
        if (recorder != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFD92D20)))
                Text(
                    "  ${TaskFiles.mmss(recSec)}",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { stopRec(keep = false) }) { Text("✕") }
                TextButton(onClick = { stopRec(keep = true) }) { Text("✓", fontWeight = FontWeight.Bold) }
            }
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AttachButton("🖼", "Rasm yoki video") {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                }
                AttachButton("📷", "Kamera") {
                    val f = TaskFiles.newFile(ctx, "foto", "jpg")
                    cameraFile = f
                    try {
                        camera.launch(TaskFiles.uri(ctx, f))
                    } catch (_: Exception) {
                        cameraFile = null
                        Toast.makeText(ctx, "Kamera ochilmadi", Toast.LENGTH_SHORT).show()
                    }
                }
                AttachButton("🎙", "Ovozli yozuv") {
                    stopPlay()
                    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        startRec()
                    } else {
                        micPerm.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            }
        }

        if (files.isNotEmpty() || busy > 0) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                files.forEach { path ->
                    AttachmentTile(
                        path = path,
                        playing = playing == path,
                        onClick = {
                            if (TaskFiles.kind(path) == TaskFiles.Kind.AUDIO) togglePlay(path) else TaskFiles.open(ctx, path)
                        },
                        onRemove = {
                            if (playing == path) stopPlay()
                            current.remove(path)
                            onFiles(current.toList())
                            // Shu oynada qo'shilgan bo'lsa — darhol o'chiramiz; eskisi saqlanganda o'chadi
                            if (added.remove(path)) File(path).delete()
                        },
                    )
                }
                if (busy > 0) {
                    Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachButton(icon: String, description: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.size(48.dp).semantics { contentDescription = description },
    ) {
        Box(contentAlignment = Alignment.Center) { Text(icon, fontSize = 20.sp) }
    }
}

/** Bitta biriktirma: rasm/video — kichik ko'rinish, ovoz — ▶ va davomiyligi */
@Composable
fun AttachmentTile(path: String, playing: Boolean, onClick: () -> Unit, onRemove: (() -> Unit)?) {
    val kind = remember(path) { TaskFiles.kind(path) }
    val thumb by produceState<android.graphics.Bitmap?>(null, path) {
        value = if (kind == TaskFiles.Kind.AUDIO) null else withContext(Dispatchers.IO) { TaskFiles.thumb(path) }
    }
    val dur by produceState<String?>(null, path) {
        value = if (kind == TaskFiles.Kind.IMAGE) null else withContext(Dispatchers.IO) { TaskFiles.duration(path) }
    }
    Box(Modifier.padding(top = 6.dp, end = 6.dp)) {
        Box(
            Modifier
                .size(width = if (kind == TaskFiles.Kind.AUDIO) 96.dp else 76.dp, height = 76.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (kind == TaskFiles.Kind.AUDIO && playing) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                .clickable { onClick() },
            contentAlignment = Alignment.Center,
        ) {
            when (kind) {
                TaskFiles.Kind.AUDIO -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (playing) "⏸" else "▶", fontSize = 24.sp, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(2.dp))
                    Text("🎙 " + (dur ?: "ovoz"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> {
                    val b = thumb
                    if (b != null) {
                        Image(b.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                    } else {
                        Text(if (kind == TaskFiles.Kind.VIDEO) "🎬" else "🖼", fontSize = 24.sp)
                    }
                    if (kind == TaskFiles.Kind.VIDEO) {
                        Box(Modifier.size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                            Text("▶", color = Color.White, fontSize = 14.sp)
                        }
                        dur?.let {
                            Text(
                                it,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
        if (onRemove != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(start = 0.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .clickable { onRemove() },
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Fayl yo'llarini qisqa yozuvga aylantiradi: "📎 2 · 🎙 1" */
fun attachmentSummary(paths: List<String>): String? {
    if (paths.isEmpty()) return null
    val audio = paths.count { TaskFiles.kind(it) == TaskFiles.Kind.AUDIO }
    val media = paths.size - audio
    return listOfNotNull(
        if (media > 0) "📎 $media" else null,
        if (audio > 0) "🎙 $audio" else null,
    ).joinToString(" ")
}
