package uz.pat.kotib.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import uz.pat.kotib.R
import uz.pat.kotib.data.Alarm
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.util.Notifier
import uz.pat.kotib.util.T
import uz.pat.kotib.widget.KotibWidget
import uz.pat.kotib.util.WorkCal
import java.time.LocalDate
import java.time.ZonedDateTime

object AlarmScheduler {
    const val EXTRA_ID = "alarm_id"
    const val EXTRA_LABEL = "alarm_label"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    const val EXTRA_SNOOZE = "alarm_snooze"

    /** Keyingi chalinish vaqti. skipOffDays bo'lsa, dam olish va bayram kunlari o'tkazib yuboriladi. */
    fun nextTime(a: Alarm, cal: WorkCal?, from: ZonedDateTime = ZonedDateTime.now()): Long {
        var d = from.withHour(a.hour).withMinute(a.minute).withSecond(0).withNano(0)
        if (!d.isAfter(from)) d = d.plusDays(1)
        repeat(400) {
            val dayOk = a.days == 0 || (a.days and (1 shl (d.dayOfWeek.value - 1)) != 0)
            val offOk = !a.skipOffDays || cal == null || !cal.isOff(d.toLocalDate())
            if (dayOk && offOk) return d.toInstant().toEpochMilli()
            d = d.plusDays(1)
        }
        return d.toInstant().toEpochMilli()
    }

    private fun firePi(ctx: Context, id: Long, label: String, req: Int, snooze: Boolean = false): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java)
            .putExtra(EXTRA_ID, id)
            .putExtra(EXTRA_LABEL, label)
            .putExtra(EXTRA_SNOOZE, snooze)
        return PendingIntent.getBroadcast(ctx, req, i, FLAGS)
    }

    private fun showPi(ctx: Context): PendingIntent =
        Notifier.openApp(ctx, uz.pat.kotib.MainActivity.SCREEN_ALARMS, 21)

    private fun setAt(ctx: Context, time: Long, pi: PendingIntent) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(time, showPi(ctx)), pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
        }
    }

    suspend fun schedule(ctx: Context, a: Alarm, cal: WorkCal? = null) {
        val pi = firePi(ctx, a.id, a.label, a.id.toInt())
        if (!a.enabled) {
            ctx.getSystemService(AlarmManager::class.java).cancel(pi)
            return
        }
        setAt(ctx, nextTime(a, cal ?: WorkCal.load(ctx)), pi)
    }

    fun cancel(ctx: Context, a: Alarm) {
        ctx.getSystemService(AlarmManager::class.java).cancel(firePi(ctx, a.id, a.label, a.id.toInt()))
    }

    fun snooze(ctx: Context, id: Long, label: String, minutes: Int = 5) {
        setAt(ctx, System.currentTimeMillis() + minutes * 60_000L, firePi(ctx, id, label, 50_000 + id.toInt(), snooze = true))
    }

    suspend fun scheduleAll(ctx: Context) {
        val cal = WorkCal.load(ctx)
        AppDb.get(ctx).dao().alarmsNow().forEach { schedule(ctx, it, cal) }
        KotibWidget.refresh(ctx)
    }

    /** Widget va bosh sahifa uchun: keyingi budilnik vaqti */
    fun nextAlarmText(ctx: Context): String? {
        val info = ctx.getSystemService(AlarmManager::class.java).nextAlarmClock ?: return null
        val d = T.toDate(info.triggerTime)
        val prefix = if (d == java.time.LocalDate.now()) "" else if (d == java.time.LocalDate.now().plusDays(1)) "ertaga " else "${T.dayTitle(d)} "
        return prefix + T.time(info.triggerTime)
    }
}

/** Budilnik vaqti keldi */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(AlarmScheduler.EXTRA_ID, -1L)
        val label = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL) ?: ""
        val snooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_SNOOZE, false)
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDb.get(app).dao()
                val a = dao.alarm(id)
                val cal = WorkCal.load(app)
                // Bugun dam olish yoki bayram kuni bo'lsa — jim (kechiktirilgan "5 daqiqa"dan tashqari)
                val silent = !snooze && a != null && a.skipOffDays && cal.isOff(LocalDate.now())
                if (!silent && (a == null || a.enabled || snooze)) {
                    val si = Intent(app, AlarmService::class.java)
                        .setAction(AlarmService.ACTION_RING)
                        .putExtra(AlarmScheduler.EXTRA_ID, id)
                        .putExtra(AlarmScheduler.EXTRA_LABEL, label)
                    ContextCompat.startForegroundService(app, si)
                }
                // Takrorlanadigan budilnikni keyingi kunga qo'yamiz, bir martalikni o'chiramiz
                if (a != null && !snooze) {
                    if (a.days == 0 && !silent) dao.upsertAlarm(a.copy(enabled = false))
                    else AlarmScheduler.schedule(app, a, cal)
                }
                KotibWidget.refresh(app)
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }
    }
}

/** Ovoz va tebranish shu xizmatda ishlaydi */
class AlarmService : Service() {
    companion object {
        const val ACTION_RING = "uz.pat.kotib.RING"
        const val ACTION_STOP = "uz.pat.kotib.STOP"
        const val ACTION_SNOOZE = "uz.pat.kotib.SNOOZE"

        /** Hozir chalinyaptimi — ekran oynasi eskirib qolsa o'zini yopishi uchun */
        @Volatile
        var isRinging = false
            private set
    }

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    private var currentId = -1L
    private var currentLabel = ""
    private var currentCycle = 0
    private var ringing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RING -> {
                currentId = intent.getLongExtra(AlarmScheduler.EXTRA_ID, -1L)
                currentLabel = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL) ?: ""
                currentCycle = intent.getIntExtra(WakeCheckService.EXTRA_CYCLE, 0)
                ringing = true
                isRinging = true
                startForegroundNow()
                startSound()
                showRingScreen()
                handler.removeCallbacksAndMessages(null)
                // 10 daqiqadan keyin o'zi to'xtaydi — va uyg'onish nazorati boshlanadi
                handler.postDelayed({ stopAndCheck() }, 10 * 60_000L)
            }
            ACTION_SNOOZE -> {
                ringing = false
                isRinging = false
                AlarmScheduler.snooze(this, currentId, currentLabel)
                stopAll()
            }
            ACTION_STOP -> stopAndCheck()
            else -> stopAll()
        }
        return START_NOT_STICKY
    }

    /**
     * Katta "To'xtatish" oynasini har doim ochamiz. Telefon ishlatilayotgan paytda Android
     * to'liq ekranli oynani faqat kichik bildirishnoma qilib ko'rsatadi — to'xtatish tugmasini
     * topish qiyin bo'ladi. "Boshqa ilovalar ustida" ruxsati bilan oynani o'zimiz ochamiz.
     */
    private fun showRingScreen() {
        try {
            startActivity(
                Intent(this, AlarmRingActivity::class.java)
                    .putExtra(AlarmScheduler.EXTRA_LABEL, currentLabel)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            )
        } catch (_: Exception) {
            // Ruxsat bo'lmasa — bildirishnomadagi to'liq ekran oynasi ishlaydi
        }
    }

    private fun servicePi(action: String, req: Int): PendingIntent =
        PendingIntent.getService(
            this, req, Intent(this, AlarmService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun startForegroundNow() {
        val ring = PendingIntent.getActivity(
            this, 31,
            Intent(this, AlarmRingActivity::class.java)
                .putExtra(AlarmScheduler.EXTRA_LABEL, currentLabel)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(this, Notifier.CH_ALARM)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("⏰ " + T.time(System.currentTimeMillis()))
            .setContentText(currentLabel.ifBlank { "Budilnik" })
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(ring, true)
            .setContentIntent(ring)
            .addAction(0, "To'xtatish", servicePi(ACTION_STOP, 32))
            .addAction(0, "5 daqiqa keyin", servicePi(ACTION_SNOOZE, 33))
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, Notifier.ID_ALARM, n, type)
    }

    private fun startSound() {
        stopSound()
        try {
            val uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(this@AlarmService, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            player = null
        }
        vibrator = getSystemService(Vibrator::class.java)
        vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0))
    }

    private fun stopSound() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        player?.release()
        player = null
        vibrator?.cancel()
    }

    /** To'xtatildi: endi haqiqatan uyg'onganingizni tekshiramiz */
    private fun stopAndCheck() {
        val wasRinging = ringing
        ringing = false
        isRinging = false
        stopAll()
        if (wasRinging) WakeCheckService.start(this, currentCycle, currentLabel)
    }

    private fun stopAll() {
        isRinging = false
        handler.removeCallbacksAndMessages(null)
        stopSound()
        sendBroadcast(Intent(AlarmRingActivity.ACTION_CLOSE).setPackage(packageName))
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isRinging = false
        stopSound()
        super.onDestroy()
    }
}
