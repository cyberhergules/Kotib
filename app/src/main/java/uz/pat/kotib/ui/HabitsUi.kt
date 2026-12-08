package uz.pat.kotib.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uz.pat.kotib.data.Habit
import uz.pat.kotib.tasks.HabitOps
import uz.pat.kotib.util.T
import java.time.LocalDate

val HabitGreen = Color(0xFF12A06A)
private val MissRed = Color(0xFFE5484D)

/**
 * Har kungi odat qatori.
 * done — shu kuni qilingan; missed — o'tgan kun, qilinmagan; enabled — belgilash mumkinmi (kelajak kunlar — yo'q).
 */
@Composable
fun HabitRow(
    h: Habit,
    done: Boolean,
    missed: Boolean,
    enabled: Boolean,
    meta: String?,
    onToggle: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(end = 12.dp).alpha(if (enabled) 1f else 0.55f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clickable(enabled = enabled) { onToggle() },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(22.dp)
                    .background(if (done) HabitGreen else Color.Transparent, RoundedCornerShape(7.dp))
                    .border(2.dp, if (done) HabitGreen else if (missed) MissRed else MaterialTheme.colorScheme.outline, RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    done -> Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    missed -> Text("✕", color = MissRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                h.title,
                fontSize = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                listOfNotNull("↻ " + HabitOps.repeatLabel(h.repeat), h.time, meta, if (missed) "qilinmagan" else null).joinToString(" · "),
                fontSize = 12.sp,
                color = if (missed) MissRed else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Har kungi vazifani tahrirlash: nomi, har kuni / ish kunlari, eslatma vaqti, statistika */
@Composable
fun HabitEditDialog(
    habit: Habit,
    stats: String?,
    onDismiss: () -> Unit,
    onSave: (Habit) -> Unit,
    onDelete: () -> Unit,
) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf(habit.title) }
    var repeat by remember { mutableStateOf(habit.repeat) }
    var time by remember { mutableStateOf(habit.time) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (habit.id == 0L) "Har kungi vazifa" else "↻ Har kuni") },
        text = {
            Column {
                OutlinedTextField(title, { title = it }, label = { Text("Nima qilish kerak?") }, modifier = Modifier.fillMaxWidth())
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Pill("↻ Har kuni", repeat == "DAILY") { repeat = "DAILY" }
                    Pill("Faqat ish kunlari", repeat == "WORKDAYS") { repeat = "WORKDAYS" }
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(time?.let { "⏰ $it" } ?: "⏰ Eslatma vaqti", time != null) {
                        val cur = time?.split(":")
                        TimePickerDialog(ctx, { _, hh, mm -> time = T.hm(hh, mm) }, cur?.getOrNull(0)?.toIntOrNull() ?: 19, cur?.getOrNull(1)?.toIntOrNull() ?: 0, true).show()
                    }
                    if (time != null) Pill("Eslatmasiz", false) { time = null }
                }
                if (stats != null) {
                    Text(stats, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                }
                Text(
                    "Har kuni ro'yxatda turadi. Qildingizmi-yo'qmi — har kuni alohida belgilanadi, kalendarda ko'rinadi.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                onSave(
                    habit.copy(
                        title = title.trim(),
                        repeat = repeat,
                        time = time,
                        startDate = if (habit.id == 0L) LocalDate.now().toString() else habit.startDate,
                    ),
                )
            }) { Text("Saqlash") }
        },
        dismissButton = {
            Row {
                if (habit.id != 0L) TextButton(onClick = onDelete) { Text("O'chirish", color = ExpenseRed) }
                TextButton(onClick = onDismiss) { Text("Bekor") }
            }
        },
    )
}
