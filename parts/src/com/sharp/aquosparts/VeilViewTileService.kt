package com.sharp.aquosparts

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class VeilViewTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val next = !AquosPrefs.isVeilViewEnabled(this)
        AquosPrefs.setVeilViewEnabled(this, next)
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val on = AquosPrefs.isVeilViewEnabled(this)
        tile.label = getString(R.string.qs_veilview_label)
        tile.subtitle = getString(if (on) R.string.state_on else R.string.state_off)
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    companion object {
        fun requestUpdate(context: Context) {
            requestListeningState(
                context,
                ComponentName(context, VeilViewTileService::class.java)
            )
        }
    }
}
