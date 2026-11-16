package com.signal.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import com.signal.widgets.data.*
import com.signal.widgets.ui.Backdrop
import com.signal.widgets.ui.EditorScreen
import com.signal.widgets.ui.WidgetPreview
import org.junit.Rule
import org.junit.Test

class Shots {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NIGHT), maxPercentDifference = 1.0)

    @Composable private fun Wrap(content: @Composable () -> Unit) = MaterialTheme(darkColorScheme(primaryContainer = Color(0xFF2F4F6E), tertiaryContainer = Color(0xFF4F3F6E), secondaryContainer = Color(0xFF3A4A5A))) {
        Box(Modifier.background(Color(0xFF111318)).padding(12.dp)) { content() }
    }

    @Test fun templates() = paparazzi.snapshot { Wrap {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WidgetConfig.TEMPLATES.forEach { t -> Backdrop(Modifier.fillMaxWidth().height(180.dp)) { WidgetPreview(t, 320.dp, 160.dp) } }
        }
    } }

    @Test fun sizes() = paparazzi.snapshot { Wrap {
        val g = WidgetConfig.TEMPLATES[0]; val d = WidgetConfig.TEMPLATES[2]; val l = WidgetConfig.TEMPLATES[1]
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { WidgetPreview(g, 160.dp, 160.dp); WidgetPreview(d, 160.dp, 160.dp) }
            WidgetPreview(g, 320.dp, 320.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { WidgetPreview(l, 200.dp, 100.dp); WidgetPreview(g, 140.dp, 70.dp) }
            WidgetPreview(d.copy(layout = Layout.LIST, tone = Tone.TERTIARY), 320.dp, 230.dp)
        }
    } }

    @Test fun stress() = paparazzi.snapshot { Wrap {
        val c = WidgetConfig.TEMPLATES[4]; val d = WidgetConfig.TEMPLATES[2].copy(textSize = TextSize.LARGE)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WidgetPreview(c, 320.dp, 160.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { WidgetPreview(c, 160.dp, 160.dp); WidgetPreview(d, 160.dp, 160.dp) }
            WidgetPreview(d, 320.dp, 160.dp)
            WidgetPreview(WidgetConfig.TEMPLATES[0].copy(textSize = TextSize.LARGE, tone = Tone.SECONDARY), 320.dp, 110.dp)
        }
    } }

    @Test fun editor() = paparazzi.snapshot {
        val owner = object : androidx.activity.result.ActivityResultRegistryOwner {
            override val activityResultRegistry = object : androidx.activity.result.ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>, input: I, options: androidx.core.app.ActivityOptionsCompat?) {}
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides owner) {
            MaterialTheme(darkColorScheme(primary = Color(0xFFA8C8FF), primaryContainer = Color(0xFF2F4F6E), tertiaryContainer = Color(0xFF4F3F6E), secondaryContainer = Color(0xFF3A4A5A), surfaceContainerLow = Color(0xFF1A1C21))) {
                EditorScreen(WidgetConfig.TEMPLATES[0], "Save", {}, {})
            }
        }
    }
}
