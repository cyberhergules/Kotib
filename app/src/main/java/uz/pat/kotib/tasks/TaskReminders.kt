package uz.pat.kotib.tasks

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import uz.pat.kotib.MainActivity
import uz.pat.kotib.R
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Task
import uz.pat.kotib.util.Notifier
import uz.pat.kotib.util.T
import java.time.LocalDate
import java.time.LocalTime

/** Vaqti belgilangan vazifalar uchun eslatma */
object TaskReminders {
    const val EXTRA_ID = "task_id"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun pi(ctx: Context, id: Long): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 200_000 + (id % 100_000).toInt(),
            Intent(ctx, TaskReminderReceiver::class.java).putExtra(EXTRA_ID, id), FLAGS,
        )

    fun timeOf(t: Task): Long? {
        val d = t.date ?: return null
        val tm = t.remind ?: t.time ?: return null
        return try {
            LocalDate.parse(d).atTime(LocalTime.parse(tm)).atZone(T.zone).toInstant().toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }

    fun schedule(ctx: Context, t: Task) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val p = pi(ctx, t.id)
        val at = timeOf(t)
        if (t.done || at == null || at <= System.currentTimeMillis()) {
            am.cancel(p)
            return
        }
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
        }
    }

    fun cancel(ctx: Context, id: Long) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pi(ctx, id))
        Notifier.cancel(ctx, notifId(id))
    }

    suspend fun scheduleAll(ctx: Context) {
        AppDb.get(ctx).dao().upcomingTimedTasks(LocalDate.now().toString()).forEach { schedule(ctx, it) }
    }

    fun notifId(id: Long): Int = 500_000 + (id % 100_000).toInt()
}

class TaskReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(TaskReminders.EXTRA_ID, -1L)
        if (id <= 0) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val t = AppDb.get(app).dao().task(id)
                if (t != null && !t.done) {
                    val done = PendingIntent.getBroadcast(
                        app, 300_000 + (id % 100_000).toInt(),
                        Intent(app, TaskDoneReceiver::class.java).putExtra(TaskReminders.EXTRA_ID, id),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    val n = NotificationCompat.Builder(app, Notifier.CH_PLACE)
                        .setSmallIcon(R.drawable.ic_stat)
                        .setContentTitle("📝 ${t.title}")
                        .setContentText(
                            t.note.ifBlank {
                                if (t.remind != null && t.remind != t.time) "Bugun soat ${t.time} da" else "Vazifa vaqti keldi (${t.time})"
                            },
                        )
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setContentIntent(Notifier.openApp(app, MainActivity.SCREEN_CAL, 17))
                        .addAction(0, "✓ Bajarildi", done)
                        .setAutoCancel(true)
                        .build()
                    Notifier.post(app, TaskReminders.notifId(id), n)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class TaskDoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(TaskReminders.EXTRA_ID, -1L)
        if (id <= 0) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val t = AppDb.get(app).dao().task(id)
                if (t != null && !t.done) TaskOps.toggle(app, t)
                Notifier.cancel(app, TaskReminders.notifId(id))
            } finally {
                pending.finish()
            }
        }
    }
}
