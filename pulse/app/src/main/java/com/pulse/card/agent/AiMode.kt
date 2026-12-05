package com.pulse.card.agent

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * One switch for all of Tommy's AI, to save battery (travel, long days). When it is off:
 *  - the Claude agent never runs: no scheduled or early wake-ups, no Linux sandbox started, its background job is cancelled;
 *  - nothing is held for the agent: notifications arrive as they did before the agent (Tommy's rules decide);
 *  - on-device AI (Gemini Nano, the local summary model) is not loaded.
 * Still on, because they cost nothing: Tommy's rules, the rules the agent already learned (including urgent ones that reach the watch),
 * verification codes on the Actions tab. Switching back on restores everything exactly as it was.
 *
 * Optional: follow the system Battery Saver, so AI pauses whenever Battery Saver is on.
 */
object AiMode {
    private const val PREFS = "ai_mode"
    @Volatile private var app: Context? = null
    @Volatile private var manualOff = false
    @Volatile var followSaver = false; private set
    /** Bumps whenever the effective state may have changed, so screens and the tile refresh. */
    val version = MutableStateFlow(0)

    private fun saver(): Boolean = app?.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

    /** True when AI is off, by your choice or because Battery Saver is on and you asked to follow it. */
    val off: Boolean get() = manualOff || (followSaver && saver())
    val offBySaver: Boolean get() = !manualOff && followSaver && saver()
    val switchedOff: Boolean get() = manualOff

    fun load(c: Context) {
        val ctx = c.applicationContext; app = ctx
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        manualOff = p.getBoolean("off", false); followSaver = p.getBoolean("followSaver", false)
        // Battery Saver turning on or off changes the effective state when following it.
        runCatching {
            ContextCompat.registerReceiver(ctx, object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) { if (followSaver) applied(c) }
            }, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        version.value++
    }

    fun set(c: Context, off: Boolean) {
        manualOff = off
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("off", off).apply()
        applied(c)
    }

    fun setFollowSaver(c: Context, on: Boolean) {
        followSaver = on
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("followSaver", on).apply()
        applied(c)
    }

    /** Make the rest of the app match the current state. */
    private fun applied(c: Context) {
        val ctx = c.applicationContext
        Agent.schedule(ctx)                                    // cancels the agent's background job when off, brings it back when on
        if (off) {
            com.pulse.card.feed.Summarizer.cancel(ctx)
            com.pulse.card.feed.Listener.instance?.agentFinished()   // anything waiting for the agent shows now
        }
        com.pulse.card.widget.PulseWidget.request(ctx)
        runCatching { TileService.requestListeningState(ctx, ComponentName(ctx, AiTile::class.java)) }
        android.util.Log.i("TommyAgent", "AI mode ${if (off) "OFF" else "ON"} (switched off=$manualOff, follow Battery Saver=$followSaver, saver=${saver()})")
        version.value++
    }
}

/** Quick Settings tile: flip Tommy's AI on or off from the notification shade. */
class AiTile : TileService() {
    override fun onStartListening() { refresh() }
    override fun onClick() { AiMode.load(this); AiMode.set(this, !AiMode.switchedOff); refresh() }
    private fun refresh() {
        AiMode.load(this)
        val t = qsTile ?: return
        t.state = if (AiMode.off) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        t.label = "Tommy AI"
        if (android.os.Build.VERSION.SDK_INT >= 29) t.subtitle = when { AiMode.offBySaver -> "Off · Battery Saver"; AiMode.off -> "Off"; else -> "On" }
        t.updateTile()
    }
}
