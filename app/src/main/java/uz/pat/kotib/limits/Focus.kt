package uz.pat.kotib.limits

import android.app.AlarmManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import uz.pat.kotib.ui.KotibTheme
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import java.time.LocalDate
import java.time.LocalTime

/**
 * Ijtimoiy tarmoqlardan uzoqlashish:
 *  - ochishdan oldin pauza (bir necha soniya nafas) va sessiya chegarasi (15 daqiqadan keyin yana so'raydi);
 *  - uyqu vaqtida (masalan 23:30–06:30) chalg'ituvchi ilovalar yopiladi, kechasiga 2 marta 5 daqiqa ruxsat.
 */
object Focus {
    /** Odatda chalg'itadigan ilovalar (o'rnatilganlari taklif qilinadi) */
    val SUGGESTED = listOf(
        "com.instagram.android", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.google.android.youtube",
        "com.facebook.katana", "com.facebook.lite", "com.twitter.android", "com.snapchat.android", "com.vkontakte.android",
        "video.like", "com.pinterest", "com.reddit.frontpage", "com.instagram.barcelona", "com.likee.video",
    )

    fun active(p: Prefs) = p.focusApps.isNotEmpty() && (p.bedOn || p.pauseOn || p.breakOn)

    /** Tungi tanaffus oralig'i (masalan 00:00–06:00) */
    fun inBreakWindow(p: Prefs, now: LocalTime = LocalTime.now()): Boolean {
        if (!p.breakOn) return false
        val s = t(p.breakStart)
        val e = t(p.breakEnd)
        return if (s <= e) now >= s && now < e else now >= s || now < e
    }

    private fun t(s: String): LocalTime = try { LocalTime.parse(s) } catch (_: Exception) { LocalTime.MIDNIGHT }

    fun inBedtime(p: Prefs, now: LocalTime = LocalTime.now()): Boolean {
        if (!p.bedOn) return false
        val s = t(p.bedStart)
        val e = t(p.bedEnd)
        return if (s <= e) now >= s && now < e else now >= s || now < e
    }

    /** Kecha kaliti: 01:00 dagi kecha — kechagi sana */
    fun nightKey(p: Prefs): String {
        val now = LocalTime.now()
        val d = if (now < t(p.bedEnd)) LocalDate.now().minusDays(1) else LocalDate.now()
        return "night_$d"
    }

    /** "Budilnik 07:00 da — hozir yotsangiz 6 soat 40 daqiqa uxlaysiz" */
    fun sleepText(ctx: Context): String? {
        val next = ctx.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime ?: return null
        val mins = (next - System.currentTimeMillis()) / 60_000L
        if (mins <= 0 || mins > 16 * 60) return null
        return "Budilnik ${T.time(next)} da — hozir yotsangiz ${mins / 60} soat ${mins % 60} daqiqa uxlaysiz."
    }

    fun label(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        pkg
    }

    /** Oraliqdagi foydalanish (ms) */
    fun usageBetween(ctx: Context, start: Long, end: Long): Map<String, Long> {
        val usm = ctx.getSystemService(UsageStatsManager::class.java)
        val events = usm.queryEvents(start, end)
        val e = UsageEvents.Event()
        val open = HashMap<String, Long>()
        val total = HashMap<String, Long>()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val p = e.packageName ?: continue
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> if (!open.containsKey(p)) open[p] = e.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val s = open.remove(p)
                    if (s != null) total[p] = (total[p] ?: 0L) + (e.timeStamp - s)
                }
            }
        }
        for ((p, s) in open) total[p] = (total[p] ?: 0L) + (end - s)
        return total
    }

    /** Kecha tunda (uyqu vaqti boshlanganidan ertalabgacha) chalg'ituvchi ilovalarda o'tgan vaqt (daqiqa) */
    fun lastNightMinutes(ctx: Context, p: Prefs): Long {
        val today = LocalDate.now()
        val s = t(p.bedStart)
        val e = t(p.bedEnd)
        val startDay = if (s > e) today.minusDays(1) else today
        val start = startDay.atTime(s).atZone(T.zone).toInstant().toEpochMilli()
        val end = minOf(today.atTime(e).atZone(T.zone).toInstant().toEpochMilli(), System.currentTimeMillis())
        if (end <= start) return 0
        val u = usageBetween(ctx, start, end)
        return p.focusApps.sumOf { u[it] ?: 0L } / 60_000L
    }

    fun format(min: Long): String = if (min >= 60) "${min / 60} soat ${min % 60} daq" else "$min daq"
}

/** Pauza / sessiya tugadi / uyqu vaqti oynasi */
class FocusActivity : ComponentActivity() {
    companion object {
        const val MODE_PAUSE = "pause"
        const val MODE_SESSION = "session"
        const val MODE_BED = "bed"
        const val MODE_BREAK = "break"

        fun intent(ctx: Context, pkg: String, mode: String): Intent =
            Intent(ctx, FocusActivity::class.java)
                .putExtra("pkg", pkg)
                .putExtra("mode", mode)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    private fun openApp(pkg: String) {
        packageManager.getLaunchIntentForPackage(pkg)?.let {
            startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra("pkg").orEmpty()
        val mode = intent.getStringExtra("mode") ?: MODE_PAUSE
        val prefs = Prefs(this)
        val label = Focus.label(this, pkg)
        val day = LocalDate.now().toString()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        val wait = when (mode) {
            MODE_BREAK -> ((prefs.breakUntil - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(1)
            MODE_BED -> 30
            MODE_SESSION -> 5
            else -> prefs.pauseSeconds
        }
        setContent {
            KotibTheme {
                var left by remember { mutableIntStateOf(wait) }
                var todayMin by remember { mutableStateOf<Long?>(null) }
                val opens = remember { prefs.counter("opens_${pkg}_$day") }
                val nightKey = remember { Focus.nightKey(prefs) }
                val ext = remember { prefs.counter(nightKey) }
                LaunchedEffect(Unit) {
                    todayMin = withContext(Dispatchers.Default) {
                        try { (UsageCalc.today(this@FocusActivity).first[pkg] ?: 0L) / 60_000L } catch (_: Exception) { null }
                    }
                    while (left > 0) {
                        delay(1000)
                        left--
                    }
                }
                if (mode == MODE_BREAK) {
                    // Tanaffus: faqat taymer, o'tkazib yuborib bo'lmaydi
                    Surface(Modifier.fillMaxSize(), color = Color(0xFF101626)) {
                        Column(
                            Modifier.fillMaxSize().padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(label, fontSize = 16.sp, color = Color(0xFF8C96AA))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "${left / 60}:${(left % 60).toString().padStart(2, '0')}",
                                fontSize = 72.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            Spacer(Modifier.height(40.dp))
                            if (left > 0) {
                                Button(onClick = { goHome() }, modifier = Modifier.fillMaxWidth().height(58.dp)) {
                                    Text("Chiqish", fontSize = 18.sp)
                                }
                            } else {
                                Button(onClick = { openApp(pkg) }, modifier = Modifier.fillMaxWidth().height(58.dp)) {
                                    Text("Davom etish", fontSize = 18.sp)
                                }
                                Spacer(Modifier.height(12.dp))
                                OutlinedButton(onClick = { goHome() }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                                    Text("Yotaman")
                                }
                            }
                        }
                    }
                    return@KotibTheme
                }
                val bg = if (mode == MODE_BED) Color(0xFF101626) else MaterialTheme.colorScheme.surface
                Surface(Modifier.fillMaxSize(), color = bg) {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        when (mode) {
                            MODE_BED -> {
                                Text("🌙", fontSize = 64.sp)
                                Text("Uyqu vaqti", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    (Focus.sleepText(this@FocusActivity) ?: "Ertangi kun uchun kuch yig'ing.") +
                                        "\n$label ertalab ${prefs.bedEnd} dan keyin ochiladi.",
                                    textAlign = TextAlign.Center,
                                    fontSize = 17.sp,
                                    color = Color(0xFFC8D0E0),
                                )
                            }
                            MODE_SESSION -> {
                                Text("⏱", fontSize = 60.sp)
                                Text("${prefs.sessionMinutes} daqiqa bo'ldi", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(10.dp))
                                Text("$label'dan chiqish vaqti emasmi?", textAlign = TextAlign.Center, fontSize = 17.sp)
                            }
                            else -> {
                                Text(if (left % 8 >= 4) "😮‍💨" else "🫁", fontSize = 64.sp)
                                Text(
                                    if (left > 0) (if (left % 8 >= 4) "Nafas oling…" else "Chiqaring…") else "Rostdan ham kerakmi?",
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.height(10.dp))
                                Text("$label'ni ochmoqchisiz.", textAlign = TextAlign.Center, fontSize = 17.sp)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        val stats = listOfNotNull(
                            todayMin?.let { "Bugun: ${Focus.format(it)}" },
                            if (opens > 0) "${opens} marta ochildi" else null,
                        ).joinToString(" · ")
                        if (stats.isNotEmpty()) {
                            Text(stats, fontSize = 14.sp, color = if (mode == MODE_BED) Color(0xFF8C96AA) else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(40.dp))
                        Button(onClick = { goHome() }, modifier = Modifier.fillMaxWidth().height(58.dp)) {
                            Text(if (mode == MODE_BED) "Yotaman 😴" else "Kerak emas", fontSize = 18.sp)
                        }
                        Spacer(Modifier.height(12.dp))
                        val canExtend = mode != MODE_BED || ext < 2
                        if (canExtend) {
                            OutlinedButton(
                                enabled = left <= 0,
                                onClick = {
                                    when (mode) {
                                        MODE_BED -> {
                                            prefs.inc(nightKey)
                                            prefs.grant(pkg, 5)
                                        }
                                        MODE_SESSION -> prefs.grant(pkg, 5)
                                        else -> {
                                            prefs.inc("opens_${pkg}_$day")
                                            prefs.grant(pkg, prefs.sessionMinutes)
                                        }
                                    }
                                    openApp(pkg)
                                },
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                            ) {
                                Text(
                                    when {
                                        left > 0 -> "Kuting… $left"
                                        mode == MODE_BED -> "5 daqiqa ruxsat (bu kecha ${ext + 1}/2)"
                                        mode == MODE_SESSION -> "Yana 5 daqiqa"
                                        else -> "$label'ga o'tish · ${prefs.sessionMinutes} daq"
                                    },
                                )
                            }
                        } else {
                            Text(
                                "Bu kecha ruxsatlar tugadi. Yaxshi dam oling!",
                                color = Color(0xFF8C96AA),
                                fontSize = 14.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
