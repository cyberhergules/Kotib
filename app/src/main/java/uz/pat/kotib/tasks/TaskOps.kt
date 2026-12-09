package uz.pat.kotib.tasks

import android.content.Context
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Task
import uz.pat.kotib.util.T
import uz.pat.kotib.util.WorkCal
import uz.pat.kotib.widget.KotibWidget
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

object TaskOps {

    val REPEATS = listOf("" to "Takrorlanmaydi", "DAILY" to "Har kuni", "WORKDAYS" to "Ish kunlari", "WEEKLY" to "Har hafta", "MONTHLY" to "Har oy")

    fun repeatLabel(r: String): String = if (r.isEmpty()) "" else REPEATS.firstOrNull { it.first == r }?.second ?: ""

    suspend fun save(ctx: Context, task: Task): Long {
        val dao = AppDb.get(ctx).dao()
        // "Har kuni" / "Ish kunlari" — oddiy vazifa emas, har kuni belgilanadigan odat
        val oldFiles = if (task.id != 0L) dao.task(task.id)?.fileList().orEmpty() else emptyList()
        if (HabitOps.isRoutineRepeat(task.repeat)) {
            HabitOps.fromTask(ctx, task)
            if (task.id != 0L) delete(ctx, task)
            // Har kungi odatga fayl biriktirilmaydi
            TaskFiles.cleanup(ctx, oldFiles + task.fileList())
            return 0L
        }
        val t = task.copy(updatedAt = System.currentTimeMillis())
        val id = dao.upsertTask(t)
        val real = if (t.id == 0L) t.copy(id = id) else t
        // Oynada olib tashlangan fayllar
        TaskFiles.cleanup(ctx, oldFiles - t.fileList().toSet())
        uz.pat.kotib.sync.NotionSync.schedule(ctx)
        TaskReminders.schedule(ctx, real)
        KotibWidget.refresh(ctx)
        return real.id
    }

    /** Bajarildi / qayta ochish. Takrorlanadigan vazifa bajarilsa, keyingisi o'zi yaratiladi. */
    suspend fun toggle(ctx: Context, t: Task) {
        val dao = AppDb.get(ctx).dao()
        val nowDone = !t.done
        dao.setTaskDone(t.id, nowDone)
        if (nowDone) {
            TaskReminders.cancel(ctx, t.id)
            val d = t.date
            if (t.repeat.isNotEmpty() && d != null) spawnNext(ctx, t)
        } else {
            TaskReminders.schedule(ctx, t.copy(done = false))
        }
        KotibWidget.refresh(ctx)
        uz.pat.kotib.sync.NotionSync.schedule(ctx)
    }

    suspend fun delete(ctx: Context, t: Task) {
        t.notionId?.let { nid ->
            val p = uz.pat.kotib.util.Prefs(ctx)
            p.notionArchiveQueue = p.notionArchiveQueue + nid
            uz.pat.kotib.sync.NotionSync.schedule(ctx)
        }
        TaskReminders.cancel(ctx, t.id)
        val dao = AppDb.get(ctx).dao()
        val files = (dao.task(t.id)?.fileList().orEmpty() + t.fileList()).distinct()
        dao.deleteTask(t)
        TaskFiles.cleanup(ctx, files)
        KotibWidget.refresh(ctx)
    }

    /** Har kuni / ish kunlari takrorlanadigan vazifa (kundalik odat) */
    fun isRoutine(t: Task): Boolean = t.repeat == "DAILY" || t.repeat == "WORKDAYS"

    /**
     * Kecha bajarilmay qolgan har kungi vazifalar "muddati o'tgan" bo'lib to'planmaydi —
     * bugungi (ish kunlari uchun — navbatdagi ish) kunga ko'chadi.
     */
    suspend fun rollRoutines(ctx: Context) {
        val dao = AppDb.get(ctx).dao()
        val today = LocalDate.now()
        val stale = dao.staleRoutines(today.toString())
        if (stale.isEmpty()) return
        val cal = if (stale.any { it.repeat == "WORKDAYS" }) WorkCal.load(ctx) else null
        val now = System.currentTimeMillis()
        for (t in stale) {
            var d = today
            if (t.repeat == "WORKDAYS" && cal != null) {
                var guard = 0
                while (cal.isOff(d) && guard < 60) {
                    d = d.plusDays(1)
                    guard++
                }
            }
            val moved = t.copy(date = d.toString(), updatedAt = now)
            dao.upsertTask(moved)
            TaskReminders.schedule(ctx, moved)
        }
        uz.pat.kotib.sync.NotionSync.schedule(ctx)
        KotibWidget.refresh(ctx)
    }

    /** Takrorlanadigan vazifaning keyingisini yaratadi (Notion'dan "bajarildi" kelganda ham) */
    suspend fun spawnNext(ctx: Context, t: Task) {
        val d = t.date ?: return
        if (t.repeat.isEmpty() || HabitOps.isRoutineRepeat(t.repeat)) return
        val next = nextDate(ctx, LocalDate.parse(d), t.repeat)
        save(ctx, t.copy(id = 0, date = next.toString(), done = false, notionId = null, filesSynced = "", createdAt = System.currentTimeMillis()))
    }

    private suspend fun nextDate(ctx: Context, from: LocalDate, repeat: String): LocalDate {
        val base = if (from.isBefore(LocalDate.now())) LocalDate.now().minusDays(1) else from
        return when (repeat) {
            "DAILY" -> base.plusDays(1)
            "WEEKLY" -> from.plusWeeks(1).let { var n = it; while (n.isBefore(LocalDate.now())) n = n.plusWeeks(1); n }
            "MONTHLY" -> from.plusMonths(1).let { var n = it; while (n.isBefore(LocalDate.now())) n = n.plusMonths(1); n }
            "WORKDAYS" -> {
                val cal = WorkCal.load(ctx)
                var n = base.plusDays(1)
                var guard = 0
                while (cal.isOff(n) && guard < 60) {
                    n = n.plusDays(1)
                    guard++
                }
                n
            }
            else -> base.plusDays(1)
        }
    }

    /** "bugun", "ertaga 15:00", "29-dekabr" kabi sana yorlig'i */
    fun dateLabel(date: String?, time: String?): String {
        val parts = mutableListOf<String>()
        if (date != null) {
            val d = LocalDate.parse(date)
            val today = LocalDate.now()
            parts += when {
                d == today -> "bugun"
                d == today.plusDays(1) -> "ertaga"
                d == today.minusDays(1) -> "kecha"
                d.isAfter(today) && d.isBefore(today.plusDays(7)) -> T.weekdays[d.dayOfWeek.value - 1].lowercase()
                else -> "${d.dayOfMonth}-${T.months[d.monthValue - 1].lowercase()}"
            }
        }
        if (time != null) parts += time
        return parts.joinToString(", ")
    }
}

/**
 * Tezkor yozish: "ertaga 15:00 hisobot ! #ish" ->
 * sarlavha "hisobot", sana ertaga, vaqt 15:00, muhim, teg "Ish".
 */
object QuickParse {
    data class Result(
        val title: String,
        val date: LocalDate?,
        val time: String?,
        val priority: Int,
        val project: String,
        val repeat: String,
    )

    private val IC = RegexOption.IGNORE_CASE
    private val weekdays = listOf(
        "dushanba" to DayOfWeek.MONDAY, "seshanba" to DayOfWeek.TUESDAY, "chorshanba" to DayOfWeek.WEDNESDAY,
        "payshanba" to DayOfWeek.THURSDAY, "juma" to DayOfWeek.FRIDAY, "shanba" to DayOfWeek.SATURDAY,
        "yakshanba" to DayOfWeek.SUNDAY,
    )
    private val monthNames = listOf(
        "yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avgust", "sentabr", "oktabr", "noyabr", "dekabr",
    )

    fun parse(input: String, today: LocalDate = LocalDate.now()): Result {
        var s = " " + input.trim() + " "
        var date: LocalDate? = null
        var time: String? = null
        var priority = 0
        var project = ""
        var repeat = ""

        fun take(re: Regex, block: (MatchResult) -> Unit) {
            val m = re.find(s) ?: return
            block(m)
            s = s.removeRange(m.range).let { " " + it.trim() + " " }
        }

        take(Regex("\\s#([\\p{L}0-9_-]+)", IC)) { project = it.groupValues[1].replaceFirstChar { c -> c.uppercase() } }
        take(Regex("\\s(!{1,3}|muhim)(?=\\s)", IC)) { priority = 2 }
        take(Regex("\\shar\\s+kuni(?=\\s)", IC)) { repeat = "DAILY" }
        take(Regex("\\shar\\s+hafta(?=\\s)", IC)) { repeat = "WEEKLY" }
        take(Regex("\\shar\\s+oy(?=\\s)", IC)) { repeat = "MONTHLY" }
        take(Regex("\\sish\\s+kunlari(?=\\s)", IC)) { repeat = "WORKDAYS" }
        take(Regex("\\s(?:soat\\s+)?([01]?\\d|2[0-3]):([0-5]\\d)(?=\\s)", IC)) {
            time = String.format(java.util.Locale.US, "%02d:%s", it.groupValues[1].toInt(), it.groupValues[2])
        }
        if (time == null) {
            take(Regex("\\ssoat\\s+([01]?\\d|2[0-3])(?=\\s)", IC)) {
                time = String.format(java.util.Locale.US, "%02d:00", it.groupValues[1].toInt())
            }
        }
        take(Regex("\\s(bugun|ertaga|indinga)(?=\\s)", IC)) {
            date = when (it.groupValues[1].lowercase()) {
                "bugun" -> today
                "ertaga" -> today.plusDays(1)
                else -> today.plusDays(2)
            }
        }
        if (date == null) {
            for ((name, dow) in weekdays) {
                var found = false
                take(Regex("\\s${name}(?:ga|da)?(?=\\s)", IC)) {
                    date = today.with(TemporalAdjusters.nextOrSame(dow))
                    found = true
                }
                if (found) break
            }
        }
        if (date == null) {
            take(Regex("\\s(\\d{1,2})[-\\s]?(${monthNames.joinToString("|")})(?:ga|da|gacha)?(?=\\s)", IC)) {
                val day = it.groupValues[1].toInt()
                val month = monthNames.indexOf(it.groupValues[2].lowercase()) + 1
                date = safeDate(today, day, month)
            }
        }
        if (date == null) {
            take(Regex("\\s(\\d{1,2})\\.(\\d{1,2})(?:\\.(\\d{4}))?(?=\\s)", IC)) {
                val y = it.groupValues[3].toIntOrNull()
                date = safeDate(today, it.groupValues[1].toInt(), it.groupValues[2].toInt(), y)
            }
        }
        if (date == null && (time != null || repeat.isNotEmpty())) date = today

        val title = s.trim().replace(Regex("\\s+"), " ").replaceFirstChar { it.uppercase() }
        return Result(title, date, time, priority, project, repeat)
    }

    private fun safeDate(today: LocalDate, day: Int, month: Int, year: Int? = null): LocalDate? = try {
        var d = LocalDate.of(year ?: today.year, month, day)
        if (year == null && d.isBefore(today)) d = d.plusYears(1)
        d
    } catch (_: Exception) {
        null
    }
}
