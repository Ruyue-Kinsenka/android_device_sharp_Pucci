package com.sharp.aquosparts

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class RefreshRateTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val next = when (AquosPrefs.getRefreshMode(this)) {
            AquosPrefs.MODE_AUTO -> AquosPrefs.MODE_120
            AquosPrefs.MODE_120 -> AquosPrefs.MODE_60
            else -> AquosPrefs.MODE_AUTO
        }
        AquosPrefs.setRefreshMode(this, next, syncTouch = true)
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val mode = AquosPrefs.getRefreshMode(this)
        tile.label = getString(R.string.qs_refresh_rate_label)
        tile.subtitle = when (mode) {
            AquosPrefs.MODE_120 -> "120 Hz"
            AquosPrefs.MODE_60 -> "60 Hz"
            else -> "60-120 Hz"
        }
        tile.state = if (mode == AquosPrefs.MODE_60) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.updateTile()
    }

    companion object {
        fun requestUpdate(context: Context) {
            requestListeningState(
                context,
                ComponentName(context, RefreshRateTileService::class.java)
            )
        }
    }
}
