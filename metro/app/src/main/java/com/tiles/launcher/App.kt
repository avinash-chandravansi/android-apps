package com.tiles.launcher

import android.app.Application
import com.tiles.launcher.data.AppRepo
import com.tiles.launcher.data.Prefs

class App : Application() {
    val prefs by lazy { Prefs(this) }
    val apps by lazy { AppRepo(this) }
}
