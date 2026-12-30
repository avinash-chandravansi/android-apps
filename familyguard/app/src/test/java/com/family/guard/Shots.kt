package com.family.guard

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import com.family.guard.core.Policy
import com.family.guard.ui.BlockedScreen
import com.family.guard.ui.GuardGate
import org.junit.Rule
import org.junit.Test

class Shots {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NIGHT), maxPercentDifference = 1.0)
    @Test fun blocked() = paparazzi.snapshot { MaterialTheme(darkColorScheme()) { BlockedScreen("Instagram", Policy(apps = setOf("com.instagram.android")), 0, null, {}, {}, minute = 16 * 60, hasCode = true, codeMinutes = 30) } }
    @Test fun gate() = paparazzi.snapshot { MaterialTheme(darkColorScheme()) { GuardGate(null, {}, {}) } }
}
