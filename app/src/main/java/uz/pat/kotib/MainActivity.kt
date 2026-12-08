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
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
        private val SUB = setOf(SCREEN_ALARMS, SCREEN_LIMITS, SCREEN_RECS, SCREEN_SETTINGS, SCREEN_PLACES)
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
        Scaffold(
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                    val current = if (screen in SUB) SCREEN_MORE else screen
                    TABS.forEach { (id, icon, label) ->
                        NavigationBarItem(
                            selected = current == id,
                            onClick = { screen = id },
                            icon = { Icon(icon, contentDescription = null) },
                            label = { Text(label, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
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
    }
}
