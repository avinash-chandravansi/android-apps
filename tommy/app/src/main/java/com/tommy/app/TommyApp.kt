package com.tommy.app

import android.app.Application
import com.tommy.app.classify.ClassifierPipeline
import com.tommy.app.data.AlertDatabase
import com.tommy.app.data.SettingsRepo

class TommyApp : Application() {
    val db by lazy { AlertDatabase.create(this) }
    val settings by lazy { SettingsRepo(this) }
    val pipeline by lazy { ClassifierPipeline(this, settings) }
}
