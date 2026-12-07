package uz.pat.kotib.ui

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uz.pat.kotib.util.Notifier
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

private data class Interest(val name: String, val emoji: String, val query: String, val mapQuery: String, val ideas: String)

private val INTERESTS = listOf(
    Interest("Kino", "🎬", "kinoteatr afisha", "kinoteatr", "Yangi premyeralar va kinoteatr seanslarini ko'ring. Kechki seanslar uchun chiptani oldindan oling."),
    Interest("Ko'rgazma va shourum", "🖼", "ko'rgazma shourum", "ko'rgazma zali", "Avto, mebel va texnika shourumlari, san'at ko'rgazmalari — yangi g'oyalar uchun yaxshi joy."),
    Interest("Konsert va teatr", "🎭", "konsert teatr afisha", "teatr", "Dam olish kunlari uchun konsert yoki spektakl tanlang."),
    Interest("Texnologiya va biznes forumlari", "💡", "IT forum konferensiya meetup", "IT park", "IT meetup, startap va biznes forumlari — yangi tanishlar va bilim."),
    Interest("Sport va faol dam olish", "⚽", "sport tadbirlari", "sport majmuasi", "Futbol, yugurish, basseyn yoki tog'ga sayohat."),
    Interest("Kafe va yangi joylar", "☕", "yangi kafe restoran", "kafe", "Yangi ochilgan kafe yoki restoranni sinab ko'ring."),
    Interest("Game club", "🎮", "game club kiberklub", "game club", "Do'stlar bilan turnir — lekin vaqt va byudjetni oldindan belgilang."),
)

@Composable
fun RecsScreen() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var city by remember { mutableStateOf(prefs.city) }
    var selected by remember { mutableStateOf(prefs.interests) }

    val today = LocalDate.now()
    val sat = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
    val sun = sat.plusDays(1)
    val weekend = "${sat.dayOfMonth}–${sun.dayOfMonth} ${T.months[sun.monthValue - 1].lowercase()}"

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle("Dam olish tavsiyalari", "Shanba–yakshanba: $weekend")
        OutlinedTextField(
            value = city,
            onValueChange = {
                city = it
                prefs.city = it
            },
            label = { Text("Shahar") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        SectionTitle("Qiziqishlaringiz")
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            INTERESTS.forEach { i ->
                Pill("${i.emoji} ${i.name}", i.name in selected) {
                    selected = if (i.name in selected) selected - i.name else selected + i.name
                    prefs.interests = selected
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        val list = INTERESTS.filter { it.name in selected }
        if (list.isEmpty()) {
            Text("Yuqoridan qiziqishlarni tanlang.", modifier = Modifier.padding(16.dp))
        }
        list.forEach { i ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text("${i.emoji} ${i.name}", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(i.ideas, modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            openUrl(ctx, "https://www.google.com/search?q=" + Uri.encode("$city ${i.query} $weekend"))
                        }) { Text("🔎 Afisha") }
                        OutlinedButton(onClick = {
                            openUrl(ctx, "geo:0,0?q=" + Uri.encode("${i.mapQuery} $city"))
                        }) { Text("🗺 Xaritada") }
                    }
                }
            }
        }
        Text(
            "Har juma kechqurun dam olish kunlari uchun eslatma keladi. Keyingi versiyada aniq afishani avtomatik yig'ib beradigan qilamiz.",
            modifier = Modifier.padding(16.dp),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
    }
}

private fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        if (url.startsWith("geo:")) {
            val q = url.substringAfter("q=")
            openUrl(ctx, "https://www.google.com/maps/search/$q")
        }
    }
}

/** Har juma 18:00 da dam olish eslatmasi */
object RecScheduler {
    fun schedule(ctx: Context) {
        val now = ZonedDateTime.now()
        var t = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)).withHour(18).withMinute(0).withSecond(0).withNano(0)
        if (!t.isAfter(now)) t = t.plusWeeks(1)
        val pi = PendingIntent.getBroadcast(
            ctx, 77, Intent(ctx, RecReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        ctx.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.toInstant().toEpochMilli(), pi)
    }
}

class RecReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifier.weekendRecs(context)
        RecScheduler.schedule(context)
    }
}
