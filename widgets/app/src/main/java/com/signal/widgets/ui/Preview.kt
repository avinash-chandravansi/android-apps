package com.signal.widgets.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.signal.widgets.data.Signal
import com.signal.widgets.data.WidgetConfig
import com.signal.widgets.render.Renderer
import com.signal.widgets.render.Signals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** WYSIWYG preview: same renderer as the home-screen widget, with a fake live clock on top. */
@Composable
fun WidgetPreview(cfg: WidgetConfig, widthDp: Int = 300, heightDp: Int = 140, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    var bmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var slot by remember { mutableStateOf<android.graphics.RectF?>(null) }
    LaunchedEffect(cfg, widthDp, heightDp) {
        withContext(Dispatchers.Default) {
            val readings = cfg.items.mapIndexed { i, it -> i to Signals.read(ctx, it) }.toMap()
            val r = Renderer.render(ctx, cfg, (widthDp * density).toInt(), (heightDp * density).toInt(), density, readings)
            bmp = r.bitmap; slot = r.clockSlot
        }
    }
    Box(modifier.size(widthDp.dp, heightDp.dp)) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
        slot?.let { s ->
            val hero = cfg.layout == com.signal.widgets.data.Layout.HERO && cfg.items.firstOrNull()?.signal == Signal.CLOCK
            Text(java.text.SimpleDateFormat("h:mm", java.util.Locale.getDefault()).format(java.util.Date()),
                Modifier.offset((s.left / density).dp, (s.top / density).dp - 4.dp),
                color = androidx.compose.ui.graphics.Color(if (hero) cfg.text else cfg.accent), fontSize = ((if (hero) 34f else 19f) * cfg.scale / 100f).sp)
        }
    }
}
