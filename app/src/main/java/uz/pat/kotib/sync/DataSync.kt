package uz.pat.kotib.sync

import android.content.Context
import org.json.JSONObject
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Debt
import uz.pat.kotib.data.DebtKind
import uz.pat.kotib.data.Expense
import uz.pat.kotib.data.Habit
import uz.pat.kotib.data.HabitCheck
import uz.pat.kotib.data.KotibDao
import uz.pat.kotib.data.WorkDay
import uz.pat.kotib.data.WorkTrip
import uz.pat.kotib.data.imageList
import uz.pat.kotib.tasks.HabitReminders
import uz.pat.kotib.trips.WorkReport
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Harajat, qarz, qo'shimcha ish va har kungi vazifalarni Notion orqali kompyuter bilan almashish.
 *
 * Qoidalar:
 *  - telefonda o'zgargan qator (trigger updatedAt qo'yadi) yoki hali yuborilmagani — Notion'ga yoziladi;
 *  - Notion'dagi oxirgi o'zgarishlar olinadi (last_edited_time bo'yicha);
 *  - kompyuterda o'chirilsa "O'chirilgan" belgisi qo'yiladi → telefon o'chiradi va sahifani arxivlaydi;
 *  - telefonda o'chirilsa, sahifa arxivlanadi (sync_deleted navbati orqali).
 */
internal object DataSync {

    private val KIND_TITLES = listOf(DebtKind.LENT, DebtKind.BORROWED, DebtKind.GOT_BACK, DebtKind.PAID_BACK)
        .associateWith { DebtKind.title(it) }

    private class Ctx(val token: String, val dao: KotibDao, val lastSync: Long, val prefs: Prefs) {
        var pushed = 0
        var pulled = 0
        fun stamp(): Long = -System.currentTimeMillis()
    }

    /** @return (yuborildi, olindi) */
    suspend fun run(ctx: Context, token: String, lastSync: Long): Pair<Int, Int> {
        val prefs = Prefs(ctx)
        val c = Ctx(token, AppDb.get(ctx).dao(), lastSync, prefs)

        // 1) Telefonda o'chirilganlar — arxivga
        for (nid in c.dao.deletedNotionIds()) {
            try {
                NotionSync.call(token, "PATCH", "/pages/$nid", JSONObject().put("archived", true))
            } catch (e: IOException) {
                if (!gone(e)) continue
            }
            c.dao.clearDeleted(nid)
        }

        // 2) Yuborish (odatlar birinchi — belgilar ularga bog'lanadi)
        pushHabits(c, prefs.notionHabitsDb.clean())
        pushChecks(c, prefs.notionChecksDb.clean())
        pushExpenses(c, prefs.notionExpensesDb.clean())
        pushDebts(c, prefs.notionDebtsDb.clean())
        pushWork(c, prefs.notionWorkDb.clean())
        pushTrips(c, prefs.notionTripsDb.clean())

        // 3) Olish
        val since = if (lastSync <= 0) null else lastSync - 3 * 60_000
        pullHabits(ctx, c, prefs.notionHabitsDb.clean(), since)
        pullChecks(c, prefs.notionChecksDb.clean(), since)
        pullExpenses(c, prefs.notionExpensesDb.clean(), since)
        pullDebts(c, prefs.notionDebtsDb.clean(), since)
        pullWork(c, prefs.notionWorkDb.clean(), since)
        pullTrips(c, prefs.notionTripsDb.clean(), since)
        return c.pushed to c.pulled
    }

    private fun String.clean() = replace("-", "")

    private fun gone(e: IOException) = e.message?.let { it.contains("404") || it.contains("archived", true) } == true

    // ---------------- yordamchilar ----------------

    private fun prop() = JSONObject()
    private fun title(s: String) = JSONObject().put("title", NotionSync.text(s))
    private fun rich(s: String?) = JSONObject().put("rich_text", NotionSync.text(s.orEmpty()))
    private fun num(v: Number) = JSONObject().put("number", v)
    private fun check(b: Boolean) = JSONObject().put("checkbox", b)
    private fun date(start: String?) =
        if (start == null) JSONObject().put("date", JSONObject.NULL) else JSONObject().put("date", JSONObject().put("start", start))

    private fun isoTime(ms: Long): String =
        Instant.ofEpochMilli(ms).atZone(T.zone).toOffsetDateTime().withNano(0).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    private fun JSONObject.p(name: String): JSONObject? = optJSONObject("properties")?.optJSONObject(name)
    private fun JSONObject.str(name: String): String {
        val o = p(name) ?: return ""
        return NotionSync.plain(o.optJSONArray("title") ?: o.optJSONArray("rich_text"))
    }
    private fun JSONObject.numOf(name: String): Double = p(name)?.optDouble("number", 0.0)?.takeIf { !it.isNaN() } ?: 0.0
    private fun JSONObject.bool(name: String): Boolean = p(name)?.optBoolean("checkbox") ?: false
    private fun JSONObject.sel(name: String): String? = p(name)?.optJSONObject("select")?.optString("name")?.ifBlank { null }
    private fun JSONObject.dateStart(name: String): String? = p(name)?.optJSONObject("date")?.optString("start", "")?.ifBlank { null }
    private fun JSONObject.nid(): String = getString("id").replace("-", "")
    private fun JSONObject.edited(): Long =
        try { OffsetDateTime.parse(optString("last_edited_time")).toInstant().toEpochMilli() } catch (_: Exception) { 0L }

    /** "2026-12-09" yoki "2026-12-09T18:30:00+05:00" → epoch ms */
    private fun parseMs(s: String?): Long? {
        if (s == null) return null
        return try {
            if (s.contains('T')) OffsetDateTime.parse(s).toInstant().toEpochMilli()
            else java.time.LocalDate.parse(s.take(10)).atTime(12, 0).atZone(T.zone).toInstant().toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }

    private fun query(c: Ctx, db: String, since: Long?): List<JSONObject> {
        val filter = since?.let {
            JSONObject().put("timestamp", "last_edited_time").put(
                "last_edited_time",
                JSONObject().put("on_or_after", Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)),
            )
        }
        return NotionSync.queryAll(c.token, db, filter)
    }

    /** Yangi sahifa yoki mavjudini yangilash (Notion'da yo'qolgan bo'lsa — qayta yaratadi) */
    private fun upsertPage(c: Ctx, db: String, nid: String?, props: JSONObject): String {
        if (nid != null) {
            try {
                NotionSync.call(c.token, "PATCH", "/pages/$nid", JSONObject().put("properties", props))
                return nid
            } catch (e: IOException) {
                if (!gone(e)) throw e
            }
        }
        val r = NotionSync.call(
            c.token, "POST", "/pages",
            JSONObject().put("parent", JSONObject().put("database_id", db)).put("properties", props),
        )
        return r.getString("id").replace("-", "")
    }

    private fun archive(c: Ctx, nid: String) {
        try {
            NotionSync.call(c.token, "PATCH", "/pages/$nid", JSONObject().put("archived", true))
        } catch (_: Exception) {
        }
    }

    // ---------------- Harajatlar ----------------

    private fun expenseProps(e: Expense) = prop()
        .put("Qayerga", title(e.merchant))
        .put("Summa", num(e.amount))
        .put("Kategoriya", NotionSync.select(e.category?.replace(",", " ")))
        .put("Sana", date(isoTime(e.timestamp)))
        .put("To'lov", rich(e.card))
        .put("Kirim", check(e.isIncome))
        .put("Manba", rich(e.source))
        .put("Izoh", rich(e.note))
        .put("O'chirilgan", check(false))

    private suspend fun pushExpenses(c: Ctx, db: String) {
        for (e in c.dao.dirtyExpenses(c.lastSync)) {
            val nid = upsertPage(c, db, e.notionId, expenseProps(e))
            c.dao.setExpenseNotion(e.id, nid, c.stamp())
            c.pushed++
        }
    }

    private suspend fun pullExpenses(c: Ctx, db: String, since: Long?) {
        for (pg in query(c, db, since)) {
            val nid = pg.nid()
            val local = c.dao.expenseByNotion(nid)
            if (pg.bool("O'chirilgan")) {
                if (local != null) c.dao.deleteExpense(local) else archive(c, nid)
                c.pulled++
                continue
            }
            val amount = pg.numOf("Summa").toLong()
            if (amount <= 0) continue
            val fields = Expense(
                amount = amount,
                isIncome = pg.bool("Kirim"),
                category = pg.sel("Kategoriya"),
                merchant = pg.str("Qayerga"),
                card = pg.str("To'lov").ifBlank { null },
                source = pg.str("Manba").ifBlank { "PC" },
                timestamp = parseMs(pg.dateStart("Sana")) ?: System.currentTimeMillis(),
                note = pg.str("Izoh"),
            )
            if (local == null) {
                c.dao.insertExpense(fields.copy(notionId = nid, updatedAt = c.stamp()))
                c.pulled++
            } else if (local.updatedAt <= c.lastSync || pg.edited() > local.updatedAt) {
                val upd = local.copy(
                    amount = fields.amount, isIncome = fields.isIncome, category = fields.category, merchant = fields.merchant,
                    card = fields.card, source = fields.source, timestamp = fields.timestamp, note = fields.note,
                )
                if (upd != local) {
                    c.dao.updateExpense(upd.copy(updatedAt = c.stamp()))
                    c.pulled++
                }
            }
        }
    }

    // ---------------- Qarzlar ----------------

    private fun debtProps(d: Debt) = prop()
        .put("Ism", title(d.person))
        .put("Summa", num(d.amount))
        .put("Turi", NotionSync.select(KIND_TITLES[d.kind] ?: d.kind))
        .put("Sana", date(isoTime(d.timestamp)))
        .put("Izoh", rich(d.note))
        .put("O'chirilgan", check(false))

    private suspend fun pushDebts(c: Ctx, db: String) {
        for (d in c.dao.dirtyDebts(c.lastSync)) {
            val nid = upsertPage(c, db, d.notionId, debtProps(d))
            c.dao.setDebtNotion(d.id, nid, c.stamp())
            c.pushed++
        }
    }

    private suspend fun pullDebts(c: Ctx, db: String, since: Long?) {
        for (pg in query(c, db, since)) {
            val nid = pg.nid()
            val local = c.dao.debtByNotion(nid)
            if (pg.bool("O'chirilgan")) {
                if (local != null) c.dao.deleteDebt(local) else archive(c, nid)
                c.pulled++
                continue
            }
            val person = pg.str("Ism").trim()
            val amount = pg.numOf("Summa").toLong()
            if (person.isEmpty() || amount <= 0) continue
            val kindName = pg.sel("Turi")
            val kind = KIND_TITLES.entries.firstOrNull { it.value == kindName }?.key ?: DebtKind.LENT
            val ts = parseMs(pg.dateStart("Sana")) ?: System.currentTimeMillis()
            if (local == null) {
                c.dao.insertDebt(Debt(person = person, amount = amount, kind = kind, timestamp = ts, note = pg.str("Izoh"), notionId = nid, updatedAt = c.stamp()))
                c.pulled++
            } else if (local.updatedAt <= c.lastSync || pg.edited() > local.updatedAt) {
                val upd = local.copy(person = person, amount = amount, kind = kind, timestamp = ts, note = pg.str("Izoh"))
                if (upd != local) {
                    c.dao.updateDebt(upd.copy(updatedAt = c.stamp()))
                    c.pulled++
                }
            }
        }
    }

    // ---------------- Qo'shimcha ish ----------------

    private fun workProps(w: WorkDay) = prop()
        .put("Kun", title(w.date))
        .put("Sana", date(w.date))
        .put("To'liq kun", check(w.fullDay))
        .put("Boshlanish", rich(w.startTime))
        .put("Tugash", rich(w.endTime))
        .put("Soat", num(w.hours))
        .put("Summa", num(w.amount))
        .put("Izoh", rich(w.note))
        .put("O'chirilgan", check(false))

    private suspend fun pushWork(c: Ctx, db: String) {
        for (w in c.dao.dirtyWorkDays(c.lastSync)) {
            val nid = upsertPage(c, db, w.notionId, workProps(w))
            c.dao.setWorkDayNotion(w.date, nid, c.stamp())
            c.pushed++
        }
    }

    private suspend fun pullWork(c: Ctx, db: String, since: Long?) {
        for (pg in query(c, db, since)) {
            val nid = pg.nid()
            val local = c.dao.workDayByNotion(nid)
            if (pg.bool("O'chirilgan")) {
                if (local != null) c.dao.deleteWorkDay(local) else archive(c, nid)
                c.pulled++
                continue
            }
            val d = (pg.dateStart("Sana") ?: pg.str("Kun")).take(10)
            if (d.length != 10) continue
            val full = pg.bool("To'liq kun")
            val st = pg.str("Boshlanish").ifBlank { null }
            val en = pg.str("Tugash").ifBlank { null }
            val hours = (if (full) WorkReport.hoursBetween(c.prefs.workStart, c.prefs.workEnd) else 0.0) +
                (if (st != null && en != null) WorkReport.hoursBetween(st, en) else 0.0)
            val amount = if (c.prefs.hourlyRate > 0) (hours * c.prefs.hourlyRate * c.prefs.overtimeMultiplier).toLong() else 0L
            val fields = WorkDay(date = d, hours = hours, amount = amount, note = pg.str("Izoh"), fullDay = full, startTime = st, endTime = en)
            val sameDay = local ?: c.dao.workDay(d)
            when {
                sameDay == null -> {
                    c.dao.upsertWorkDay(fields.copy(notionId = nid, updatedAt = c.stamp()))
                    c.pulled++
                }
                sameDay.notionId != null && sameDay.notionId != nid -> archive(c, nid) // shu kun uchun ikkinchi yozuv
                sameDay.notionId == null -> c.dao.setWorkDayNotion(d, nid, System.currentTimeMillis()) // telefondagisi yuboriladi
                sameDay.updatedAt <= c.lastSync || pg.edited() > sameDay.updatedAt -> {
                    val upd = fields.copy(notionId = nid)
                    if (upd.copy(updatedAt = sameDay.updatedAt) != sameDay) {
                        if (sameDay.date != d) {
                            // sana kompyuterda o'zgartirilgan: eski qatorni olib tashlaymiz, sahifa esa qoladi
                            c.dao.deleteWorkDay(sameDay)
                            c.dao.clearDeleted(nid)
                        }
                        c.dao.upsertWorkDay(upd.copy(updatedAt = c.stamp()))
                        c.pulled++
                    }
                }
            }
        }
    }

    // ---------------- Har kungi vazifalar ----------------

    private fun habitProps(h: Habit) = prop()
        .put("Nomi", title(h.title))
        .put("Takror", NotionSync.select(if (h.repeat == "WORKDAYS") "Ish kunlari" else "Har kuni"))
        .put("Vaqt", rich(h.time))
        .put("Boshlangan", date(h.startDate))
        .put("O'chirilgan", check(h.archived))

    private suspend fun pushHabits(c: Ctx, db: String) {
        for (h in c.dao.dirtyHabits(c.lastSync)) {
            if (h.notionId == null && h.archived) continue
            val nid = upsertPage(c, db, h.notionId, habitProps(h))
            c.dao.setHabitNotion(h.id, nid, c.stamp())
            c.pushed++
        }
    }

    private suspend fun pullHabits(ctx: Context, c: Ctx, db: String, since: Long?) {
        for (pg in query(c, db, since)) {
            val nid = pg.nid()
            val local = c.dao.habitByNotion(nid)
            val name = pg.str("Nomi").trim()
            if (name.isEmpty()) continue
            val fields = Habit(
                title = name,
                repeat = if (pg.sel("Takror") == "Ish kunlari") "WORKDAYS" else "DAILY",
                time = pg.str("Vaqt").ifBlank { null },
                startDate = pg.dateStart("Boshlangan")?.take(10) ?: java.time.LocalDate.now().toString(),
                archived = pg.bool("O'chirilgan"),
            )
            if (local == null) {
                if (fields.archived) continue
                val id = c.dao.upsertHabit(fields.copy(notionId = nid, updatedAt = c.stamp()))
                HabitReminders.schedule(ctx, fields.copy(id = id))
                c.pulled++
            } else if (local.updatedAt <= c.lastSync || pg.edited() > local.updatedAt) {
                val upd = local.copy(title = fields.title, repeat = fields.repeat, time = fields.time, startDate = fields.startDate, archived = fields.archived)
                if (upd != local) {
                    c.dao.upsertHabit(upd.copy(updatedAt = c.stamp()))
                    if (upd.archived) HabitReminders.cancel(ctx, upd.id) else HabitReminders.schedule(ctx, upd)
                    c.pulled++
                }
            }
        }
    }

    private suspend fun pushChecks(c: Ctx, db: String) {
        for (k in c.dao.dirtyChecks(c.lastSync)) {
            val h = c.dao.habit(k.habitId) ?: continue
            val hn = h.notionId ?: continue // odat hali yuborilmagan
            val props = prop()
                .put("Nomi", title(h.title))
                .put("Odat", rich(hn))
                .put("Sana", date(k.date))
                .put("O'chirilgan", check(false))
            val nid = upsertPage(c, db, k.notionId, props)
            c.dao.setCheckNotion(k.habitId, k.date, nid, c.stamp())
            c.pushed++
        }
    }

    private suspend fun pullChecks(c: Ctx, db: String, since: Long?) {
        for (pg in query(c, db, since)) {
            val nid = pg.nid()
            val local = c.dao.checkByNotion(nid)
            if (pg.bool("O'chirilgan")) {
                if (local != null) c.dao.deleteCheck(local.habitId, local.date) else archive(c, nid)
                c.pulled++
                continue
            }
            if (local != null) continue
            val habit = c.dao.habitByNotion(pg.str("Odat").replace("-", "").trim()) ?: continue
            val d = pg.dateStart("Sana")?.take(10) ?: continue
            val existing = c.dao.check(habit.id, d)
            when {
                existing == null -> {
                    c.dao.insertCheck(HabitCheck(habit.id, d, notionId = nid, updatedAt = c.stamp()))
                    c.pulled++
                }
                existing.notionId == null -> c.dao.setCheckNotion(habit.id, d, nid, c.stamp())
                existing.notionId != nid -> archive(c, nid) // takroriy belgi
            }
        }
    }

    // ---------------- Ish yo'li (taksi) va skrinshotlar ----------------

    /** Rasmni kichraytirib (eng uzun tomoni 1600px, JPEG 80%) baytlarga aylantiradi */
    internal fun compress(path: String): ByteArray? = try {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(path, o)
        var sample = 1
        while (o.outWidth / sample > 1600 * 2 || o.outHeight / sample > 1600 * 2) sample *= 2
        var bmp = android.graphics.BitmapFactory.decodeFile(path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
        if (bmp != null) {
            val longest = maxOf(bmp.width, bmp.height)
            if (longest > 1600) {
                val k = 1600.0 / longest
                bmp = android.graphics.Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt(), (bmp.height * k).toInt(), true)
            }
            val out = java.io.ByteArrayOutputStream()
            bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
            out.toByteArray()
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }

    /** Notion File Upload: yaratish → yuborish (multipart) → id */
    private fun upload(c: Ctx, name: String, bytes: ByteArray): String = uploadBytes(c.token, name, "image/jpeg", bytes)

    internal fun uploadBytes(token: String, name: String, mime: String, bytes: ByteArray): String {
        val created = NotionSync.call(
            token, "POST", "/file_uploads",
            JSONObject().put("filename", name).put("content_type", mime),
        )
        val id = created.getString("id")
        val boundary = "kotib" + System.currentTimeMillis()
        val conn = java.net.URL("https://api.notion.com/v1/file_uploads/$id/send").openConnection() as java.net.HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.doOutput = true
        conn.setRequestProperty("Authorization", "Bearer $token")
        conn.setRequestProperty("Notion-Version", "2022-06-28")
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        conn.outputStream.use { os ->
            os.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\nContent-Type: $mime\r\n\r\n".toByteArray())
            os.write(bytes)
            os.write("\r\n--$boundary--\r\n".toByteArray())
        }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) throw IOException("Notion fayl $code: " + (try { JSONObject(text).optString("message", text) } catch (_: Exception) { text }))
        return id
    }

    private fun tripProps(t: WorkTrip) = prop()
        .put("Nomi", title("Taksi" + (if (t.route.isNotBlank()) " — " + t.route else "")))
        .put("Sana", date(isoTime(t.timestamp)))
        .put("Summa", num(t.amount))
        .put("Marshrut", rich(t.route))
        .put("Izoh", rich(t.note))
        .put("Kompensatsiya", check(t.compensated))
        .put("O'chirilgan", check(false))

    private suspend fun pushTrips(c: Ctx, db: String) {
        for (t in c.dao.dirtyTrips(c.lastSync)) {
            val props = tripProps(t)
            if (t.images != t.imagesSynced || t.notionId == null) {
                val files = org.json.JSONArray()
                t.imageList().forEachIndexed { i, path ->
                    val bytes = compress(path) ?: return@forEachIndexed
                    val name = "taksi_" + java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", java.util.Locale.US).format(java.util.Date(t.timestamp)) + "_" + (i + 1) + ".jpg"
                    val uid = upload(c, name, bytes)
                    files.put(JSONObject().put("type", "file_upload").put("name", name).put("file_upload", JSONObject().put("id", uid)))
                }
                props.put("Rasmlar", JSONObject().put("files", files))
            }
            val nid = upsertPage(c, db, t.notionId, props)
            c.dao.setTripNotion(t.id, nid, t.images, c.stamp())
            c.pushed++
        }
    }

    /** Kompyuterdan faqat "kompensatsiya olindi" belgisi keladi */
    private suspend fun pullTrips(c: Ctx, db: String, since: Long?) {
        for (pg in query(c, db, since)) {
            val local = c.dao.tripByNotion(pg.nid()) ?: continue
            if (local.updatedAt > c.lastSync && pg.edited() <= local.updatedAt) continue
            val comp = pg.bool("Kompensatsiya")
            if (comp != local.compensated) {
                c.dao.setTripCompensatedRemote(local.id, comp, if (comp) System.currentTimeMillis() else null, c.stamp())
                c.pulled++
            }
        }
    }
}
