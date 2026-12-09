package uz.pat.kotib.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/**
 * Maosh kunlari:
 *  - avans — har oyning 15-sanasi (sozlamada o'zgaradi); dam yoki bayram kuniga to'g'ri kelsa — oldingi ish kuni
 *    (15-yakshanba → 13-juma);
 *  - oylik — oyning oxirgi ish kuni.
 */
object Payday {
    data class Pay(val date: LocalDate, val title: String, val amount: Long)

    private fun prevWorking(d0: LocalDate, cal: WorkCal): LocalDate {
        var d = d0
        var guard = 0
        while (cal.isOff(d) && guard++ < 15) d = d.minusDays(1)
        return d
    }

    fun forMonth(ym: YearMonth, cal: WorkCal, p: Prefs): List<Pay> {
        if (!p.salaryOn) return emptyList()
        val adv = prevWorking(ym.atDay(p.advanceDay.coerceIn(1, ym.lengthOfMonth())), cal)
        val sal = prevWorking(ym.atEndOfMonth(), cal)
        return listOf(Pay(adv, "Avans", p.advanceAmount), Pay(sal, "Oylik", p.salaryAmount))
    }

    fun on(date: LocalDate, cal: WorkCal, p: Prefs): List<Pay> = forMonth(YearMonth.from(date), cal, p).filter { it.date == date }

    fun next(from: LocalDate, cal: WorkCal, p: Prefs): Pay? {
        val ym = YearMonth.from(from)
        return (forMonth(ym, cal, p) + forMonth(ym.plusMonths(1), cal, p)).filter { !it.date.isBefore(from) }.minByOrNull { it.date }
    }

    /** Maosh kuni ertalab 09:00 da eslatma */
    suspend fun schedule(ctx: Context) {
        val p = Prefs(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            ctx, 9101, Intent(ctx, PaydayReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (!p.salaryOn) {
            am.cancel(pi)
            return
        }
        val cal = WorkCal.load(ctx)
        val now = System.currentTimeMillis()
        var pay = next(LocalDate.now(), cal, p) ?: return
        var at = pay.date.atTime(9, 0).atZone(T.zone).toInstant().toEpochMilli()
        if (at <= now) {
            pay = next(LocalDate.now().plusDays(1), cal, p) ?: return
            at = pay.date.atTime(9, 0).atZone(T.zone).toInstant().toEpochMilli()
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }
}

class PaydayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val p = Prefs(app)
                val cal = WorkCal.load(app)
                Payday.on(LocalDate.now(), cal, p).forEach { pay ->
                    Notifier.simple(app, 9100 + pay.date.dayOfMonth, "💰 Bugun ${pay.title.lowercase()} kuni", "${pay.amount.som()} kutilmoqda.", Notifier.CH_RECS, uz.pat.kotib.MainActivity.SCREEN_MONEY)
                }
                Payday.schedule(app)
            } finally {
                pending.finish()
            }
        }
    }
}
