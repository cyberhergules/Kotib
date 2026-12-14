package uz.pat.kotib.util

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import uz.pat.kotib.MainActivity
import uz.pat.kotib.R
import uz.pat.kotib.data.AppLimit
import uz.pat.kotib.data.Category
import uz.pat.kotib.data.PlaceReminder
import uz.pat.kotib.sms.CategoryActionReceiver
import uz.pat.kotib.sms.CategoryPickerActivity
import uz.pat.kotib.sms.SmsParser

object Notifier {
    const val CH_EXP = "expenses"
    const val CH_LIMIT = "limits"
    const val CH_PLACE = "places"
    const val CH_ALARM = "alarm"
    /** Fon xizmati (limitlar kuzatuvi): bildirishnoma ko'rinmaydi, xizmat ishlayveradi */
    const val CH_GUARD = "guard_hidden"
    const val CH_RECS = "recs"
    const val CH_VOICE = "voice"

    const val ID_GUARD = 7001
    const val ID_ALARM = 7002
    const val ID_RECS = 7003

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val channels = listOf(
            NotificationChannel(CH_EXP, "Harajatlar", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_LIMIT, "Ilova limitlari", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CH_PLACE, "Joy eslatmalari", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CH_ALARM, "Budilnik", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
            NotificationChannel(CH_GUARD, "Fon xizmati", NotificationManager.IMPORTANCE_NONE),
            NotificationChannel(CH_RECS, "Dam olish tavsiyalari", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_VOICE, "Ovozli buyruqlar", NotificationManager.IMPORTANCE_DEFAULT),
        )
        channels.forEach { nm.createNotificationChannel(it) }
        // Eski "Fon xizmati" kanali doim ko'rinib turardi — o'chiramiz
        nm.deleteNotificationChannel("guard")
    }

    fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun post(ctx: Context, id: Int, n: Notification) {
        if (canNotify(ctx)) NotificationManagerCompat.from(ctx).notify(id, n)
    }

    fun cancel(ctx: Context, id: Int) = NotificationManagerCompat.from(ctx).cancel(id)

    fun expenseNotifId(expenseId: Long): Int = 100_000 + (expenseId % 800_000).toInt()

    fun openApp(ctx: Context, screen: String? = null, req: Int = 0): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (screen != null) i.putExtra(MainActivity.EXTRA_SCREEN, screen)
        return PendingIntent.getActivity(ctx, req, i, FLAGS)
    }

    /** Yangi SMS harajati: kategoriyani tanlash tugmalari bilan */
    fun expense(
        ctx: Context,
        expenseId: Long,
        p: SmsParser.Parsed,
        autoCategory: String?,
        quick: List<Category>,
        cardLabel: String,
    ) {
        val sign = if (p.isIncome) "➕ " else "➖ "
        val title = sign + p.amount.som() + " · " + cardLabel
        val text = when {
            p.isIncome -> "Kirim: ${p.merchant}"
            autoCategory != null -> "${p.merchant} → $autoCategory  (o'zgartirish uchun bosing)"
            else -> "${p.merchant} — kategoriyani tanlang"
        }
        val open = PendingIntent.getActivity(
            ctx, expenseNotifId(expenseId), CategoryPickerActivity.intent(ctx, expenseId), FLAGS,
        )
        val b = NotificationCompat.Builder(ctx, CH_EXP)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(if (p.isIncome) openApp(ctx, MainActivity.SCREEN_MONEY, 11) else open)
            .setAutoCancel(true)
        if (!p.isIncome && autoCategory == null) {
            quick.take(2).forEachIndexed { i, c ->
                val ai = Intent(ctx, CategoryActionReceiver::class.java)
                    .putExtra(CategoryActionReceiver.EXTRA_ID, expenseId)
                    .putExtra(CategoryActionReceiver.EXTRA_CAT, c.name)
                val pi = PendingIntent.getBroadcast(ctx, (expenseId * 10 + i).toInt(), ai, FLAGS)
                b.addAction(0, "${c.emoji} ${c.name}", pi)
            }
            b.addAction(0, "Boshqa…", open)
        }
        post(ctx, expenseNotifId(expenseId), b.build())
    }

    fun limitSoon(ctx: Context, l: AppLimit, usedMin: Long) {
        val n = NotificationCompat.Builder(ctx, CH_LIMIT)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("⏳ ${l.label}: 5 daqiqa qoldi")
            .setContentText("Bugun $usedMin daqiqa ishlatdingiz (limit ${l.minutesPerDay} daq).")
            .setContentIntent(openApp(ctx, MainActivity.SCREEN_LIMITS, 12))
            .setAutoCancel(true)
            .build()
        post(ctx, 300_000 + l.packageName.hashCode() % 10_000, n)
    }

    fun limitHit(ctx: Context, l: AppLimit, usedMin: Long) {
        val what = if (l.block) "bloklandi" else "limit tugadi"
        val n = NotificationCompat.Builder(ctx, CH_LIMIT)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("⛔ ${l.label}: $what")
            .setContentText("Bugun $usedMin daqiqa. Telefonni qo'yib, biroz dam oling yoki rejangizdagi ishga o'ting.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Bugun $usedMin daqiqa ishlatdingiz (limit ${l.minutesPerDay} daq). " +
                        "Telefonni qo'yib, biroz dam oling yoki rejangizdagi ishga o'ting.",
                ),
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(ctx, MainActivity.SCREEN_LIMITS, 13))
            .setAutoCancel(true)
            .build()
        post(ctx, 310_000 + l.packageName.hashCode() % 10_000, n)
    }

    fun place(ctx: Context, r: PlaceReminder) {
        val n = NotificationCompat.Builder(ctx, CH_PLACE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("📍 ${r.title}")
            .setContentText(r.note.ifBlank { "Shu joyga keldingiz — eslatma bor edi." })
            .setStyle(NotificationCompat.BigTextStyle().bigText(r.note.ifBlank { "Shu joyga keldingiz — eslatma bor edi." }))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(ctx, MainActivity.SCREEN_PLACES, 14))
            .setAutoCancel(true)
            .build()
        post(ctx, 400_000 + (r.id % 10_000).toInt(), n)
    }

    fun weekendRecs(ctx: Context) {
        val n = NotificationCompat.Builder(ctx, CH_RECS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("🎬 Dam olish kunlari yaqin")
            .setContentText("Kino, ko'rgazma va shourumlar bo'yicha tavsiyalarni ko'ring.")
            .setContentIntent(openApp(ctx, MainActivity.SCREEN_RECS, 15))
            .setAutoCancel(true)
            .build()
        post(ctx, ID_RECS, n)
    }

    /** Oddiy xabar (uyqu vaqti yaqinlashdi, xayrli tong va h.k.) */
    fun simple(ctx: Context, id: Int, title: String, text: String, channel: String = CH_LIMIT, screen: String? = null) {
        val n = androidx.core.app.NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(uz.pat.kotib.R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(ctx, screen, id % 1000))
            .setAutoCancel(true)
            .build()
        post(ctx, id, n)
    }

    fun guard(ctx: Context): Notification =
        NotificationCompat.Builder(ctx, CH_GUARD)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Ilova limitlari kuzatilmoqda")
            .setContentText("Kotib vaqtingizni asraydi")
            .setOngoing(true)
            .setContentIntent(openApp(ctx, MainActivity.SCREEN_LIMITS, 16))
            .build()
}
