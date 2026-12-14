package uz.pat.kotib

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import uz.pat.kotib.ui.AppBackground
import uz.pat.kotib.ui.hasBackground
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uz.pat.kotib.ui.AlarmsScreen
import uz.pat.kotib.ui.CalendarScreen
import uz.pat.kotib.ui.HomeScreen
import uz.pat.kotib.ui.KotibTheme
import uz.pat.kotib.ui.LimitsScreen
import uz.pat.kotib.ui.MoneyScreen
import uz.pat.kotib.ui.MoreScreen
import uz.pat.kotib.ui.PlacesScreen
import uz.pat.kotib.ui.RecsScreen
import uz.pat.kotib.ui.SettingsScreen
import uz.pat.kotib.ui.TasksScreen
import uz.pat.kotib.ui.isDarkActive

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val EXTRA_ACTION = "action"
        const val ACTION_ADD_EXPENSE = "add_expense"

        const val SCREEN_HOME = "home"
        const val SCREEN_TASKS = "tasks"
        const val SCREEN_MONEY = "money"
        const val SCREEN_CAL = "calendar"
        const val SCREEN_PLACES = "places"
        const val SCREEN_MAP = "map"
        const val SCREEN_MORE = "more"
        const val SCREEN_ALARMS = "alarms"
        const val SCREEN_LIMITS = "limits"
        const val SCREEN_RECS = "recs"
        const val SCREEN_SETTINGS = "settings"

        private val TABS = listOf(
            Triple(SCREEN_HOME, Icons.Outlined.Home, "Bosh"),
            Triple(SCREEN_TASKS, Icons.Outlined.CheckCircle, "Vazifalar"),
            Triple(SCREEN_CAL, Icons.Outlined.DateRange, "Kalendar"),
            Triple(SCREEN_MONEY, Icons.Outlined.ShoppingCart, "Pul"),
            Triple(SCREEN_MORE, Icons.Outlined.Menu, "Yana"),
        )
        private val SUB = setOf(SCREEN_ALARMS, SCREEN_LIMITS, SCREEN_RECS, SCREEN_SETTINGS, SCREEN_PLACES, SCREEN_MAP)
    }

    private var screen by mutableStateOf(SCREEN_HOME)
    private var addExpenseRequest by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent { KotibTheme { App() } }
        // Bir marta: tezkor sozlamalarga "Kotib" plitkasini qo'shishni taklif qilish
        if (android.os.Build.VERSION.SDK_INT >= 33 && uz.pat.kotib.util.Prefs(this).once("ask_tile_v09")) {
            window.decorView.postDelayed({ uz.pat.kotib.quick.KotibTileService.requestAdd(this) }, 1200)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i == null) return
        i.getStringExtra(EXTRA_SCREEN)?.let { screen = it }
        if (i.getStringExtra(EXTRA_ACTION) == ACTION_ADD_EXPENSE) {
            screen = SCREEN_MONEY
            addExpenseRequest = true
        }
    }

    @Composable
    private fun App() {
        val dark = isDarkActive()
        LaunchedEffect(dark) {
            val style = if (dark) {
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            }
            enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        }
        val nav: (String) -> Unit = { screen = it }
        BackHandler(enabled = screen != SCREEN_HOME) {
            screen = if (screen in SUB) SCREEN_MORE else SCREEN_HOME
        }
        val current = if (screen in SUB) SCREEN_MORE else screen
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            AppBackground()
            // Shaffof fonda matn rangi o'zi aniqlanmaydi (qora bo'lib qoladi) — tungi rejimda oq bo'lishi uchun aniq beramiz
            Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) { padding ->
                // pastdagi suzuvchi panel uchun joy
                Box(Modifier.fillMaxSize().padding(padding).padding(bottom = 78.dp)) {
                    Column(Modifier.fillMaxSize()) {
                        if (screen in SUB) {
                            TextButton(onClick = { screen = SCREEN_MORE }, modifier = Modifier.padding(start = 4.dp)) {
                                Text("← Orqaga", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        when (screen) {
                            SCREEN_HOME -> HomeScreen(nav)
                            SCREEN_TASKS -> TasksScreen()
                            SCREEN_MONEY -> MoneyScreen(
                                addRequest = addExpenseRequest,
                                onAddHandled = { addExpenseRequest = false },
                            )
                            SCREEN_CAL -> CalendarScreen()
                            SCREEN_PLACES -> PlacesScreen(nav)
                            SCREEN_MAP -> uz.pat.kotib.ui.MapScreen()
                            SCREEN_MORE -> MoreScreen(nav)
                            SCREEN_ALARMS -> AlarmsScreen()
                            SCREEN_LIMITS -> LimitsScreen(nav)
                            SCREEN_RECS -> RecsScreen()
                            SCREEN_SETTINGS -> SettingsScreen()
                            else -> HomeScreen(nav)
                        }
                    }
                }
            }
            FloatingTabBar(current, { screen = it }, Modifier.align(Alignment.BottomCenter))
        }
    }

    /** Telegram (iOS uslubi) kabi suzuvchi, oval pastki panel */
    @Composable
    private fun FloatingTabBar(current: String, onSelect: (String) -> Unit, modifier: Modifier) {
        val dark = isDarkActive()
        Surface(
            modifier = modifier
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .fillMaxWidth()
                .height(64.dp),
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (dark || hasBackground()) 0.88f else 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 12.dp,
        ) {
            Row(Modifier.fillMaxSize().padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
                TABS.forEach { (id, icon, label) ->
                    val sel = current == id
                    val bg by animateColorAsState(if (sel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, label = "tab")
                    val fg = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(bg)
                            .clickable { onSelect(id) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
                        Text(label, fontSize = 10.5.sp, color = fg, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                    }
                }
            }
        }
    }
}
