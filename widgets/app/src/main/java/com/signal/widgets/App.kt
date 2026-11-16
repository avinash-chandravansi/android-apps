package com.signal.widgets

import android.app.Application
import com.signal.widgets.data.Store

class App : Application() { val store by lazy { Store(this) } }
