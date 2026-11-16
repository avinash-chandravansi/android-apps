package com.signal.widgets.ui

import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.signal.widgets.App
import com.signal.widgets.data.WidgetConfig
import com.signal.widgets.widget.SignalWidgetReceiver
import com.signal.widgets.widget.Widgets
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class Vm(app: Application) : AndroidViewModel(app) {
    private val a = app as App
    val store = a.store
    val designs = store.designs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val bindings = store.bindings.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun save(c: WidgetConfig, then: () -> Unit = {}) = viewModelScope.launch { store.save(c); Widgets.refreshAll(a); then() }
    fun delete(id: String) = viewModelScope.launch { store.delete(id); Widgets.refreshAll(a) }

    /** Ask the launcher to place a widget with this design. False if the launcher can't. */
    fun pin(c: WidgetConfig): Boolean {
        val mgr = AppWidgetManager.getInstance(a)
        if (!mgr.isRequestPinAppWidgetSupported) return false
        val cb = PendingIntent.getBroadcast(a, c.id.hashCode(),
            Intent(a, SignalWidgetReceiver::class.java).setAction(SignalWidgetReceiver.ACTION_PINNED).putExtra("design", c.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        return mgr.requestPinAppWidget(ComponentName(a, SignalWidgetReceiver::class.java), null, cb)
    }
}
