package uz.pat.kotib.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import uz.pat.kotib.ui.KotibTheme
import uz.pat.kotib.util.T

/** Budilnik chalinayotganda ekranga chiqadigan oyna */
class AlarmRingActivity : ComponentActivity() {
    companion object {
        const val ACTION_CLOSE = "uz.pat.kotib.ALARM_CLOSE"
    }

    private var label by mutableStateOf("")

    private val closer = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        ContextCompat.registerReceiver(this, closer, IntentFilter(ACTION_CLOSE), ContextCompat.RECEIVER_NOT_EXPORTED)
        label = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL).orEmpty()

        setContent {
            KotibTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("⏰", fontSize = 64.sp)
                        Text(T.time(System.currentTimeMillis()), fontSize = 64.sp, fontWeight = FontWeight.Bold)
                        Text(label.ifBlank { "Uyg'onish vaqti!" }, fontSize = 22.sp)
                        Spacer(Modifier.height(48.dp))
                        Button(
                            onClick = { send(AlarmService.ACTION_STOP) },
                            modifier = Modifier.fillMaxWidth().height(64.dp),
                        ) { Text("To'xtatish", fontSize = 20.sp) }
                        Spacer(Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = { send(AlarmService.ACTION_SNOOZE) },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                        ) { Text("5 daqiqa keyin", fontSize = 18.sp) }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(AlarmScheduler.EXTRA_LABEL)?.let { label = it }
    }

    override fun onResume() {
        super.onResume()
        // Budilnik allaqachon to'xtagan bo'lsa (masalan bildirishnomadan) — eski oynani yopamiz
        if (!AlarmService.isRinging) finish()
    }

    /** Ovoz tugmalari ham to'xtatadi — qorong'ida ekrandan tugma qidirish shart emas */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            send(AlarmService.ACTION_STOP)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun send(action: String) {
        startService(Intent(this, AlarmService::class.java).setAction(action))
        finish()
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(closer)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
