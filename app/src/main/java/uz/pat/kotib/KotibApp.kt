package uz.pat.kotib

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import uz.pat.kotib.alarm.AlarmScheduler
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.limits.UsageCalc
import uz.pat.kotib.places.GeoManager
import uz.pat.kotib.tasks.TaskReminders
import uz.pat.kotib.ui.RecScheduler
import uz.pat.kotib.util.Notifier

class KotibApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        Startup.run(this)
    }
}

object Startup {
    /** Budilniklar, joy eslatmalari, haftalik tavsiya va limit xizmatini qayta tiklaydi */
    fun run(ctx: Context, onDone: (() -> Unit)? = null) {
        val app = ctx.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AlarmScheduler.scheduleAll(app)
                GeoManager.registerAll(app)
                RecScheduler.schedule(app)
                TaskReminders.scheduleAll(app)
                if (AppDb.get(app).dao().limitsNow().isNotEmpty()) UsageCalc.start(app)
            } catch (_: Exception) {
            } finally {
                onDone?.invoke()
            }
        }
    }
}

/** Telefon qayta yoqilganda hammasini tiklaydi */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Startup.run(context) { pending.finish() }
    }
}
