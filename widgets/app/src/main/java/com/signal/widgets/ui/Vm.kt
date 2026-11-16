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
import com.signal.widgets.widget.SignalWidget
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class Vm(app: Application) : AndroidViewModel(app) {
    private val a = app as App
    val store = a.store
    val designs = store.designs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val bindings = store.bindings.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun save(c: WidgetConfig, then: (() -> Unit)? = null) = viewModelScope.launch {
        store.save(c)
        SignalWidget.updateAll(a)
        then?.invoke()
    }
    fun delete(id: String) = viewModelScope.launch { store.delete(id); SignalWidget.updateAll(a) }

    /** Ask the launcher to place a widget using this design (Android 8+). */
    fun pin(c: WidgetConfig): Boolean {
        val mgr = AppWidgetManager.getInstance(a)
        if (!mgr.isRequestPinAppWidgetSupported) return false
        val cb = PendingIntent.getBroadcast(a, c.id.hashCode(), Intent(a, SignalWidget::class.java).setAction(SignalWidget.ACTION_PINNED).putExtra("design", c.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        return mgr.requestPinAppWidget(ComponentName(a, SignalWidget::class.java), null, cb)
    }
}
