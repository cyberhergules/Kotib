package uz.pat.kotib.sms

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Expense
import uz.pat.kotib.ui.CategoryGrid
import uz.pat.kotib.ui.KotibTheme
import uz.pat.kotib.util.Notifier
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.util.som

/** Bildirishnomadan ochiladigan kichik oyna: harajat uchun kategoriya tanlash */
class CategoryPickerActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_ID = "expense_id"
        fun intent(ctx: Context, expenseId: Long): Intent =
            Intent(ctx, CategoryPickerActivity::class.java)
                .putExtra(EXTRA_ID, expenseId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (id <= 0) {
            finish()
            return
        }
        Notifier.cancel(this, Notifier.expenseNotifId(id))
        setContent { KotibTheme { Picker(id) { finish() } } }
    }

    @androidx.compose.runtime.Composable
    private fun Picker(id: Long, close: () -> Unit) {
        val dao = remember { AppDb.get(applicationContext).dao() }
        val prefs = remember { Prefs(applicationContext) }
        val categories by dao.categories().collectAsState(initial = emptyList())
        var expense by remember { mutableStateOf<Expense?>(null) }
        var keep by remember { mutableStateOf(true) }
        val scope = rememberCoroutineScope()

        LaunchedEffect(id) {
            expense = withContext(Dispatchers.IO) { dao.expense(id) }
            if (expense == null) close()
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x66000000))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            ) {
                Column(Modifier.padding(18.dp)) {
                    val e = expense
                    if (e != null) {
                        Text("➖ " + e.amount.som(), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "${e.merchant} · ${prefs.cardLabel(e.card)} · ${T.dayTitle(T.toDate(e.timestamp))} ${T.time(e.timestamp)}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("Kategoriyani tanlang", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        CategoryGrid(categories, e?.category) { c ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    ExpenseRecorder.assignCategory(applicationContext, id, c.name, keep)
                                }
                                close()
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Checkbox(checked = keep, onCheckedChange = { keep = it })
                        Text(
                            "Shu do'konni eslab qol (keyingi safar o'zi tanlanadi)",
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TextButton(onClick = close, modifier = Modifier.align(Alignment.End)) { Text("Keyinroq") }
                }
            }
        }
    }
}
