package uz.pat.kotib.alarm

import android.Manifest
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.TrafficStats
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import uz.pat.kotib.R
import uz.pat.kotib.util.Notifier
import uz.pat.kotib.util.Perms
import uz.pat.kotib.util.Prefs
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Uyg'onish nazorati: budilnik o'chirilgach, bir necha daqiqa davomida haqiqatan turganingizni tekshiradi —
 * ekran yoqilishi va qulfdan ochilishi, ilovalarni ishlatish, internet trafigi, qadamlar va telefon qimirlashi.
 * Belgi bo'lmasa — budilnik yana chaladi (ko'pi bilan 3 marta). 1-bosqichdan o'tsa, 2-bosqich:
 * keyingi 10 daqiqada yana uxlab qolmaganingizni tekshiradi.
 */
class WakeCheckService : Service(), SensorEventListener {
    companion object {
        const val EXTRA_CYCLE = "wake_cycle"
        const val EXTRA_LABEL = "wake_label"
        private const val ACTION_CONFIRM = "uz.pat.kotib.WAKE_CONFIRM"
        private const val NOTIF_ID = 7201
        private const val MAX_RINGS = 3

        fun start(ctx: Context, cycle: Int, label: String) {
            val p = Prefs(ctx)
            // Jami ko'pi bilan MAX_RINGS marta: asl budilnik + (MAX_RINGS - 1) marta qayta
            if (!p.wakeCheck || cycle >= MAX_RINGS - 1) return
            try {
                ContextCompat.startForegroundService(
                    ctx,
                    Intent(ctx, WakeCheckService::class.java).putExtra(EXTRA_CYCLE, cycle).putExtra(EXTRA_LABEL, label),
                )
            } catch (_: Exception) {
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var cycle = 0
    private var label = ""
    private var stage = 1
    private var wake: PowerManager.WakeLock? = null

    // Kuzatuv ko'rsatkichlari (har bosqichda qayta boshlanadi)
    private var windowStart = 0L
    private var screenOnSince = 0L
    private var screenOnMs = 0L
    private var unlocks = 0
    private var stepsStart = -1f
    private var steps = 0f
    private val movingSeconds = HashSet<Long>()
    private var netStart = 0L

    private val screenRx = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val now = System.currentTimeMillis()
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> if (screenOnSince == 0L) screenOnSince = now
                Intent.ACTION_SCREEN_OFF -> {
                    if (screenOnSince > 0) screenOnMs += now - screenOnSince
                    screenOnSince = 0L
                }
                Intent.ACTION_USER_PRESENT -> unlocks++
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // "Turdim" tugmasi — tekshiruvni darhol tugatadi
        if (intent?.action == ACTION_CONFIRM) {
            finishCheck()
            return START_NOT_STICKY
        }
        cycle = intent?.getIntExtra(EXTRA_CYCLE, 0) ?: 0
        label = intent?.getStringExtra(EXTRA_LABEL).orEmpty()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        val p = Prefs(this)
        ServiceCompat.startForeground(this, NOTIF_ID, notification("${p.wakeMinutes} daqiqa ichida turing: telefonni ishlating yoki yuring."), type)
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kotib:wakecheck").apply { acquire(25 * 60_000L) }

        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screenRx, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        val sm = getSystemService(SensorManager::class.java)
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        if (Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED) {
            sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        }
        beginWindow()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ evaluate() }, p.wakeMinutes * 60_000L)
        return START_NOT_STICKY
    }

    private fun beginWindow() {
        val now = System.currentTimeMillis()
        windowStart = now
        screenOnMs = 0L
        screenOnSince = if (getSystemService(PowerManager::class.java).isInteractive) now else 0L
        unlocks = 0
        stepsStart = -1f
        steps = 0f
        movingSeconds.clear()
        netStart = traffic()
    }

    private fun traffic(): Long {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        return (if (rx > 0) rx else 0) + (if (tx > 0) tx else 0)
    }

    /** Oynada ochilgan turli ilovalar soni (Foydalanish ma'lumotlari ruxsati bo'lsa) */
    private fun appSwitches(): Int {
        if (!Perms.usage(this)) return 0
        return try {
            val ev = getSystemService(UsageStatsManager::class.java).queryEvents(windowStart, System.currentTimeMillis())
            val e = UsageEvents.Event()
            var n = 0
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED && e.packageName != packageName) n++
            }
            n
        } catch (_: Exception) {
            0
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                val v = event.values[0]
                if (stepsStart < 0) stepsStart = v
                steps = v - stepsStart
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val (x, y, z) = Triple(event.values[0], event.values[1], event.values[2])
                val g = sqrt(x * x + y * y + z * z)
                if (abs(g - SensorManager.GRAVITY_EARTH) > 1.3f) movingSeconds.add(System.currentTimeMillis() / 1000)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun evaluate() {
        val now = System.currentTimeMillis()
        if (screenOnSince > 0) {
            screenOnMs += now - screenOnSince
            screenOnSince = now
        }
        val screenSec = screenOnMs / 1000
        val net = traffic() - netStart
        val apps = appSwitches()
        val moving = movingSeconds.size
        // Hozir telefon qulfdan ochilgan va ishlatilyapti — demak uyg'oq (shu payt yana chalish noto'g'ri)
        val inUse = getSystemService(PowerManager::class.java).isInteractive &&
            getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false
        val awake = (inUse && (screenSec >= 15 || unlocks >= 1 || apps >= 1)) || if (stage == 1) {
            steps >= 20 || moving >= 30 || (screenSec >= 60 && (unlocks >= 1 || apps >= 2)) || (net >= 1_000_000 && screenSec >= 30) ||
                (unlocks >= 1 && apps >= 1)
        } else {
            steps >= 8 || moving >= 12 || screenSec >= 20 || apps >= 2
        }
        android.util.Log.i("Kotib", "Uyg'onish $stage-bosqich: ekran ${screenSec}s, ochildi $unlocks, ilova $apps, qadam ${steps.toInt()}, harakat ${moving}s, net ${net / 1024}KB → $awake")

        if (!awake) {
            reRing()
            return
        }
        val p = Prefs(this)
        if (stage == 1 && p.wakeSecondStage) {
            stage = 2
            beginWindow()
            Notifier.post(this, NOTIF_ID, notification("Yaxshi! Yana 10 daqiqa kuzataman — qayta uxlab qolmang 🙂"))
            handler.postDelayed({ evaluate() }, 10 * 60_000L)
            return
        }
        finishCheck()
        Notifier.simple(this, NOTIF_ID + 1, "☀️ Xayrli tong!", "Uyg'onganingiz qayd etildi. Bugungi vazifalarga bir nazar tashlang.", Notifier.CH_ALARM)
    }

    private fun reRing() {
        val next = cycle + 1
        finishCheck()
        val i = Intent(this, AlarmService::class.java)
            .setAction(AlarmService.ACTION_RING)
            .putExtra(AlarmScheduler.EXTRA_ID, -1L)
            .putExtra(AlarmScheduler.EXTRA_LABEL, "Uyg'onmadingiz shekilli — turing! ($next/${MAX_RINGS - 1})")
            .putExtra(EXTRA_CYCLE, next)
        ContextCompat.startForegroundService(this, i)
    }

    private fun finishCheck() {
        handler.removeCallbacksAndMessages(null)
        try {
            unregisterReceiver(screenRx)
        } catch (_: Exception) {
        }
        getSystemService(SensorManager::class.java).unregisterListener(this)
        try {
            if (wake?.isHeld == true) wake?.release()
        } catch (_: Exception) {
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(text: String) =
        NotificationCompat.Builder(this, Notifier.CH_ALARM)
            .addAction(
                0, "Turdim ✓",
                android.app.PendingIntent.getService(
                    this, 7202, Intent(this, WakeCheckService::class.java).setAction(ACTION_CONFIRM),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("☀️ Uyg'onish nazorati")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try {
            unregisterReceiver(screenRx)
        } catch (_: Exception) {
        }
        getSystemService(SensorManager::class.java).unregisterListener(this)
        try {
            if (wake?.isHeld == true) wake?.release()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
