package com.pulse.card.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/** Runs even when the watch app is closed: keeps the data fresh, buzzes for new urgent items, refreshes the tile. */
class DataListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { e ->
            if (e.type != DataEvent.TYPE_CHANGED) return@forEach
            val path = e.dataItem.uri.path ?: return@forEach
            Store.apply(path, DataMapItem.fromDataItem(e.dataItem).dataMap)
            if (path == "/pulse/slides") Alerts.onSlides(this, Store.state.value.slides)
        }
        PulseTile.refresh(this); Cards.refreshAll(this)
    }
}
