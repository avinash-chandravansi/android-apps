package com.signal.widgets

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.signal.widgets.data.Store
import com.signal.widgets.widget.Widgets

class App : Application() {
    val store by lazy { Store(this) }

    override fun onCreate() {
        super.onCreate()
        // While the process is alive, react to charger/battery/ringer changes immediately
        // (manifest receivers can't get these on Android 8+; the 15-min refresh covers the rest).
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW); addAction(Intent.ACTION_BATTERY_OKAY)
            addAction("android.media.RINGER_MODE_CHANGED"); addAction("android.app.action.INTERRUPTION_FILTER_CHANGED")
        }
        ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = Widgets.request(c)
        }, f, ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}
