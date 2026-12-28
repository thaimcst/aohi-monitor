package com.thaimcst.aohimonitor.ble

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.thaimcst.aohimonitor.MainActivity

@RequiresApi(Build.VERSION_CODES.N)
class AohiQuickTileService : TileService() {

    companion object {
        fun requestRefresh(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                try {
                    requestListeningState(context, ComponentName(context, AohiQuickTileService::class.java))
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        updateTileUi()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val live = AohiLiveBridge.isConnected || AohiLiveBridge.isDemo
        val handler = AohiLiveBridge.onQuickTileToggleAllPorts
        if (live && handler != null) {
            handler.invoke()
            updateTileUi()
        } else {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    4203,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }

    private fun updateTileUi() {
        val tile = qsTile ?: return
        val live = AohiLiveBridge.isConnected || AohiLiveBridge.isDemo
        if (live) {
            tile.state = if (AohiLiveBridge.anyPortEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = "AOHI · %.0fW".format(AohiLiveBridge.totalWatts)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = if (AohiLiveBridge.anyPortEnabled) "Chạm tắt hết cổng" else "Đã tắt · Chạm bật"
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = "AOHI Monitor"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Chạm mở app"
            }
        }
        tile.updateTile()
    }
}
