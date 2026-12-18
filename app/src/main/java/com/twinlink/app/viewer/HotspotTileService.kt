package com.twinlink.app.viewer

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.twinlink.app.TwinLinkApp
import com.twinlink.app.data.model.DeviceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class HotspotTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        val app = applicationContext as TwinLinkApp
        scope.launch {
            val isHotspotOn = app.container.userPreferencesRepository.lastKnownHotspotActiveOnce()
            updateTileUi(isHotspotOn)
        }
    }

    override fun onClick() {
        super.onClick()
        unlockAndRun {
            val app = applicationContext as TwinLinkApp
            scope.launch {
                val mode = app.container.userPreferencesRepository.getDeviceModeOnce()
                if (mode != DeviceMode.VIEWER || app.container.authRepository.currentUser == null) {
                    return@launch
                }
                val current = app.container.userPreferencesRepository.lastKnownHotspotActiveOnce()
                val targetOn = !current
                val timerMins = app.container.userPreferencesRepository.hotspotTimerMinutesFlow.first()
                app.container.twinLinkRepository.sendHotspotCommand(targetOn, timerMins)
                app.container.userPreferencesRepository.setLastKnownHotspotActive(targetOn)
                updateTileUi(targetOn)
            }
        }
    }

    private fun updateTileUi(active: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (active) "A30s Hotspot ON" else "A30s Hotspot OFF"
        tile.updateTile()
    }
}
