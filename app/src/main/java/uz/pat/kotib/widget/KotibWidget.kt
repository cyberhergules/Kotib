package uz.pat.kotib.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import uz.pat.kotib.MainActivity
import uz.pat.kotib.R
import uz.pat.kotib.alarm.AlarmScheduler
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.util.T
import uz.pat.kotib.util.som

/** Bosh ekran vidjeti: bugungi/oylik harajat, keyingi budilnik, "+ Harajat" tugmasi */
class KotibWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        refresh(context) { pending.finish() }
    }

    companion object {
        fun refresh(ctx: Context, onDone: (() -> Unit)? = null) {
            val app = ctx.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val mgr = AppWidgetManager.getInstance(app)
                    val ids = mgr.getAppWidgetIds(ComponentName(app, KotibWidget::class.java))
                    if (ids.isEmpty()) return@launch
                    val dao = AppDb.get(app).dao()
                    val today = dao.sumExpenses(T.dayStart(), T.dayEnd())
                    val month = dao.sumExpenses(T.monthStart(), T.monthEnd())
                    val dueTasks = dao.dueTaskCount(java.time.LocalDate.now().toString())
                    val alarm = AlarmScheduler.nextAlarmText(app)

                    val v = RemoteViews(app.packageName, R.layout.widget_kotib)
                    v.setTextViewText(R.id.w_today, today.som())
                    v.setTextViewText(R.id.w_month, month.som())
                    v.setTextViewText(R.id.w_alarm, "⏰ " + (alarm ?: "—"))
                    v.setTextViewText(R.id.w_uncat, if (dueTasks > 0) "✓ $dueTasks ta vazifa bugun" else "Bugun vazifa yo'q")

                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    val add = Intent(app, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_ADD_EXPENSE)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    val open = Intent(app, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_MONEY)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    v.setOnClickPendingIntent(R.id.w_add, PendingIntent.getActivity(app, 901, add, flags))
                    v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(app, 902, open, flags))
                    mgr.updateAppWidget(ids, v)
                } catch (_: Exception) {
                } finally {
                    onDone?.invoke()
                }
            }
        }
    }
}
