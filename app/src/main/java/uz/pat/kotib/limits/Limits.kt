package uz.pat.kotib.limits

import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.AppLimit
import uz.pat.kotib.ui.KotibTheme
import uz.pat.kotib.util.Notifier
import uz.pat.kotib.util.Perms
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import java.time.LocalDate

object UsageCalc {
    /** Bugungi foydalanish (ms) har bir ilova bo'yicha va hozir ochiq turgan ilova */
    fun today(ctx: Context): Pair<Map<String, Long>, String?> {
        val usm = ctx.getSystemService(UsageStatsManager::class.java)
        val start = T.dayStart()
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(start, now)
        val e = UsageEvents.Event()
        val open = HashMap<String, Long>()
        val total = HashMap<String, Long>()
        var lastPkg: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val p = e.packageName ?: continue
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (!open.containsKey(p)) open[p] = e.timeStamp
                    lastPkg = p
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val s = open.remove(p)
                    if (s != null) total[p] = (total[p] ?: 0L) + (e.timeStamp - s)
                }
            }
        }
        for ((p, s) in open) total[p] = (total[p] ?: 0L) + (now - s)
        val fg = lastPkg?.takeIf { open.containsKey(it) }
        return total to fg
    }

    fun start(ctx: Context) {
        try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, UsageGuardService::class.java))
        } catch (_: Exception) {
        }
    }
}

/**
 * Fonda ishlaydi: kunlik limitlar (har 10 soniyada) va "Diqqat" — chalg'ituvchi ilova ochilganini
 * har 2 soniyada sezib, pauza yoki uyqu vaqti oynasini chiqaradi.
 */
class UsageGuardService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var fg: String? = null
    private var lastQuery = 0L
    private var lastLaunch = 0L
    /** Tungi tanaffus: chalg'ituvchi ilovalarda ketma-ket o'tgan vaqt (ms) */
    private var breakUsed = 0L
    private var prevFocus = false
    private var lastFocusTick = 0L
    private var lastLimits = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, Notifier.ID_GUARD, Notifier.guard(this), type)
        if (job == null) {
            job = scope.launch {
                while (isActive) {
                    val prefs = Prefs(this@UsageGuardService)
                    val focus = Focus.active(prefs)
                    val keepRunning = try {
                        if (focus && Perms.usage(this@UsageGuardService)) focusTick(prefs)
                        if (System.currentTimeMillis() - lastLimits >= 10_000L) {
                            lastLimits = System.currentTimeMillis()
                            tick() || focus
                        } else {
                            true
                        }
                    } catch (_: Exception) {
                        true
                    }
                    if (!keepRunning) {
                        stopSelf()
                        break
                    }
                    delay(if (focus) 2_000 else 10_000)
                }
            }
        }
        return START_STICKY
    }

    /** Hozir oldinda turgan ilovani kuzatadi; chalg'ituvchi bo'lsa — pauza / sessiya / uyqu oynasi */
    private fun focusTick(prefs: Prefs) {
        val now = System.currentTimeMillis()
        val usm = getSystemService(UsageStatsManager::class.java)
        val from = if (lastQuery == 0L) now - 60 * 60_000L else lastQuery - 1_000L
        val events = usm.queryEvents(from, now)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val p = e.packageName ?: continue
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> fg = p
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> if (p == fg) fg = null
            }
        }
        lastQuery = now

        // Uyqu vaqtiga 30 daqiqa qolganda — eslatma
        if (prefs.bedOn) {
            val start = try { java.time.LocalTime.parse(prefs.bedStart) } catch (_: Exception) { null }
            val nowT = java.time.LocalTime.now()
            if (start != null && nowT >= start.minusMinutes(30) && nowT < start.minusMinutes(28) &&
                prefs.once("bed_soon_${LocalDate.now()}")
            ) {
                Notifier.simple(
                    this, 7101, "🌙 30 daqiqadan keyin uyqu vaqti",
                    "Telefonni zaryadga qo'yib, karavotdan uzoqroqqa qo'ying. ${prefs.bedStart} dan keyin chalg'ituvchi ilovalar yopiladi.",
                )
            }
        }

        val p = fg
        val wasFocus = prevFocus
        val dt = if (wasFocus) (now - lastFocusTick).coerceIn(0L, 5_000L) else 0L
        prevFocus = p != null && p != packageName && p in prefs.focusApps
        lastFocusTick = now
        if (p == null || !prevFocus) return
        val bed = Focus.inBedtime(prefs)
        val grant = prefs.grantUntil(p)

        // ---- Tungi tanaffus: har N daqiqa ishlatgandan keyin M daqiqa yopiq ----
        if (Focus.inBreakWindow(prefs) && !(bed && now >= grant)) {
            if (now < prefs.breakUntil) {
                if (now - lastLaunch >= 4_000L) {
                    lastLaunch = now
                    startActivity(FocusActivity.intent(this, p, FocusActivity.MODE_BREAK))
                }
                return
            }
            breakUsed += dt
            if (breakUsed >= prefs.breakEvery * 60_000L) {
                breakUsed = 0L
                prefs.breakUntil = now + prefs.breakLen * 60_000L
                lastLaunch = now
                startActivity(FocusActivity.intent(this, p, FocusActivity.MODE_BREAK))
                return
            }
        } else if (!Focus.inBreakWindow(prefs)) {
            breakUsed = 0L
        }

        if (!bed && !prefs.pauseOn) return
        if (now < grant) return
        if (now - lastLaunch < 4_000L) return
        val mode = when {
            bed -> FocusActivity.MODE_BED
            grant > 0 && now - grant < 3 * 60_000L -> FocusActivity.MODE_SESSION
            else -> FocusActivity.MODE_PAUSE
        }
        lastLaunch = now
        startActivity(FocusActivity.intent(this, p, mode))
    }

    /** false qaytarsa — limitlar yo'q */
    private suspend fun tick(): Boolean {
        val limits = AppDb.get(this).dao().limitsNow()
        if (limits.isEmpty()) return false
        if (!Perms.usage(this)) return true
        val (usage, fg) = UsageCalc.today(this)
        val prefs = Prefs(this)
        val day = LocalDate.now().toString()
        for (l in limits) {
            val used = usage[l.packageName] ?: 0L
            val limitMs = l.minutesPerDay * 60_000L
            val usedMin = used / 60_000L
            if (l.minutesPerDay > 10 && used >= limitMs - 5 * 60_000L && used < limitMs &&
                prefs.once("soon_${l.packageName}_$day")
            ) {
                Notifier.limitSoon(this, l, usedMin)
            }
            if (used >= limitMs) {
                if (prefs.once("hit_${l.packageName}_$day")) Notifier.limitHit(this, l, usedMin)
                if (l.block && fg == l.packageName) {
                    startActivity(BlockActivity.intent(this, l, usedMin))
                }
            }
        }
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/** Limit tugagan ilova ustidan chiqadigan to'siq */
class BlockActivity : ComponentActivity() {
    companion object {
        fun intent(ctx: Context, l: AppLimit, usedMin: Long): Intent =
            Intent(ctx, BlockActivity::class.java)
                .putExtra("label", l.label)
                .putExtra("limit", l.minutesPerDay)
                .putExtra("used", usedMin)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    private fun goHome() {
        startActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val label = intent.getStringExtra("label").orEmpty()
        val limit = intent.getIntExtra("limit", 0)
        val used = intent.getLongExtra("used", 0L)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        setContent {
            KotibTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.errorContainer) {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("⛔", fontSize = 64.sp)
                        Text(label, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Bugungi limit tugadi: $used / $limit daqiqa.\nErtaga yana ochiladi.",
                            textAlign = TextAlign.Center,
                            fontSize = 17.sp,
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "💡 Shu vaqtni foydaliroq o'tkazing: 10 daqiqa yuring, kitob o'qing yoki rejangizdagi bitta ishni bajaring.",
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(Modifier.height(40.dp))
                        Button(onClick = { goHome() }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                            Text("Bosh ekranga qaytish", fontSize = 17.sp)
                        }
                    }
                }
            }
        }
    }
}
