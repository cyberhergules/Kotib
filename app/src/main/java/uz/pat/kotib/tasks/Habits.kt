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
import uz.pat.kotib.data.Habit
import uz.pat.kotib.data.HabitCheck
import uz.pat.kotib.data.Task
import uz.pat.kotib.util.Notifier
import uz.pat.kotib.util.T
import uz.pat.kotib.util.WorkCal
import uz.pat.kotib.widget.KotibWidget
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/**
 * Har kungi odatlar: har kuni ro'yxatda turadi, har bir kun uchun alohida
 * "qildim / qilmadim" belgilanadi. Tarix kalendarda ko'rinadi.
 */
object HabitOps {

    fun isRoutineRepeat(r: String): Boolean = r == "DAILY" || r == "WORKDAYS"

    /** Odat shu kuni bajarilishi kerakmi */
    fun isActive(h: Habit, date: LocalDate, cal: WorkCal?): Boolean {
        if (date.toString() < h.startDate) return false
        return h.repeat != "WORKDAYS" || cal == null || !cal.isOff(date)
    }

    fun repeatLabel(r: String): String = if (r == "WORKDAYS") "Ish kunlari" else "Har kuni"

    /** Ketma-ket bajarilgan kunlar (bugun hali qilinmagan bo'lsa — kechagacha) */
    fun streak(h: Habit, checked: Set<String>, cal: WorkCal?, today: LocalDate = LocalDate.now()): Int {
        var d = today
        if (d.toString() !in checked) d = d.minusDays(1)
        var n = 0
        var guard = 0
        while (guard < 400 && d.toString() >= h.startDate) {
            guard++
            if (!isActive(h, d, cal)) {
                d = d.minusDays(1)
                continue
            }
            if (d.toString() in checked) n++ else break
            d = d.minusDays(1)
        }
        return n
    }

    /** Oy bo'yicha: (bajarilgan, bajarilishi kerak bo'lgan) — bugungacha */
    fun monthStats(h: Habit, checked: Set<String>, cal: WorkCal?, month: YearMonth, today: LocalDate = LocalDate.now()): Pair<Int, Int> {
        var done = 0
        var due = 0
        var d = month.atDay(1)
        while (d.month == month.month && !d.isAfter(today)) {
            if (isActive(h, d, cal)) {
                due++
                if (d.toString() in checked) done++
            }
            d = d.plusDays(1)
        }
        return done to due
    }

    suspend fun setDone(ctx: Context, h: Habit, date: LocalDate, done: Boolean) {
        val dao = AppDb.get(ctx).dao()
        if (done) dao.insertCheck(HabitCheck(h.id, date.toString())) else dao.deleteCheck(h.id, date.toString())
        if (date == LocalDate.now()) {
            Notifier.cancel(ctx, HabitReminders.notifId(h.id))
            HabitReminders.schedule(ctx, h)
        }
        KotibWidget.refresh(ctx)
        uz.pat.kotib.sync.NotionSync.schedule(ctx)
    }

    suspend fun toggle(ctx: Context, h: Habit, date: LocalDate) {
        val dao = AppDb.get(ctx).dao()
        setDone(ctx, h, date, dao.isChecked(h.id, date.toString()) == 0)
    }

    suspend fun save(ctx: Context, h: Habit): Long {
        val dao = AppDb.get(ctx).dao()
        val id = dao.upsertHabit(h)
        val real = if (h.id == 0L) h.copy(id = id) else h
        HabitReminders.schedule(ctx, real)
        KotibWidget.refresh(ctx)
        uz.pat.kotib.sync.NotionSync.schedule(ctx)
        return real.id
    }

    suspend fun archive(ctx: Context, h: Habit) {
        AppDb.get(ctx).dao().archiveHabit(h.id)
        HabitReminders.cancel(ctx, h.id)
        KotibWidget.refresh(ctx)
    }

    /**
     * "Har kuni" / "Ish kunlari" deb kiritilgan vazifani odatga aylantiradi.
     * Shu nomli odat bo'lsa — unga qo'shiladi (bajarilgan bo'lsa, o'sha kun belgilanadi).
     */
    suspend fun fromTask(ctx: Context, t: Task): Long {
        val dao = AppDb.get(ctx).dao()
        val title = t.title.trim()
        val existing = dao.habitsNow().firstOrNull { it.title.trim().equals(title, ignoreCase = true) }
        val habitId = if (existing != null) {
            if (t.time != null && existing.time == null) dao.upsertHabit(existing.copy(time = t.time))
            existing.id
        } else {
            save(
                ctx,
                Habit(
                    title = title,
                    repeat = t.repeat,
                    time = t.time,
                    startDate = minOf(t.date ?: LocalDate.now().toString(), LocalDate.now().toString()),
                ),
            )
        }
        if (t.done && t.date != null) dao.insertCheck(HabitCheck(habitId, t.date))
        return habitId
    }

    /** Eski "har kuni" vazifalarni bir marta odatlarga ko'chirish (Notion'dan kelganlari ham) */
    suspend fun convertRoutineTasks(ctx: Context) {
        val dao = AppDb.get(ctx).dao()
        val tasks = dao.routineTasks()
        if (tasks.isEmpty()) return
        val groups = tasks.groupBy { it.title.trim().lowercase() }
        for ((_, list) in groups) {
            val open = list.firstOrNull { !it.done } ?: list.first()
            val first = list.mapNotNull { it.date }.minOrNull()
            val id = fromTask(ctx, open.copy(done = false, date = first ?: open.date))
            for (t in list) {
                if (t.done && t.date != null) dao.insertCheck(HabitCheck(id, t.date))
                TaskOps.delete(ctx, t)
            }
            dao.habit(id)?.let { HabitReminders.schedule(ctx, it) }
        }
        KotibWidget.refresh(ctx)
    }

    /** Bugungi holat: (bajarildi, jami) */
    suspend fun todayCounts(ctx: Context): Pair<Int, Int> {
        val dao = AppDb.get(ctx).dao()
        val today = LocalDate.now()
        val habits = dao.habitsNow()
        if (habits.isEmpty()) return 0 to 0
        val cal = WorkCal.load(ctx)
        val active = habits.filter { isActive(it, today, cal) }
        val checked = dao.checksBetweenNow(today.toString(), today.plusDays(1).toString()).map { it.habitId }.toSet()
        return active.count { it.id in checked } to active.size
    }
}

/** Odat eslatmalari: belgilangan vaqtda, agar hali bajarilmagan bo'lsa */
object HabitReminders {
    const val EXTRA_ID = "habit_id"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun pi(ctx: Context, id: Long): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 600_000 + (id % 100_000).toInt(),
            Intent(ctx, HabitReminderReceiver::class.java).putExtra(EXTRA_ID, id), FLAGS,
        )

    fun notifId(id: Long): Int = 700_000 + (id % 100_000).toInt()

    fun cancel(ctx: Context, id: Long) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pi(ctx, id))
        Notifier.cancel(ctx, notifId(id))
    }

    /** Keyingi eslatma: bugun (vaqti o'tmagan va bajarilmagan bo'lsa) yoki keyingi faol kun */
    suspend fun schedule(ctx: Context, h: Habit) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val p = pi(ctx, h.id)
        val tm = h.time?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        if (h.archived || tm == null) {
            am.cancel(p)
            return
        }
        val dao = AppDb.get(ctx).dao()
        val cal = WorkCal.load(ctx)
        val now = System.currentTimeMillis()
        var d = LocalDate.now()
        var at: Long? = null
        for (i in 0 until 30) {
            val ms = d.atTime(tm).atZone(T.zone).toInstant().toEpochMilli()
            val doneToday = i == 0 && dao.isChecked(h.id, d.toString()) > 0
            if (ms > now && HabitOps.isActive(h, d, cal) && !doneToday) {
                at = ms
                break
            }
            d = d.plusDays(1)
        }
        if (at == null) {
            am.cancel(p)
            return
        }
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
        }
    }

    suspend fun scheduleAll(ctx: Context) {
        AppDb.get(ctx).dao().habitsNow().forEach { schedule(ctx, it) }
    }
}

class HabitReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(HabitReminders.EXTRA_ID, -1L)
        if (id <= 0) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDb.get(app).dao()
                val h = dao.habit(id)
                val today = LocalDate.now()
                if (h != null && !h.archived && HabitOps.isActive(h, today, WorkCal.load(app)) &&
                    dao.isChecked(h.id, today.toString()) == 0
                ) {
                    val done = PendingIntent.getBroadcast(
                        app, 800_000 + (id % 100_000).toInt(),
                        Intent(app, HabitDoneReceiver::class.java).putExtra(HabitReminders.EXTRA_ID, id),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    val n = NotificationCompat.Builder(app, Notifier.CH_PLACE)
                        .setSmallIcon(R.drawable.ic_stat)
                        .setContentTitle("↻ ${h.title}")
                        .setContentText("Bugun hali belgilanmagan")
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setContentIntent(Notifier.openApp(app, MainActivity.SCREEN_TASKS, 18))
                        .addAction(0, "✓ Qildim", done)
                        .setAutoCancel(true)
                        .build()
                    Notifier.post(app, HabitReminders.notifId(id), n)
                }
                if (h != null) HabitReminders.schedule(app, h)
            } finally {
                pending.finish()
            }
        }
    }
}

class HabitDoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(HabitReminders.EXTRA_ID, -1L)
        if (id <= 0) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val h = AppDb.get(app).dao().habit(id)
                if (h != null) HabitOps.setDone(app, h, LocalDate.now(), true)
                Notifier.cancel(app, HabitReminders.notifId(id))
            } finally {
                pending.finish()
            }
        }
    }
}
