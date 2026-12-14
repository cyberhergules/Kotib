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
        // Harajat, qarz, qo'shimcha ish yoki odat o'zgarsa — kompyuterga yuborish (bir necha soniyadan keyin)
        val app = this
        Thread {
            AppDb.get(app).invalidationTracker.addObserver(
                object : androidx.room.InvalidationTracker.Observer(arrayOf("expenses", "debts", "work_days", "habits", "habit_checks")) {
                    override fun onInvalidated(tables: Set<String>) {
                        uz.pat.kotib.sync.NotionSync.schedule(app)
                    }
                },
            )
        }.start()
    }
}

object Startup {
    /** Budilniklar, joy eslatmalari, haftalik tavsiya va limit xizmatini qayta tiklaydi */
    fun run(ctx: Context, onDone: (() -> Unit)? = null) {
        val app = ctx.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // v0.8: eski avtomatik harajatlar va eslab qolingan qoidalarni bir marta tozalash
                val prefs = uz.pat.kotib.util.Prefs(app)
                if (prefs.once("reset_expenses_v08")) {
                    val dao = AppDb.get(app).dao()
                    dao.deleteAutoExpensesBefore(uz.pat.kotib.util.T.dayStart())
                    dao.clearRules()
                    uz.pat.kotib.widget.KotibWidget.refresh(app)
                }
                uz.pat.kotib.sync.NotionSync.schedulePeriodic(app)
                uz.pat.kotib.sync.NotionSync.schedule(app)
                AlarmScheduler.scheduleAll(app)
                GeoManager.registerAll(app)
                RecScheduler.schedule(app)
                uz.pat.kotib.tasks.HabitOps.convertRoutineTasks(app)
                TaskReminders.scheduleAll(app)
                uz.pat.kotib.tasks.HabitReminders.scheduleAll(app)
                uz.pat.kotib.util.Payday.schedule(app)
                uz.pat.kotib.voice.VoiceInbox.schedule(app)
                uz.pat.kotib.places.LocationLog.schedule(app)
                if (AppDb.get(app).dao().limitsNow().isNotEmpty() || uz.pat.kotib.limits.Focus.active(prefs)) UsageCalc.start(app)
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
