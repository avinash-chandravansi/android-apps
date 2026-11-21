package com.pulse.card

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import com.pulse.card.agent.AgentPrefs
import com.pulse.card.tommy.data.AlertEntity
import com.pulse.card.tommy.data.AppCount
import com.pulse.card.tommy.data.Priority
import com.pulse.card.tommy.data.Source
import com.pulse.card.tommy.ui.HomeContent
import com.pulse.card.tommy.ui.Stats
import com.pulse.card.tommy.ui.TommyTheme
import com.pulse.card.ui.PillBar
import com.pulse.card.ui.Tab
import org.junit.Rule
import org.junit.Test

/** The phone app's Home screen, dark, with sample data: `gradle :app:recordPaparazziDebug --tests '*UiShots*'`. */
class UiShots {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NIGHT, screenWidth = 720, screenHeight = 1000, xdpi = 320, ydpi = 320, density = com.android.resources.Density.XHIGH), maxPercentDifference = 1.0, appCompatEnabled = false)

    @Test fun home() {
        val now = 1_763_720_000_000L
        fun a(id: Long, app: String, title: String, p: Priority, passed: Boolean, min: Int) = AlertEntity(id, "pkg.$app", app, title, "", now - min * 60_000L, p, Source.RULES, "", passed)
        listOf(0, 2, 4, 6).forEach { first -> paparazzi.snapshot("home_$first") {
            TommyTheme {
                Scaffold(containerColor = MaterialTheme.colorScheme.background, bottomBar = { PillBar(Tab.Home, 3) {} }) { pad ->
                    Box(Modifier.padding(pad).fillMaxSize()) {
                        HomeContent(true, false, Stats(86, 23, 63), Stats(540, 160, 380),
                            listOf(AppCount("WhatsApp", "a", 120, 40), AppCount("Outlook", "b", 80, 12), AppCount("Instagram", "c", 64, 60), AppCount("Blinkit", "d", 30, 28)),
                            listOf(a(1, "WhatsApp", "Priya", Priority.IMPORTANT, true, 4), a(2, "Blinkit", "50% off on snacks tonight", Priority.SILENT, false, 12), a(3, "Outlook", "Design review moved to 4 pm", Priority.URGENT, true, 31), a(4, "NoBroker Hood", "Ramesh has entered the gate", Priority.LOW, false, 55)),
                            listOf(40 to 60, 22 to 71, 35 to 44, 18 to 80, 30 to 52, 12 to 30, 23 to 63), IntArray(24) { if (it == 19) 40 else it }, 3,
                            AgentPrefs(enabled = true, intervalMin = 60, lastRun = now - 20 * 60_000L, lastSummary = "Dismissed 6 promos. Taught Tommy that NoBroker gate entries after an approval are not urgent. Nani called twice; you have not called back."),
                            4, 2, {}, {}, {}, { _, _ -> }, now, androidx.compose.foundation.lazy.rememberLazyListState(first))
                    }
                }
            }
        } }
    }
}
