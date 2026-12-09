package uz.pat.kotib.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Task
import uz.pat.kotib.data.VoiceNote
import uz.pat.kotib.tasks.TaskFiles
import uz.pat.kotib.tasks.TaskOps
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.voice.VoiceInbox
import java.io.File
import java.time.LocalDate

/** Bosib turilganda ovoz yozadi (AAC, 16 kHz, mono — kichik fayl) */
private class HoldRecorder(private val ctx: Context) {
    private var rec: MediaRecorder? = null
    private var file: File? = null
    var startedAt = 0L
        private set

    fun start(): Boolean {
        val f = TaskFiles.newFile(ctx, "buyruq", "aac")
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(16_000)
            r.setAudioEncodingBitRate(32_000)
            r.setAudioChannels(1)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
        } catch (_: Exception) {
            r.release()
            f.delete()
            return false
        }
        rec = r
        file = f
        startedAt = System.currentTimeMillis()
        return true
    }

    /** Yozuv fayli va davomiyligi (ms); juda qisqa yoki xato bo'lsa null */
    fun stop(): Pair<File, Long>? {
        val r = rec ?: return null
        rec = null
        val f = file
        file = null
        val dur = System.currentTimeMillis() - startedAt
        val ok = try {
            r.stop()
            true
        } catch (_: RuntimeException) {
            false
        }
        r.release()
        if (!ok || f == null || f.length() == 0L) {
            f?.delete()
            return null
        }
        return f to dur
    }

    fun cancel() {
        stop()?.first?.delete()
    }
}

fun isOnline(ctx: Context): Boolean {
    val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

/**
 * Mikrofon tugmasi: bosib turib gapiriladi, qo'yib yuborilganda ovoz saqlanadi
 * va navbatga qo'yiladi (internet bo'lganda vazifa / kirim-chiqimga aylanadi).
 */
@Composable
fun VoiceHoldButton(mode: String, hint: String, onQueued: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val rec = remember { HoldRecorder(app) }
    var active by remember { mutableStateOf(false) }
    var sec by remember { mutableLongStateOf(0L) }
    val queued by rememberUpdatedState(onQueued)

    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Toast.makeText(
            ctx,
            if (granted) "Endi tugmani bosib turib gapiring" else "Ovozli kiritish uchun mikrofonga ruxsat kerak",
            Toast.LENGTH_SHORT,
        ).show()
    }

    fun finish() {
        if (!active) return
        active = false
        val r = rec.stop()
        if (r == null || r.second < 700) {
            r?.first?.delete()
            Toast.makeText(ctx, "Tugmani bosib turib gapiring, keyin qo'yib yuboring", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            VoiceInbox.add(app, r.first, mode)
            val msg = when {
                Prefs(app).geminiKey.isBlank() -> "🎙 Saqlandi. Ovozni tushunishi uchun Sozlamalarda Gemini kalitini kiriting"
                isOnline(app) -> "🎙 Saqlandi — tushunib, o'zim qo'shaman"
                else -> "🎙 Saqlandi — internet bo'lishi bilan qo'shaman"
            }
            Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
            queued()
        }
    }

    LaunchedEffect(active) {
        while (active) {
            sec = (System.currentTimeMillis() - rec.startedAt) / 1000
            if (sec >= 60) finish() // 1 daqiqadan uzun bo'lmasin
            delay(200)
        }
    }
    DisposableEffect(Unit) {
        onDispose { if (active) rec.cancel() }
    }

    val pulse = rememberInfiniteTransition(label = "mic")
    val k by pulse.animateFloat(1f, 1.12f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "k")

    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (active) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .scale(if (active) k else 1f)
                .clip(CircleShape)
                .background(if (active) Color(0xFFD92D20) else MaterialTheme.colorScheme.primary)
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                            perm.launch(Manifest.permission.RECORD_AUDIO)
                            return@detectTapGestures
                        }
                        if (!rec.start()) {
                            Toast.makeText(ctx, "Mikrofon band yoki ishlamadi", Toast.LENGTH_SHORT).show()
                            return@detectTapGestures
                        }
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        sec = 0
                        active = true
                        tryAwaitRelease()
                        finish()
                    })
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("🎙", fontSize = 26.sp)
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            if (active) {
                Text("Gapiring…  ${TaskFiles.mmss(sec)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
                Text("Qo'yib yuborsangiz saqlanadi", fontSize = 12.sp, color = MaterialTheme.colorScheme.onErrorContainer)
            } else {
                Text("Bosib turib ayting", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(hint, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f))
            }
        }
    }
}

/** Bosh sahifada: kutayotgan / tushunilmagan ovozli buyruqlar */
@Composable
fun VoiceInboxLine(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val since = remember { System.currentTimeMillis() - 3L * 86_400_000 }
    val list by remember { dao.voicesFlow(since) }.collectAsState(initial = emptyList())
    var open by remember { mutableStateOf(false) }
    val pending = list.count { it.status == VoiceNote.PENDING }
    val failed = list.count { it.status == VoiceNote.FAILED }
    if (pending + failed > 0) {
        val noKey = remember(list) { Prefs(ctx).geminiKey.isBlank() }
        Text(
            listOfNotNull(
                if (pending > 0) "🎙 $pending ta ovozli buyruq " + if (noKey) "Gemini kalitini kutmoqda" else "navbatda" else null,
                if (failed > 0) "⚠ $failed ta tushunilmadi" else null,
            ).joinToString(" · ") + " — ko'rish",
            fontSize = 13.sp,
            color = if (failed > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = modifier.clickable { open = true },
        )
    }
    if (open) VoiceInboxDialog(list) { open = false }
}

/** Ovozli buyruqlar ro'yxati: tinglash, qayta urinish, qo'lda qo'shish, o'chirish */
@Composable
fun VoiceInboxDialog(list: List<VoiceNote>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf<Long?>(null) }
    val player = remember { arrayOfNulls<MediaPlayer>(1) }
    var manual by remember { mutableStateOf<Pair<VoiceNote, Task>?>(null) }

    fun stopPlay() {
        player[0]?.let {
            try {
                it.stop()
            } catch (_: Exception) {
            }
            it.release()
        }
        player[0] = null
        playing = null
    }

    fun play(v: VoiceNote) {
        if (playing == v.id) {
            stopPlay()
            return
        }
        stopPlay()
        try {
            val mp = MediaPlayer()
            mp.setDataSource(v.path)
            mp.setOnCompletionListener { stopPlay() }
            mp.prepare()
            mp.start()
            player[0] = mp
            playing = v.id
        } catch (_: Exception) {
            Toast.makeText(ctx, "Yozuv topilmadi", Toast.LENGTH_SHORT).show()
        }
    }
    DisposableEffect(Unit) { onDispose { stopPlay() } }

    manual?.let { (v, t) ->
        TaskEditDialog(
            initial = t,
            onDismiss = { manual = null },
            onSave = { nt ->
                manual = null
                scope.launch {
                    withContext(Dispatchers.IO) {
                        TaskOps.save(app, nt)
                        VoiceInbox.delete(app, v)
                    }
                }
            },
            onDelete = { manual = null },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ovozli buyruqlar") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                if (list.isEmpty()) Text("Hozircha yo'q", color = MaterialTheme.colorScheme.onSurfaceVariant)
                list.forEachIndexed { i, v ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    val whenTxt = T.dayTitle(T.toDate(v.createdAt)) + ", " + T.time(v.createdAt)
                    val (icon, color) = when (v.status) {
                        VoiceNote.DONE -> "✅" to MaterialTheme.colorScheme.onSurface
                        VoiceNote.FAILED -> "⚠" to MaterialTheme.colorScheme.error
                        else -> "⏳" to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text("$icon  $whenTxt", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    when (v.status) {
                        VoiceNote.DONE -> Text(v.result, fontWeight = FontWeight.SemiBold)
                        VoiceNote.FAILED -> Text(if (v.transcript.isNotBlank()) "«${v.transcript}»" else "Tushunilmadi", color = color)
                        else -> Text(
                            when {
                                Prefs(ctx).geminiKey.isBlank() -> "Gemini kaliti kiritilmagan (Sozlamalar)"
                                v.error.isNotBlank() -> "Kutmoqda: ${v.error}"
                                else -> "Internet bo'lganda qo'shiladi"
                            },
                            color = color,
                        )
                    }
                    if (v.status == VoiceNote.DONE && v.transcript.isNotBlank()) {
                        Text("«${v.transcript}»", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (File(v.path).exists()) {
                            TextButton(onClick = { play(v) }) { Text(if (playing == v.id) "⏸ To'xtatish" else "▶ Eshitish") }
                        }
                        if (v.status != VoiceNote.DONE) {
                            TextButton(onClick = { scope.launch(Dispatchers.IO) { VoiceInbox.retry(app, v) } }) { Text("Qayta") }
                        }
                        if (v.status == VoiceNote.FAILED) {
                            TextButton(onClick = {
                                manual = v to Task(
                                    title = v.transcript,
                                    date = LocalDate.now().toString(),
                                    files = if (File(v.path).exists()) v.path else "",
                                )
                            }) { Text("Vazifa qilish") }
                        }
                        TextButton(onClick = {
                            if (playing == v.id) stopPlay()
                            scope.launch(Dispatchers.IO) { VoiceInbox.delete(app, v) }
                        }) { Text("O'chirish", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Yopish") } },
    )
}
