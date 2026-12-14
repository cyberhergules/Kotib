package uz.pat.kotib.util

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * O'z Telegram botingiz orqali xabar, PDF va skrinshotlar yuborish.
 * Kalit (token) faqat telefonda saqlanadi. Bot sizga faqat siz /start bosgan chatga yozadi.
 */
object Telegram {

    private fun url(token: String, method: String) = URL("https://api.telegram.org/bot$token/$method")

    private fun read(c: HttpURLConnection): JSONObject {
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        val j = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
        if (!j.optBoolean("ok")) throw IOException(j.optString("description").ifBlank { "Telegram $code" })
        return j
    }

    private fun get(token: String, method: String, query: String = ""): JSONObject {
        val c = URL(url(token, method).toString() + (if (query.isNotEmpty()) "?$query" else "")).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        return read(c)
    }

    /** Bot nomi (@siz), kalit to'g'ri bo'lsa */
    fun botName(token: String): String = get(token, "getMe").getJSONObject("result").optString("username")

    /** Botga /start yozgan shaxsiy chat (oxirgisi) */
    fun findChat(token: String): Long? {
        val arr = get(token, "getUpdates", "limit=50").optJSONArray("result") ?: return null
        for (i in arr.length() - 1 downTo 0) {
            val chat = arr.optJSONObject(i)?.optJSONObject("message")?.optJSONObject("chat") ?: continue
            if (chat.optString("type") == "private") return chat.optLong("id")
        }
        return null
    }

    data class Loc(val name: String, val lat: Double, val lng: Double)

    /**
     * Botga forward qilingan lokatsiyalar (obyektlar). Nomi: joy nomi (venue), javob berilgan xabar
     * yoki yonidagi matnli xabar (2 daqiqa ichida). Qaytaradi: lokatsiyalar va keyingi offset.
     */
    fun locations(token: String, offset: Long): Pair<List<Loc>, Long> {
        val msgs = ArrayList<JSONObject>()
        var next = offset
        while (true) {
            val arr = get(token, "getUpdates", "offset=$next&limit=100").optJSONArray("result") ?: break
            if (arr.length() == 0) break
            for (i in 0 until arr.length()) {
                val u = arr.getJSONObject(i)
                next = maxOf(next, u.optLong("update_id") + 1)
                u.optJSONObject("message")?.let { msgs += it }
            }
            if (arr.length() < 100) break
        }
        // Asl yuborilgan vaqt (forward qilinganida — asl xabar vaqti)
        fun time(m: JSONObject): Long =
            m.optJSONObject("forward_origin")?.optLong("date")?.takeIf { it > 0 }
                ?: m.optLong("forward_date").takeIf { it > 0 } ?: m.optLong("date")
        val texts = msgs.filter { it.optString("text").isNotBlank() && !it.optString("text").startsWith("/") }
        val out = ArrayList<Loc>()
        for (m in msgs) {
            val venue = m.optJSONObject("venue")
            val loc = venue?.optJSONObject("location") ?: m.optJSONObject("location") ?: continue
            val t = time(m)
            val name = venue?.optString("title")?.takeIf { it.isNotBlank() }
                ?: m.optJSONObject("reply_to_message")?.optString("text")?.takeIf { it.isNotBlank() }
                ?: texts.minByOrNull { kotlin.math.abs(time(it) - t) }?.takeIf { kotlin.math.abs(time(it) - t) <= 120 }?.optString("text")
                ?: ""
            out += Loc(name.lines().first().trim().take(60), loc.optDouble("latitude"), loc.optDouble("longitude"))
        }
        return out to next
    }

    fun sendText(token: String, chat: Long, text: String) {
        // Telegram bitta xabarga 4096 belgi; uzun hisobotni bo'lib yuboramiz
        text.chunked(4000).forEach { part ->
            val body = "chat_id=$chat&text=" + URLEncoder.encode(part, "UTF-8")
            val c = url(token, "sendMessage").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(body.toByteArray()) }
            read(c)
        }
    }

    fun sendDocument(token: String, chat: Long, file: File, caption: String = "") {
        multipart(
            token, "sendDocument",
            fields = mapOf("chat_id" to chat.toString(), "caption" to caption.take(1000)),
            files = listOf(Part("document", file.name, "application/pdf", file.readBytes())),
        )
    }

    data class Photo(val bytes: ByteArray, val caption: String)

    /** Rasmlar 10 tadan albom qilib yuboriladi, har birining ostida izoh */
    fun sendPhotos(token: String, chat: Long, photos: List<Photo>) {
        photos.chunked(10).forEach { group ->
            if (group.size == 1) {
                val p = group[0]
                multipart(
                    token, "sendPhoto",
                    fields = mapOf("chat_id" to chat.toString(), "caption" to p.caption.take(1000)),
                    files = listOf(Part("photo", "rasm.jpg", "image/jpeg", p.bytes)),
                )
            } else {
                val media = JSONArray()
                val parts = group.mapIndexed { i, p ->
                    media.put(JSONObject().put("type", "photo").put("media", "attach://f$i").put("caption", p.caption.take(1000)))
                    Part("f$i", "rasm$i.jpg", "image/jpeg", p.bytes)
                }
                multipart(token, "sendMediaGroup", fields = mapOf("chat_id" to chat.toString(), "media" to media.toString()), files = parts)
            }
        }
    }

    private class Part(val name: String, val filename: String, val mime: String, val bytes: ByteArray)

    private fun multipart(token: String, method: String, fields: Map<String, String>, files: List<Part>) {
        val boundary = "kotib" + System.currentTimeMillis()
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(Charsets.UTF_8))
        for ((k, v) in fields) {
            if (v.isEmpty()) continue
            w("--$boundary\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n")
        }
        for (f in files) {
            w("--$boundary\r\nContent-Disposition: form-data; name=\"${f.name}\"; filename=\"${f.filename}\"\r\nContent-Type: ${f.mime}\r\n\r\n")
            out.write(f.bytes)
            w("\r\n")
        }
        w("--$boundary--\r\n")
        val body = out.toByteArray()
        val c = url(token, method).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 20_000
        c.readTimeout = 120_000
        c.setFixedLengthStreamingMode(body.size)
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        c.outputStream.use { it.write(body) }
        read(c)
    }
}
