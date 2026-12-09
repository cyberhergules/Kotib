package uz.pat.kotib.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import uz.pat.kotib.alarm.AlarmScheduler
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Task
import uz.pat.kotib.tasks.TaskOps
import uz.pat.kotib.tasks.TaskReminders
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.util.WorkCal
import uz.pat.kotib.util.som
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Notion bilan sinxronlash:
 *  - "Kotib vazifalar" bazasi <-> telefondagi vazifalar (ikki tomonlama)
 *  - "Kotib holati" bazasiga harajat, budilnik va kun holati (kompyuter paneli uchun)
 */
object NotionSync {
    private const val API = "https://api.notion.com/v1"
    private const val VERSION = "2022-06-28"
    private const val WORK_ONCE = "kotib_notion_once"
    private const val WORK_PERIODIC = "kotib_notion_periodic"

    private val PRIO = listOf("Oddiy", "O'rta", "Muhim")
    private val REPEAT = mapOf("DAILY" to "Har kuni", "WORKDAYS" to "Ish kunlari", "WEEKLY" to "Har hafta", "MONTHLY" to "Har oy")

    fun enabled(ctx: Context) = Prefs(ctx).notionToken.isNotBlank()

    private fun constraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** O'zgarishdan keyin bir necha soniyada sinxronlash */
    fun schedule(ctx: Context) {
        if (!enabled(ctx)) return
        val req = OneTimeWorkRequestBuilder<NotionWorker>()
            .setInitialDelay(4, TimeUnit.SECONDS)
            .setConstraints(constraints())
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(WORK_ONCE, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    /** Har 15 daqiqada (Android ruxsat bergan eng qisqa oraliq) */
    fun schedulePeriodic(ctx: Context) {
        if (!enabled(ctx)) return
        val req = PeriodicWorkRequestBuilder<NotionWorker>(15, TimeUnit.MINUTES).setConstraints(constraints()).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK_PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    // ---------------- HTTP ----------------

    internal fun call(token: String, method: String, path: String, body: JSONObject? = null): JSONObject {
        val c = URL(API + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Notion-Version", VERSION)
        c.setRequestProperty("Content-Type", "application/json")
        if (body != null) {
            c.doOutput = true
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) {
            val msg = try { JSONObject(text).optString("message", text) } catch (_: Exception) { text }
            throw IOException("Notion $code: $msg")
        }
        return if (text.isBlank()) JSONObject() else JSONObject(text)
    }

    internal fun queryAll(token: String, db: String, filter: JSONObject? = null): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        var cursor: String? = null
        do {
            val body = JSONObject().put("page_size", 100)
            if (filter != null) body.put("filter", filter)
            if (cursor != null) body.put("start_cursor", cursor)
            val r = call(token, "POST", "/databases/$db/query", body)
            val arr = r.optJSONArray("results") ?: JSONArray()
            for (i in 0 until arr.length()) out.add(arr.getJSONObject(i))
            cursor = if (r.optBoolean("has_more")) r.optString("next_cursor", "").ifBlank { null } else null
        } while (cursor != null)
        return out
    }

    // ---------------- Xususiyatlar ----------------

    internal fun text(s: String): JSONArray =
        if (s.isEmpty()) JSONArray() else JSONArray().put(JSONObject().put("text", JSONObject().put("content", s.take(1900))))

    internal fun select(name: String?) =
        if (name.isNullOrBlank()) JSONObject().put("select", JSONObject.NULL) else JSONObject().put("select", JSONObject().put("name", name))

    private fun props(t: Task): JSONObject {
        val p = JSONObject()
        p.put("Vazifa", JSONObject().put("title", text(t.title)))
        p.put("Bajarildi", JSONObject().put("checkbox", t.done))
        p.put("Izoh", JSONObject().put("rich_text", text(t.note)))
        p.put("Muhimlik", select(PRIO.getOrElse(t.priority) { "Oddiy" }))
        p.put("Teg", select(t.project.ifBlank { null }))
        p.put("Takror", select(REPEAT[t.repeat]))
        val d = t.date
        if (d == null) {
            p.put("Sana", JSONObject().put("date", JSONObject.NULL))
        } else {
            val start = if (t.time != null) {
                val offset = ZonedDateTime.now().offset.id.let { if (it == "Z") "+00:00" else it }
                "${d}T${t.time}:00$offset"
            } else d
            p.put("Sana", JSONObject().put("date", JSONObject().put("start", start)))
        }
        return p
    }

    internal fun plain(arr: JSONArray?): String {
        if (arr == null) return ""
        val sb = StringBuilder()
        for (i in 0 until arr.length()) sb.append(arr.getJSONObject(i).optString("plain_text"))
        return sb.toString()
    }

    private data class Remote(
        val id: String,
        val edited: Long,
        val title: String,
        val done: Boolean,
        val date: String?,
        val time: String?,
        val priority: Int,
        val project: String,
        val repeat: String,
        val note: String,
    )

    private fun parse(page: JSONObject): Remote {
        val p = page.getJSONObject("properties")
        val title = plain(p.optJSONObject("Vazifa")?.optJSONArray("title"))
        val done = p.optJSONObject("Bajarildi")?.optBoolean("checkbox") ?: false
        val dateObj = p.optJSONObject("Sana")?.optJSONObject("date")
        val start = dateObj?.optString("start", "")?.ifBlank { null }
        var date: String? = null
        var time: String? = null
        if (start != null) {
            if (start.contains('T')) {
                val odt = try { OffsetDateTime.parse(start).atZoneSameInstant(T.zone) } catch (_: Exception) { null }
                if (odt != null) {
                    date = odt.toLocalDate().toString()
                    time = T.hm(odt.hour, odt.minute)
                } else {
                    date = start.take(10)
                }
            } else {
                date = start.take(10)
            }
        }
        val prioName = p.optJSONObject("Muhimlik")?.optJSONObject("select")?.optString("name")
        val tag = p.optJSONObject("Teg")?.optJSONObject("select")?.optString("name").orEmpty()
        val rep = p.optJSONObject("Takror")?.optJSONObject("select")?.optString("name")
        val note = plain(p.optJSONObject("Izoh")?.optJSONArray("rich_text"))
        val edited = try { OffsetDateTime.parse(page.optString("last_edited_time")).toInstant().toEpochMilli() } catch (_: Exception) { 0L }
        return Remote(
            id = page.getString("id").replace("-", ""),
            edited = edited,
            title = title,
            done = done,
            date = date,
            time = time,
            priority = PRIO.indexOf(prioName).coerceAtLeast(0),
            project = tag,
            repeat = REPEAT.entries.firstOrNull { it.value == rep }?.key ?: "",
            note = note,
        )
    }

    // ---------------- Sinxronlash ----------------

    private val mutex = Mutex()

    // ---------------- Vazifa fayllari ----------------

    /** Shu sinxronlashda Notion qabul qiladigan eng katta fayl (bepul rejada 5 MB) */
    private var fileLimit: Long? = null

    private fun fileLimit(token: String): Long {
        fileLimit?.let { return it }
        val fromApi = try {
            call(token, "GET", "/users/me").optJSONObject("bot")?.optJSONObject("workspace_limits")
                ?.optLong("max_file_upload_size_in_bytes", 0L) ?: 0L
        } catch (_: Exception) {
            0L
        }
        val limit = (if (fromApi > 0) fromApi else 5L * 1024 * 1024).coerceAtMost(20L * 1024 * 1024)
        fileLimit = limit
        return limit
    }

    /** Vazifalar bazasida "Fayllar" ustuni bo'lmasa — qo'shadi */
    private fun ensureFilesProp(prefs: Prefs, token: String, db: String) {
        if (prefs.notionFilesPropDb == db) return
        call(
            token, "PATCH", "/databases/$db",
            JSONObject().put("properties", JSONObject().put("Fayllar", JSONObject().put("files", JSONObject()))),
        )
        prefs.notionFilesPropDb = db
    }

    /** Notion fayl qabul qilmadi (hajm, tur) — bu faylni o'tkazib yuboramiz; tarmoq xatosi bo'lsa keyinroq qayta urinamiz */
    private fun rejected(e: IOException) = Regex("^Notion (fayl )?(400|413|415)").containsMatchIn(e.message.orEmpty())

    private fun pushTaskFiles(prefs: Prefs, token: String, db: String, nid: String, t: Task) {
        ensureFilesProp(prefs, token, db)
        val arr = JSONArray()
        for (path in uz.pat.kotib.tasks.TaskFiles.list(t.files)) {
            val f = java.io.File(path)
            if (!f.exists()) continue
            val limit = fileLimit(token)
            val bytes = when {
                uz.pat.kotib.tasks.TaskFiles.kind(path) == uz.pat.kotib.tasks.TaskFiles.Kind.IMAGE -> DataSync.compress(path)
                f.length() <= limit -> f.readBytes()
                else -> null // katta video — faqat telefonda qoladi
            }
            if (bytes == null || bytes.size > limit) continue
            try {
                val id = DataSync.uploadBytes(token, f.name, uz.pat.kotib.tasks.TaskFiles.mime(path), bytes)
                arr.put(JSONObject().put("type", "file_upload").put("name", f.name).put("file_upload", JSONObject().put("id", id)))
            } catch (e: IOException) {
                if (!rejected(e)) throw e
            }
        }
        call(token, "PATCH", "/pages/$nid", JSONObject().put("properties", JSONObject().put("Fayllar", JSONObject().put("files", arr))))
    }

    /** Natija matni (Sozlamalarda ko'rsatiladi) */
    suspend fun syncNow(ctx: Context): String = mutex.withLock { syncInner(ctx) }

    private suspend fun syncInner(ctx: Context): String {
        val prefs = Prefs(ctx)
        val token = prefs.notionToken
        if (token.isBlank()) return "Notion kaliti kiritilmagan"
        val tasksDb = prefs.notionTasksDb.replace("-", "")
        val statusDb = prefs.notionStatusDb.replace("-", "")
        val dao = AppDb.get(ctx).dao()
        val startedAt = System.currentTimeMillis()
        val lastSync = prefs.notionLastSync
        var pushed = 0
        var pulled = 0

        return try {
            // 1) O'chirilganlarni arxivlash
            val archive = prefs.notionArchiveQueue
            archive.forEach { nid ->
                try {
                    call(token, "PATCH", "/pages/$nid", JSONObject().put("archived", true))
                } catch (_: Exception) {
                }
            }
            if (archive.isNotEmpty()) prefs.notionArchiveQueue = emptySet()

            // 2) Telefondagi o'zgarishlarni yuborish
            fileLimit = null
            for (t in dao.dirtyTasks(lastSync)) {
                var nid = t.notionId
                var created = false
                if (nid == null) {
                    val body = JSONObject()
                        .put("parent", JSONObject().put("database_id", tasksDb))
                        .put("properties", props(t))
                    val r = call(token, "POST", "/pages", body)
                    nid = r.getString("id").replace("-", "")
                    dao.setNotionId(t.id, nid)
                    created = true
                } else {
                    try {
                        call(token, "PATCH", "/pages/$nid", JSONObject().put("properties", props(t)))
                    } catch (e: IOException) {
                        // Notion'da o'chirilgan bo'lsa — qayta yaratamiz
                        if (e.message?.contains("404") == true || e.message?.contains("archived", true) == true) {
                            val r = call(token, "POST", "/pages", JSONObject().put("parent", JSONObject().put("database_id", tasksDb)).put("properties", props(t)))
                            nid = r.getString("id").replace("-", "")
                            dao.setNotionId(t.id, nid)
                            created = true
                        } else {
                            throw e
                        }
                    }
                }
                // Rasm, video, ovoz — kompyuterda ko'rinishi uchun
                if (t.files != t.filesSynced || (created && t.files.isNotBlank())) {
                    pushTaskFiles(prefs, token, tasksDb, requireNotNull(nid), t)
                    dao.setTaskFilesSynced(t.id, t.files)
                }
                pushed++
            }

            // 3) Notion'dagi o'zgarishlarni olish
            val remote = queryAll(token, tasksDb).map { parse(it) }
            val remoteIds = remote.map { it.id }.toSet()
            for (r in remote) {
                if (r.title.isBlank()) continue
                val local = dao.taskByNotion(r.id)
                if (local == null) {
                    val id = dao.upsertTask(
                        Task(
                            title = r.title, date = r.date, time = r.time, done = r.done, note = r.note,
                            priority = r.priority, project = r.project, repeat = r.repeat,
                            notionId = r.id, updatedAt = 0,
                        ),
                    )
                    TaskReminders.schedule(ctx, Task(id = id, title = r.title, date = r.date, time = r.time, done = r.done))
                    pulled++
                } else if (local.updatedAt <= lastSync || r.edited > local.updatedAt) {
                    val updated = local.copy(
                        title = r.title, date = r.date, time = r.time, done = r.done, note = r.note,
                        priority = r.priority, project = r.project, repeat = r.repeat,
                    )
                    if (updated != local) {
                        dao.upsertTask(updated.copy(updatedAt = local.updatedAt.coerceAtMost(lastSync)))
                        if (updated.done) TaskReminders.cancel(ctx, local.id) else TaskReminders.schedule(ctx, updated)
                        // Kompyuterda takrorlanadigan vazifa bajarilsa — keyingisini yaratamiz
                        if (!local.done && updated.done && updated.repeat.isNotEmpty()) TaskOps.spawnNext(ctx, updated)
                        pulled++
                    }
                }
            }
            // Notion'da o'chirilganlarni telefondan ham olib tashlash
            for (t in dao.syncedTasks()) {
                val nid = t.notionId ?: continue
                if (nid !in remoteIds && t.updatedAt <= lastSync) {
                    TaskReminders.cancel(ctx, t.id)
                    dao.deleteTask(t)
                    uz.pat.kotib.tasks.TaskFiles.cleanup(ctx, uz.pat.kotib.tasks.TaskFiles.list(t.files))
                }
            }

            // 4) Harajat, qarz, qo'shimcha ish, har kungi vazifalar
            val (p2, l2) = DataSync.run(ctx, token, lastSync)
            pushed += p2
            pulled += l2

            // 5) Holat (kompyuter paneli uchun)
            if (statusDb.isNotBlank()) pushStatus(ctx, token, statusDb)

            prefs.notionLastSync = startedAt
            val msg = "✓ ${T.time(System.currentTimeMillis())} · yuborildi $pushed, olindi $pulled"
            prefs.notionLastResult = msg
            uz.pat.kotib.widget.KotibWidget.refresh(ctx)
            msg
        } catch (e: Exception) {
            val msg = "✗ ${T.time(System.currentTimeMillis())} · ${e.message ?: "xatolik"}"
            prefs.notionLastResult = msg
            msg
        }
    }

    /** "onamga tel=1|sport=0" — kompyuter paneli uchun bugungi odatlar */
    private suspend fun habitStatus(ctx: Context, today: LocalDate): String {
        val dao = AppDb.get(ctx).dao()
        val cal = WorkCal.load(ctx)
        val checked = dao.checksBetweenNow(today.toString(), today.plusDays(1).toString()).map { it.habitId }.toSet()
        return dao.habitsNow().filter { uz.pat.kotib.tasks.HabitOps.isActive(it, today, cal) }
            .joinToString("|") { it.title.replace("|", "/").replace("=", "-") + "=" + (if (it.id in checked) "1" else "0") }
    }

    private suspend fun pushStatus(ctx: Context, token: String, db: String) {
        val dao = AppDb.get(ctx).dao()
        val prefs = Prefs(ctx)
        val today = LocalDate.now()
        val month = YearMonth.from(today)
        val cal = WorkCal(dao.dayMarksNow().associateBy { it.date }, prefs.sixDayWeek)
        val offDays = (0 until 62).map { month.atDay(1).plusDays(it.toLong()) }.filter { cal.isOff(it) }.joinToString(",")
        val values = linkedMapOf(
            "Bugun sarflandi" to dao.sumExpenses(T.dayStart(), T.dayEnd()).som(),
            "Oy harajati" to dao.sumExpenses(T.monthStart(month), T.monthEnd(month)).som(),
            "Oy nomi" to T.months[today.monthValue - 1],
            "Keyingi budilnik" to (AlarmScheduler.nextAlarmText(ctx) ?: "—"),
            "Kun holati" to cal.describe(today).removePrefix("🎉 ").removePrefix("💼 "),
            "Dam kunlari" to offDays,
            "Joy eslatmalari" to dao.activePlacesNow().take(3).joinToString(" | ") { it.title + (if (it.note.isNotBlank()) " — " + it.note else "") },
            "Odatlar" to habitStatus(ctx, today),
            "Kategoriyalar" to dao.categoriesNow().joinToString("|") { it.emoji + " " + it.name },
            "Kartalar" to prefs.cardMap.entries.joinToString("|") { it.key + "=" + it.value },
            "Standart to'lov" to prefs.defaultPay,
            "Soat narxi" to prefs.hourlyRate.toString(),
            "Koeffitsient" to prefs.overtimeMultiplier.toString(),
            "Ish vaqti" to prefs.workStart + "-" + prefs.workEnd,
            "Yangilangan" to "${today} ${T.time(System.currentTimeMillis())}",
        )
        val existing = queryAll(token, db).associate { page ->
            plain(page.getJSONObject("properties").optJSONObject("Nomi")?.optJSONArray("title")) to page.getString("id")
        }
        for ((k, v) in values) {
            val props = JSONObject()
                .put("Nomi", JSONObject().put("title", text(k)))
                .put("Qiymat", JSONObject().put("rich_text", text(v)))
            val id = existing[k]
            if (id != null) call(token, "PATCH", "/pages/$id", JSONObject().put("properties", props))
            else call(token, "POST", "/pages", JSONObject().put("parent", JSONObject().put("database_id", db)).put("properties", props))
        }
    }
}

class NotionWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        try {
            uz.pat.kotib.tasks.HabitOps.convertRoutineTasks(applicationContext)
        } catch (_: Exception) {
        }
        val msg = NotionSync.syncNow(applicationContext)
        return if (msg.startsWith("✗") && runAttemptCount < 3) Result.retry() else Result.success()
    }
}
