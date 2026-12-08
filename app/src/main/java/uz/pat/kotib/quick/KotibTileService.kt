package uz.pat.kotib.quick

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import uz.pat.kotib.R
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.util.T
import uz.pat.kotib.util.grouped

/** Yuqoridan tushadigan tezkor sozlamalardagi "Kotib" plitkasi: bosilsa — harajat yoki vazifa qo'shish */
class KotibTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        tile.state = Tile.STATE_ACTIVE
        tile.label = "Kotib"
        tile.icon = Icon.createWithResource(this, R.drawable.ic_stat)
        CoroutineScope(Dispatchers.IO).launch {
            val today = try {
                AppDb.get(applicationContext).dao().sumExpenses(T.dayStart(), T.dayEnd())
            } catch (_: Exception) {
                0L
            }
            val t = qsTile ?: return@launch
            if (Build.VERSION.SDK_INT >= 29) t.subtitle = if (today > 0) "Bugun ${today.grouped()}" else "Harajat · Vazifa"
            t.updateTile()
        }
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { open() } else open()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun open() {
        val intent = QuickAddActivity.intent(this)
        if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(this, 950, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        /** Android 13+: tizim oynasi orqali plitkani bir bosishda qo'shish */
        fun requestAdd(ctx: Context) {
            if (Build.VERSION.SDK_INT >= 33) {
                val sbm = ctx.getSystemService(StatusBarManager::class.java)
                sbm.requestAddTileService(
                    ComponentName(ctx, KotibTileService::class.java),
                    "Kotib",
                    Icon.createWithResource(ctx, R.drawable.ic_stat),
                    ctx.mainExecutor,
                ) { result ->
                    val msg = when (result) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Kotib plitkasi qo'shildi"
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Kotib plitkasi allaqachon bor"
                        else -> "Qo'lda qo'shing: tezkor sozlamalar → ✎ → Kotib"
                    }
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                }
            } else {
                Toast.makeText(ctx, "Tezkor sozlamalarni tushiring → ✎ (tahrirlash) → Kotib plitkasini sudrab qo'ying", Toast.LENGTH_LONG).show()
            }
        }
    }
}
