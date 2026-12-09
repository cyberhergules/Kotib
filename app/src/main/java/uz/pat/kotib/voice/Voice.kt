package uz.pat.kotib.voice

import android.content.Context
import android.util.Base64
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import uz.pat.kotib.MainActivity
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Expense
import uz.pat.kotib.data.Task
import uz.pat.kotib.data.VoiceNote
import uz.pat.kotib.tasks.TaskFiles
import uz.pat.kotib.tasks.TaskOps
import uz.pat.kotib.util.Fx
import uz.pat.kotib.util.Notifier
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.util.som
import uz.pat.kotib.widget.KotibWidget
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Ovozli buyruqlar navbati.
 * Yozib olingan ovoz darhol saqlanadi; internet bo'lganda Gemini uni matnga aylantirib tushunadi
 * va vazifa yoki kirim/chiqim qilib qo'shadi. Internet bo'lmasa — ulanishi bilan o'zi bajariladi.
 */
object VoiceInbox {

    const val MODE_TASK = "task"
    const val MODE_MONEY = "money"

    private const val WORK = "voice_inbox"

    /** Yangi yozuvni navbatga qo'yadi */
    suspend fun add(ctx: Context, file: File, mode: String): Long = withContext(Dispatchers.IO) {
        val id = AppDb.get(ctx).dao().insertVoice(VoiceNote(path = file.path, mode = mode))
        schedule(ctx)
        id
    }

    fun schedule(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<VoiceWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    suspend fun retry(ctx: Context, v: VoiceNote) {
        AppDb.get(ctx).dao().updateVoice(v.copy(status = VoiceNote.PENDING, error = "", attempts = 0))
        schedule(ctx)
    }

    suspend fun delete(ctx: Context, v: VoiceNote) {
        val dao = AppDb.get(ctx).dao()
        dao.deleteVoice(v)
        TaskFiles.cleanup(ctx, listOf(v.path))
    }

    /** Vaqtincha xato (internet, limit) — keyinroq qayta urinish kerak */
    class Later(msg: String) : Exception(msg)

    /** @return false — keyinroq qayta urinish kerak */
    suspend fun process(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        val dao = AppDb.get(ctx).dao()
        val prefs = Prefs(ctx)
        if (prefs.geminiKey.isBlank()) return@withContext true // kalit kiritilganda qayta ishga tushadi
        val seen = HashSet<Long>()
        var ok = true
        while (true) {
            val batch = dao.pendingVoices().filter { it.id !in seen }
            if (batch.isEmpty()) break
            for (v0 in batch) {
                seen += v0.id
                val v = v0.copy(attempts = v0.attempts + 1)
                try {
                    val r = Gemini.understand(ctx, v)
                    apply(ctx, v, r)
                } catch (e: Later) {
                    dao.updateVoice(v.copy(error = e.message.orEmpty()))
                    ok = false
                    if (v.attempts >= 12) fail(ctx, v, "", e.message.orEmpty())
                } catch (e: Gemini.KeyProblem) {
                    dao.updateVoice(v.copy(error = e.message.orEmpty()))
                    Notifier.simple(ctx, 709_999, "🎙 Gemini kaliti ishlamadi", e.message.orEmpty() + " — Sozlamalarda tekshiring", Notifier.CH_VOICE, MainActivity.SCREEN_SETTINGS)
                    return@withContext true
                } catch (e: Exception) {
                    fail(ctx, v, "", e.message ?: e.javaClass.simpleName)
                }
            }
        }
        // 3 kundan eski bajarilganlarni tozalash (vazifaga biriktirilgan ovoz qoladi)
        val old = dao.oldVoices(System.currentTimeMillis() - 3L * 86_400_000)
        old.forEach { dao.deleteVoice(it) }
        TaskFiles.cleanup(ctx, old.map { it.path })
        ok
    }

    private suspend fun fail(ctx: Context, v: VoiceNote, transcript: String, why: String) {
        AppDb.get(ctx).dao().updateVoice(v.copy(status = VoiceNote.FAILED, transcript = transcript.ifBlank { v.transcript }, error = why))
        Notifier.simple(
            ctx, notifId(v),
            "🎙 Ovozli buyruq tushunilmadi",
            (if (transcript.isNotBlank()) "«$transcript» — " else "") + "ochib, qo'lda qo'shing",
            Notifier.CH_VOICE, MainActivity.SCREEN_HOME,
        )
    }

    private fun notifId(v: VoiceNote) = 710_000 + (v.id % 10_000).toInt()

    // ---------------- Natijani qo'llash ----------------

    private val HM = Regex("^([01]?\\d|2[0-3]):([0-5]\\d)$")

    private fun hm(s: String?): String? {
        val m = HM.find(s?.trim().orEmpty()) ?: return null
        return m.groupValues[1].padStart(2, '0') + ":" + m.groupValues[2]
    }

    private fun day(s: String?): LocalDate? = try {
        s?.trim()?.takeIf { it.isNotEmpty() && it != "null" }?.let { LocalDate.parse(it) }
    } catch (_: Exception) {
        null
    }

    private fun str(o: JSONObject, k: String): String =
        if (o.isNull(k)) "" else o.optString(k, "").trim().let { if (it == "null") "" else it }

    private suspend fun apply(ctx: Context, v: VoiceNote, r: JSONObject) {
        val dao = AppDb.get(ctx).dao()
        val transcript = str(r, "transcript")
        val kind = str(r, "kind").lowercase()
        val said = LocalDateTime.ofInstant(Instant.ofEpochMilli(v.createdAt), T.zone)
        when (kind) {
            "task" -> {
                val title = str(r, "title").ifBlank { transcript }
                if (title.isBlank()) return fail(ctx, v, transcript, "bo'sh")
                var date = day(str(r, "date"))
                var time = hm(str(r, "time"))
                var remind = hm(str(r, "remind"))
                if (time == null && remind != null) {
                    time = remind
                    remind = null
                }
                if (remind == time) remind = null
                if (date == null && time != null) {
                    date = if (LocalTime.parse(time).isAfter(said.toLocalTime())) said.toLocalDate() else said.toLocalDate().plusDays(1)
                }
                val repeat = str(r, "repeat").uppercase().takeIf { it in setOf("DAILY", "WORKDAYS", "WEEKLY", "MONTHLY") } ?: ""
                if (repeat.isNotEmpty() && date == null) date = said.toLocalDate()
                val task = Task(
                    title = title.replaceFirstChar { it.uppercase() },
                    date = date?.toString(),
                    time = if (date == null) null else time,
                    remind = if (date == null) null else remind,
                    priority = r.optInt("priority", 0).coerceIn(0, 2),
                    repeat = if (date == null) "" else repeat,
                    // Ovozning o'zi ham vazifada qoladi — qayta eshitish mumkin
                    files = if (File(v.path).exists()) v.path else "",
                )
                TaskOps.save(ctx, task)
                val whenTxt = TaskOps.dateLabel(task.date, task.time).ifBlank { "sanasiz" } +
                    (task.remind?.let { " · 🔔 $it" } ?: "") +
                    (if (repeat.isNotEmpty()) " · ↻ " + TaskOps.repeatLabel(repeat).lowercase() else "")
                val res = "Vazifa: ${task.title} · $whenTxt"
                dao.updateVoice(v.copy(status = VoiceNote.DONE, transcript = transcript, result = res, error = ""))
                Notifier.simple(ctx, notifId(v), "🎙 Vazifa qo'shildi", "${task.title}\n$whenTxt", Notifier.CH_VOICE, MainActivity.SCREEN_TASKS)
            }
            "expense", "income" -> {
                var amount = r.optLong("amount", 0L)
                if (amount <= 0) return fail(ctx, v, transcript, "summa aytilmadi")
                val ccy = str(r, "currency").uppercase()
                var note = "🎙 $transcript"
                if (ccy == "USD" || ccy == "EUR" || ccy == "RUB") {
                    val rate = Fx.rate(ctx, ccy)
                    note = "🎙 ${Fx.symbol(ccy)}$amount (kurs ${rate.toLong()}) · $transcript"
                    amount = Math.round(amount * rate)
                }
                val cats = dao.categoriesNow().map { it.name }
                val catRaw = str(r, "category")
                val cat = cats.firstOrNull { it.equals(catRaw, ignoreCase = true) }
                val prefs = Prefs(ctx)
                val cards = prefs.cardMap
                val payRaw = str(r, "payment").uppercase()
                val pay = when {
                    payRaw == "NAQD" -> "NAQD"
                    payRaw in cards.keys -> payRaw
                    else -> prefs.defaultPay.takeIf { it == "NAQD" || it in cards.keys }
                }
                val d = day(str(r, "date"))
                val ts = if (d == null || d == said.toLocalDate()) v.createdAt
                else d.atTime(12, 0).atZone(T.zone).toInstant().toEpochMilli()
                val income = kind == "income"
                val title = str(r, "title")
                dao.insertExpense(
                    Expense(
                        amount = amount,
                        isIncome = income,
                        category = if (income) null else cat,
                        merchant = title.replaceFirstChar { it.uppercase() },
                        card = pay,
                        source = "VOICE",
                        timestamp = ts,
                        note = note.take(300),
                    ),
                )
                KotibWidget.refresh(ctx)
                uz.pat.kotib.sync.NotionSync.schedule(ctx)
                val label = (if (income) "Kirim" else "Chiqim") + ": " + amount.som() +
                    (cat?.let { " · $it" } ?: "") + (if (title.isNotBlank() && title != cat) " · $title" else "") +
                    (if (d != null && d != said.toLocalDate()) " · " + T.dayTitle(d) else "")
                dao.updateVoice(v.copy(status = VoiceNote.DONE, transcript = transcript, result = label, error = ""))
                Notifier.simple(ctx, notifId(v), if (income) "🎙 Kirim yozildi" else "🎙 Chiqim yozildi", label, Notifier.CH_VOICE, MainActivity.SCREEN_MONEY)
            }
            else -> fail(ctx, v, transcript, "tushunilmadi")
        }
    }
}

class VoiceWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result =
        if (VoiceInbox.process(applicationContext)) Result.success() else Result.retry()
}

/** Google Gemini: ovozni eshitib, nima qilish kerakligini JSON qilib qaytaradi */
object Gemini {

    /** Kalit noto'g'ri / ruxsat yo'q — qayta urinishdan foyda yo'q */
    class KeyProblem(msg: String) : Exception(msg)

    private class Http(val code: Int, msg: String) : IOException(msg)

    /** Avval ishlagani, keyin bepul rejadagi tezkor modellar */
    private val MODELS = listOf("gemini-3.5-flash", "gemini-flash-latest", "gemini-3.1-flash-lite", "gemini-2.5-flash")

    suspend fun understand(ctx: Context, v: VoiceNote): JSONObject {
        val prefs = Prefs(ctx)
        val key = prefs.geminiKey
        val file = File(v.path)
        if (!file.exists()) throw IllegalStateException("ovoz fayli topilmadi")
        val body = request(ctx, v, file)
        val models = (listOf(prefs.geminiModel) + MODELS).filter { it.isNotBlank() }.distinct()
        var lastErr = ""
        for (m in models) {
            try {
                val resp = call(key, m, body)
                if (prefs.geminiModel != m) prefs.geminiModel = m
                return parse(resp)
            } catch (e: Http) {
                val msg = e.message.orEmpty()
                when {
                    e.code == 400 && (msg.contains("API key", true) || msg.contains("API_KEY", true)) ->
                        throw KeyProblem("Kalit noto'g'ri")
                    e.code == 403 -> throw KeyProblem("Kalitga ruxsat yo'q ($msg)")
                    // Bu model yo'q yoki bepul rejada yopiq — keyingisini sinaymiz
                    e.code == 404 || (e.code == 400 && msg.contains("model", true)) ||
                        (e.code == 429 && msg.contains("limit: 0")) -> lastErr = "$m: $msg"
                    e.code == 429 || e.code >= 500 -> throw VoiceInbox.Later("Gemini band ($msg)")
                    else -> throw IllegalStateException("Gemini ${e.code}: $msg")
                }
            } catch (e: IOException) {
                throw VoiceInbox.Later("Internet: ${e.message}")
            }
        }
        throw IllegalStateException("Mos model topilmadi: $lastErr")
    }

    private suspend fun request(ctx: Context, v: VoiceNote, file: File): JSONObject {
        val dao = AppDb.get(ctx).dao()
        val cats = dao.categoriesNow().map { it.name }
        val cards = Prefs(ctx).cardMap
        val said = LocalDateTime.ofInstant(Instant.ofEpochMilli(v.createdAt), T.zone)
        val d0 = said.toLocalDate()
        val week = (0..7).joinToString("; ") { i ->
            val d = d0.plusDays(i.toLong())
            "${T.weekdays[d.dayOfWeek.value - 1]} = $d" + if (i == 0) " (bugun)" else if (i == 1) " (ertaga)" else ""
        }
        val prompt = """
            You are the input parser of "Kotib", a personal assistant app. The attached audio is a short voice command spoken in Uzbek (may contain Russian words).
            It was recorded on ${d0} at ${said.toLocalTime().withNano(0).withSecond(0)} (Tashkent time). Upcoming days: $week.
            The user opened the ${if (v.mode == VoiceInbox.MODE_MONEY) "income/expense" else "task"} screen, so prefer that kind unless the speech clearly says otherwise.

            Return JSON:
            - transcript: exactly what was said, in Uzbek Latin script (fix obvious recognition mistakes).
            - kind: "task" (something to do, meeting, call, reminder), "expense" (money spent: chiqim, to'ladim, sarfladim, xarajat, berdim), "income" (money received: kirim, tushdi, oldim, maosh, avans) or "unclear".
            For a task:
            - title: short task text in Uzbek, without the date/time/reminder words (e.g. "Uchrashuv", "Onamga qo'ng'iroq qilish").
            - date: yyyy-MM-dd resolved from words like bugun, ertaga, indinga, weekday names, "kelasi hafta", "15-dekabr"; empty if no day was said.
            - time: HH:mm of the event itself if said ("soat 10 da", "10:00 da"). Spoken hours 1-7 without context usually mean afternoon (13-19).
            - remind: HH:mm only if the user separately asks to be reminded at another time ("9 da eslat", "9:00 da eslatilsin"); otherwise empty.
            - priority: 2 if "muhim", "shoshilinch", "albatta"; otherwise 0.
            - repeat: "DAILY" (har kuni), "WORKDAYS" (ish kunlari), "WEEKLY" (har hafta), "MONTHLY" (har oy) or empty.
            For money:
            - amount: integer in the spoken currency ("35 ming" = 35000, "yuz ming" = 100000, "bir yarim million" = 1500000, "2 mln" = 2000000).
            - currency: "UZS" (so'm, default), or "USD" / "EUR" / "RUB" if said.
            - category: one name copied exactly from this list, or empty: ${cats.joinToString(", ")}.
            - title: short description, e.g. "Yo'l haqqi", "Tushlik", "Maosh".
            - payment: "NAQD" if cash (naqd) was said${if (cards.isNotEmpty()) ", or the 4 digits of the card if one of these cards was named: " + cards.entries.joinToString(", ") { "${it.value} = ${it.key}" } else ""}; otherwise empty.
            - date: yyyy-MM-dd if another day was said (kecha = ${d0.minusDays(1)}); otherwise empty.
            Leave fields that do not apply empty (or 0).
        """.trimIndent()

        val b64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        fun s(desc: String) = JSONObject().put("type", "STRING").put("description", desc)
        val schema = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject()
                    .put("transcript", s("what was said"))
                    .put("kind", s("task | expense | income | unclear"))
                    .put("title", s("short title"))
                    .put("date", s("yyyy-MM-dd or empty"))
                    .put("time", s("HH:mm or empty"))
                    .put("remind", s("HH:mm or empty"))
                    .put("priority", JSONObject().put("type", "INTEGER"))
                    .put("repeat", s("DAILY | WORKDAYS | WEEKLY | MONTHLY or empty"))
                    .put("amount", JSONObject().put("type", "INTEGER"))
                    .put("currency", s("UZS | USD | EUR | RUB"))
                    .put("category", s("category name or empty"))
                    .put("payment", s("NAQD, card digits or empty")),
            )
            .put("required", JSONArray().put("transcript").put("kind"))

        return JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject().put("role", "user").put(
                        "parts",
                        JSONArray()
                            .put(JSONObject().put("text", prompt))
                            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", TaskFiles.mime(file.path)).put("data", b64))),
                    ),
                ),
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0)
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", schema),
            )
    }

    private fun call(key: String, model: String, body: JSONObject): JSONObject {
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 20_000
        c.readTimeout = 90_000
        c.doOutput = true
        c.setRequestProperty("x-goog-api-key", key)
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) {
            val msg = try {
                JSONObject(text).optJSONObject("error")?.optString("message") ?: text
            } catch (_: Exception) {
                text
            }
            throw Http(code, msg.take(300))
        }
        return JSONObject(text)
    }

    private fun parse(resp: JSONObject): JSONObject {
        val parts = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw IllegalStateException("Gemini javob bermadi")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val p = parts.optJSONObject(i) ?: continue
            if (p.optBoolean("thought")) continue
            sb.append(p.optString("text"))
        }
        val raw = sb.toString().trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        return JSONObject(raw)
    }
}
