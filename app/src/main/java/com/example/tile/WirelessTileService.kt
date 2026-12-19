package com.example.tile

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.MainActivity
import com.example.data.wireless.WirelessTransferServer

/**
 * Quick Settings Tile letting users jump straight into or see status of
 * Liquid Files' Wireless LAN Transfer server from the notification shade.
 */
class WirelessTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val server = WirelessTransferServer.activeInstance
        val running = server?.isServerRunning == true
        if (running) {
            server?.stop()
            refreshTile()
        } else {
            val intent = Intent(this, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_SHORTCUT
                putExtra(MainActivity.EXTRA_SHORTCUT_TARGET, "wireless")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    1004,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val running = WirelessTransferServer.activeInstance?.isServerRunning == true
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (running) "Server On" else "Tap to Share"
        tile.updateTile()
    }
}
