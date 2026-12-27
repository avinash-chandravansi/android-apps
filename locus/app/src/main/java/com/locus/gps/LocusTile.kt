package com.locus.gps

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Quick-settings toggle: tap to start or stop the fixed location. */
class LocusTile : TileService() {

    override fun onStartListening() = render(MockService.state.value.running)

    override fun onClick() {
        val running = MockService.state.value.running
        when {
            running -> {
                MockService.stop(this)
                render(false)
            }
            MockService.isMockApp(this) && MockService.hasLocationPermission(this) -> {
                MockService.start(this, runBlocking { Store(this@LocusTile).spot.first() })
                render(true)
            }
            else -> openApp() // setup isn't finished; the app explains what is missing
        }
    }

    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(i)
        }
    }

    private fun render(on: Boolean) {
        qsTile?.apply {
            state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = if (on) "Location fixed" else "Fix location"
            updateTile()
        }
    }
}
