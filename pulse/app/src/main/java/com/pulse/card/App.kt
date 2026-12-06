package com.pulse.card

import android.app.Application
import com.pulse.card.data.Prefs
import com.pulse.card.feed.Ai
import com.pulse.card.feed.Summarizer
import com.pulse.card.tommy.classify.ClassifierPipeline
import com.pulse.card.tommy.data.AlertDatabase
import com.pulse.card.tommy.data.SettingsRepo
import com.pulse.card.tommy.service.Notifier

class App : Application() {
    /** Widget (Pulse) settings. */
    val prefs by lazy { Prefs(this) }
    /** Triage (Tommy) data and settings. */
    val db by lazy { AlertDatabase.create(this) }
    val settings by lazy { SettingsRepo(this) }
    val pipeline by lazy { ClassifierPipeline(this, settings, db.memory()) }

    override fun onCreate() {
        super.onCreate()
        Ai.init(this); Summarizer.watchScreen(this); Notifier.ensureChannels(this)
        com.pulse.card.agent.AiMode.load(this); com.pulse.card.agent.Agent.load(this)
    }
}
