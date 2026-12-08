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
import uz.pat.kotib.quick.QuickAddActivity
import uz.pat.kotib.util.T
import uz.pat.kotib.util.som
import java.time.LocalDate

/**
 * Bosh ekran vidjeti: bugungi/oylik harajat, eng ko'p ishlatiladigan 4 kategoriya tugmasi
 * (bosilsa — darhol summa kiritish), "+" (barcha kategoriyalar), vazifalar va budilnik.
 */
class KotibWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        refresh(context) { pending.finish() }
    }

    companion object {
        private val CHIP_IDS = intArrayOf(R.id.w_c1, R.id.w_c2, R.id.w_c3, R.id.w_c4)
        private val PREFERRED = listOf("Oziq-ovqat", "Yo'l haqqi", "Kafe/restoran", "Game club")
        private val SHORT = mapOf("Kafe/restoran" to "Restoran", "Uy-joy va kommunal" to "Kommunal", "Aloqa va internet" to "Aloqa")
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        fun refresh(ctx: Context, onDone: (() -> Unit)? = null) {
            val app = ctx.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    updateMain(app)
                    KotibMiniWidget.update(app)
                } catch (_: Exception) {
                } finally {
                    onDone?.invoke()
                }
            }
        }

        private suspend fun updateMain(app: Context) {
            val mgr = AppWidgetManager.getInstance(app)
            val ids = mgr.getAppWidgetIds(ComponentName(app, KotibWidget::class.java))
            if (ids.isEmpty()) return
            val dao = AppDb.get(app).dao()
            val todayDate = LocalDate.now()
            val today = dao.sumExpenses(T.dayStart(), T.dayEnd())
            val dueTasks = dao.dueTaskCount(todayDate.toString())
            val alarm = AlarmScheduler.nextAlarmText(app)

            // Doimiy tugmalar: Oziq-ovqat, Yo'l haqqi, Restoran, Game club (o'chirilgan bo'lsa — eng ko'p ishlatilgani)
            val all = dao.categoriesNow()
            val names = all.map { it.name }.toSet()
            val top = PREFERRED.filter { it in names }.toMutableList()
            for (n in dao.topCategories(T.dayStart(todayDate.minusDays(60)), 6) + all.map { it.name }) {
                if (top.size >= 4) break
                if (n !in top) top.add(n)
            }

            val v = RemoteViews(app.packageName, R.layout.widget_kotib)
            v.setTextViewText(
                R.id.w_date,
                "Bugun sarflandi · ${T.weekdaysShort[todayDate.dayOfWeek.value - 1]}, ${todayDate.dayOfMonth} ${T.months[todayDate.monthValue - 1].lowercase()}",
            )
            v.setTextViewText(R.id.w_today, today.som())
            v.setTextViewText(R.id.w_alarm, "⏰ " + (alarm ?: "—"))
            val (hDone, hTotal) = uz.pat.kotib.tasks.HabitOps.todayCounts(app)
            val taskLine = if (dueTasks > 0) "Bugun: $dueTasks ta vazifa" else "Bugun vazifa yo'q"
            v.setTextViewText(R.id.w_tasks, if (hTotal > 0) "$taskLine\n↻ Har kuni: $hDone / $hTotal" else taskLine)

            CHIP_IDS.forEachIndexed { i, id ->
                val name = top.getOrNull(i)
                if (name == null) {
                    v.setViewVisibility(id, android.view.View.INVISIBLE)
                } else {
                    val emoji = all.firstOrNull { it.name == name }?.emoji ?: "📦"
                    v.setViewVisibility(id, android.view.View.VISIBLE)
                    v.setTextViewText(id, "$emoji\n${SHORT[name] ?: name}")
                    v.setOnClickPendingIntent(
                        id,
                        PendingIntent.getActivity(app, 910 + i, QuickAddActivity.intent(app, QuickAddActivity.MODE_EXPENSE, name), FLAGS),
                    )
                }
            }
            v.setOnClickPendingIntent(
                R.id.w_add,
                PendingIntent.getActivity(app, 920, QuickAddActivity.intent(app, QuickAddActivity.MODE_EXPENSE), FLAGS),
            )
            v.setOnClickPendingIntent(
                R.id.w_add_task,
                PendingIntent.getActivity(app, 921, QuickAddActivity.intent(app, QuickAddActivity.MODE_TASK), FLAGS),
            )
            v.setOnClickPendingIntent(R.id.w_tasks, PendingIntent.getActivity(app, 922, screen(app, MainActivity.SCREEN_TASKS), FLAGS))
            v.setOnClickPendingIntent(R.id.w_sums, PendingIntent.getActivity(app, 923, screen(app, MainActivity.SCREEN_MONEY), FLAGS))
            v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(app, 924, screen(app, MainActivity.SCREEN_HOME), FLAGS))
            mgr.updateAppWidget(ids, v)
        }

        fun screen(app: Context, s: String): Intent =
            Intent(app, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SCREEN, s)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}

/** Kichik vidjet: Kotib logosi + "Harajat" va "Vazifa" tugmalari */
class KotibMiniWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        update(context)
    }

    companion object {
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        fun update(ctx: Context) {
            val app = ctx.applicationContext
            val mgr = AppWidgetManager.getInstance(app)
            val ids = mgr.getAppWidgetIds(ComponentName(app, KotibMiniWidget::class.java))
            if (ids.isEmpty()) return
            val v = RemoteViews(app.packageName, R.layout.widget_mini)
            v.setOnClickPendingIntent(
                R.id.m_expense,
                PendingIntent.getActivity(app, 930, QuickAddActivity.intent(app, QuickAddActivity.MODE_EXPENSE), FLAGS),
            )
            v.setOnClickPendingIntent(
                R.id.m_task,
                PendingIntent.getActivity(app, 931, QuickAddActivity.intent(app, QuickAddActivity.MODE_TASK), FLAGS),
            )
            v.setOnClickPendingIntent(
                R.id.m_logo,
                PendingIntent.getActivity(app, 932, KotibWidget.screen(app, MainActivity.SCREEN_HOME), FLAGS),
            )
            mgr.updateAppWidget(ids, v)
        }
    }
}
