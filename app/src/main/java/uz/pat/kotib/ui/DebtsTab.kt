package uz.pat.kotib.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Debt
import uz.pat.kotib.data.DebtKind
import uz.pat.kotib.data.signed
import uz.pat.kotib.util.T
import uz.pat.kotib.util.som
import kotlin.math.abs

private data class PersonBalance(val name: String, val balance: Long, val items: List<Debt>)

@Composable
fun DebtsTab() {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val scope = rememberCoroutineScope()
    val debts by remember { dao.debts() }.collectAsState(initial = emptyList())

    val people = debts
        .groupBy { it.person.trim().lowercase() }
        .map { (_, list) -> PersonBalance(list.first().person.trim(), list.sumOf { it.signed() }, list) }
        .sortedByDescending { abs(it.balance) }
    val owedToMe = people.filter { it.balance > 0 }.sumOf { it.balance }
    val iOwe = people.filter { it.balance < 0 }.sumOf { -it.balance }
    val open = people.filter { it.balance != 0L }
    val closed = people.filter { it.balance == 0L }

    var adding by remember { mutableStateOf<Pair<String, String>?>(null) } // (ism, kind)
    var viewing by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Menga qarzdor", owedToMe.som(), Modifier.weight(1f))
                    StatCard("Men qarzdorman", iOwe.som(), Modifier.weight(1f))
                }
            }
            if (people.isEmpty()) {
                item {
                    Text(
                        "Hali qarz yozuvi yo'q. \"+ Qarz\" tugmasi bilan kimga qarz berganingiz yoki kimdan olganingizni yozing.",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (open.isNotEmpty()) item { SectionTitle("Ochiq qarzlar") }
            items(open, key = { "o" + it.name.lowercase() }) { p ->
                ListRow(
                    title = p.name,
                    sub = if (p.balance > 0) "Sizga qarzdor" else "Siz qarzdorsiz",
                    leading = if (p.balance > 0) "🟢" else "🔴",
                    trailing = abs(p.balance).som(),
                    trailingColor = if (p.balance > 0) IncomeGreen else ExpenseRed,
                    onClick = { viewing = p.name },
                )
                HorizontalDivider()
            }
            if (closed.isNotEmpty()) item { SectionTitle("Yopilgan") }
            items(closed, key = { "c" + it.name.lowercase() }) { p ->
                ListRow(title = p.name, sub = "Hisob-kitob qilingan", leading = "✅", onClick = { viewing = p.name })
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
        ExtendedFloatingActionButton(
            onClick = { adding = "" to DebtKind.LENT },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Text("+ Qarz") }
    }

    viewing?.let { name ->
        val p = people.firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (p == null) {
            viewing = null
        } else {
            AlertDialog(
                onDismissRequest = { viewing = null },
                title = {
                    Column {
                        Text(p.name)
                        Text(
                            when {
                                p.balance > 0 -> "Sizga qarzdor: ${p.balance.som()}"
                                p.balance < 0 -> "Siz qarzdorsiz: ${(-p.balance).som()}"
                                else -> "Hisob-kitob qilingan"
                            },
                            fontSize = 15.sp,
                            color = if (p.balance >= 0) IncomeGreen else ExpenseRed,
                        )
                    }
                },
                text = {
                    Column {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(DebtKind.GOT_BACK, DebtKind.PAID_BACK, DebtKind.LENT, DebtKind.BORROWED).forEach { k ->
                                OutlinedButton(onClick = {
                                    viewing = null
                                    adding = p.name to k
                                }) { Text(DebtKind.title(k), fontSize = 12.sp) }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Tarix", fontWeight = FontWeight.SemiBold)
                        Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                            p.items.forEach { d ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                        Text(DebtKind.title(d.kind) + " · " + d.amount.som(), fontWeight = FontWeight.Medium)
                                        Text(
                                            listOf(T.dayTitle(T.toDate(d.timestamp)), d.note).filter { it.isNotBlank() }.joinToString(" · "),
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    TextButton(onClick = {
                                        scope.launch { withContext(Dispatchers.IO) { dao.deleteDebt(d) } }
                                    }) { Text("✕", color = ExpenseRed) }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { viewing = null }) { Text("Yopish") } },
            )
        }
    }

    adding?.let { (preName, preKind) ->
        DebtDialog(
            initialName = preName,
            initialKind = preKind,
            knownNames = people.map { it.name },
            onDismiss = { adding = null },
            onSave = { d ->
                adding = null
                scope.launch { withContext(Dispatchers.IO) { dao.insertDebt(d) } }
            },
        )
    }
}

@Composable
private fun DebtDialog(
    initialName: String,
    initialKind: String,
    knownNames: List<String>,
    onDismiss: () -> Unit,
    onSave: (Debt) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var kind by remember { mutableStateOf(initialKind) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val suggestions = knownNames.filter { name.isNotBlank() && it.contains(name, ignoreCase = true) && !it.equals(name, true) }.take(4)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Qarz yozuvi") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(DebtKind.LENT, DebtKind.BORROWED, DebtKind.GOT_BACK, DebtKind.PAID_BACK).forEach { k ->
                        Pill(DebtKind.title(k), kind == k) { kind = k }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(name, { name = it }, label = { Text("Ism") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (suggestions.isNotEmpty()) {
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        suggestions.forEach { s -> Pill(s, false) { name = s } }
                    }
                }
                OutlinedTextField(
                    amount,
                    { v -> amount = v.filter { it.isDigit() }.take(12) },
                    label = { Text("Summa (so'm)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(note, { note = it }, label = { Text("Izoh (ixtiyoriy)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && (amount.toLongOrNull() ?: 0L) > 0,
                onClick = {
                    val a = amount.toLongOrNull() ?: return@TextButton
                    onSave(Debt(person = name.trim(), amount = a, kind = kind, note = note.trim()))
                },
            ) { Text("Saqlash") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Bekor") } },
    )
}
