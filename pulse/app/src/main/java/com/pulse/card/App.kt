package com.pulse.card

import android.app.Application
import com.pulse.card.data.Prefs

class App : Application() { val prefs by lazy { Prefs(this) } }
