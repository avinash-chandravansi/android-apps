package com.pulse.card

import android.app.Application
import com.pulse.card.data.Prefs
import com.pulse.card.feed.Ai
import com.pulse.card.feed.Summarizer

class App : Application() {
    val prefs by lazy { Prefs(this) }
    override fun onCreate() { super.onCreate(); Ai.init(this); Summarizer.watchScreen(this) }
}
