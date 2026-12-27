package com.locus.gps

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { LocusTheme { Screen() } }
    }
}

private fun fmt(v: Double) = String.format(Locale.US, "%.6f", v)

@Composable
private fun Screen() {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    val saved by store.spot.collectAsStateWithLifecycle(initialValue = null)
    val places by store.places.collectAsStateWithLifecycle(initialValue = BUILT_IN)
    val service by MockService.state.collectAsStateWithLifecycle()

    var name by rememberSaveable { mutableStateOf(Fixed.NAME) }
    var lat by rememberSaveable { mutableStateOf(fmt(Fixed.LAT)) }
    var lng by rememberSaveable { mutableStateOf(fmt(Fixed.LNG)) }
    var accuracy by rememberSaveable { mutableFloatStateOf(Fixed.ACCURACY) }
    var jitter by rememberSaveable { mutableFloatStateOf(0f) }
    var loaded by rememberSaveable { mutableStateOf(false) }
    var saveDialog by remember { mutableStateOf(false) }

    LaunchedEffect(saved) {
        val s = saved
        if (!loaded && s != null) {
            name = s.name; lat = fmt(s.lat); lng = fmt(s.lng)
            accuracy = s.accuracy; jitter = s.jitter
            loaded = true
        }
    }

    // Setup state is re-read every time the user comes back from Settings.
    var devOn by remember { mutableStateOf(MockService.devOptionsOn(ctx)) }
    var mockApp by remember { mutableStateOf(MockService.isMockApp(ctx)) }
    var hasPerm by remember { mutableStateOf(MockService.hasLocationPermission(ctx)) }
    LifecycleResumeEffect(Unit) {
        devOn = MockService.devOptionsOn(ctx)
        mockApp = MockService.isMockApp(ctx)
        hasPerm = MockService.hasLocationPermission(ctx)
        onPauseOrDispose { }
    }
    val ready = mockApp && hasPerm

    LaunchedEffect(service.error) {
        service.error?.let {
            mockApp = MockService.isMockApp(ctx)
            snack.showSnackbar(it)
            MockService.clearError()
        }
    }

    val latV = lat.trim().toDoubleOrNull()
    val lngV = lng.trim().toDoubleOrNull()
    val latOk = Geo.validLat(latV)
    val lngOk = Geo.validLng(lngV)
    val valid = latOk && lngOk

    fun current() = Spot(name.ifBlank { "Custom point" }, latV!!, lngV!!, accuracy, Fixed.ALTITUDE, jitter)
    val live = service.running
    val dirty = live && valid && service.spot != null && service.spot != current()

    fun apply() {
        val s = current()
        scope.launch { store.save(s) }
        MockService.start(ctx, s)
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { hasPerm = MockService.hasLocationPermission(ctx) }

    fun askPermissions() {
        val want = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) want += Manifest.permission.POST_NOTIFICATIONS
        permLauncher.launch(want.toTypedArray())
    }

    fun openSettings(action: String) {
        try {
            ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (live) {
                        FilledTonalButton(
                            onClick = { MockService.stop(ctx) },
                            modifier = Modifier.weight(1f).height(56.dp).testTag("stop"),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        ) {
                            Icon(Icons.Rounded.Stop, null); Spacer(Modifier.width(8.dp)); Text("Stop")
                        }
                        if (dirty) {
                            Button(
                                onClick = { apply() },
                                modifier = Modifier.weight(1f).height(56.dp).testTag("update")
                            ) { Text("Update location") }
                        }
                    } else {
                        Button(
                            onClick = { apply() },
                            enabled = ready && valid,
                            modifier = Modifier.weight(1f).height(56.dp).testTag("start")
                        ) {
                            Icon(Icons.Rounded.LocationOn, null); Spacer(Modifier.width(8.dp))
                            Text(if (ready) "Fix location here" else "Finish setup first")
                        }
                    }
                }
            }
        }
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column {
                Text("Locus", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Pin this phone to one place",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Hero(
                live = live,
                title = if (live) service.spot?.name ?: name else name.ifBlank { "Custom point" },
                lat = if (live) service.spot?.lat else latV.takeIf { latOk },
                lng = if (live) service.spot?.lng else lngV.takeIf { lngOk },
                onCopy = {
                    val text = "${lat.trim()}, ${lng.trim()}"
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("coordinates", text))
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)
                        Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
                },
                onMap = {
                    try {
                        ctx.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("geo:${lat.trim()},${lng.trim()}?q=${lat.trim()},${lng.trim()}"))
                        )
                    } catch (_: Exception) {
                        scope.launch { snack.showSnackbar("No maps app installed") }
                    }
                },
                actionsEnabled = valid
            )

            AnimatedVisibility(!ready) {
                SetupCard(
                    devOn = devOn, mockApp = mockApp, hasPerm = hasPerm,
                    onPerm = { askPermissions() },
                    onDev = {
                        openSettings(
                            if (devOn) Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
                            else Settings.ACTION_DEVICE_INFO_SETTINGS
                        )
                    }
                )
            }

            Section("Coordinates") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CoordField("Latitude", lat, latOk, "−90 to 90", Modifier.weight(1f).testTag("lat")) {
                        lat = it; name = matchName(places, it, lng)
                    }
                    CoordField("Longitude", lng, lngOk, "−180 to 180", Modifier.weight(1f).testTag("lng")) {
                        lng = it; name = matchName(places, lat, it)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        val clip = (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                        val pair = Geo.parsePair(clip)
                        if (pair == null) scope.launch { snack.showSnackbar("Clipboard has no coordinates") }
                        else {
                            lat = fmt(pair.first); lng = fmt(pair.second)
                            name = matchName(places, lat, lng)
                        }
                    }) {
                        Icon(Icons.Outlined.ContentPaste, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp)); Text("Paste")
                    }
                    TextButton(onClick = { saveDialog = true }, enabled = valid) {
                        Icon(Icons.Outlined.BookmarkAdd, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp)); Text("Save place")
                    }
                }
            }

            Section("Places") {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column {
                        places.forEach { p ->
                            val selected = valid && fmt(p.lat) == fmt(latV!!) && fmt(p.lng) == fmt(lngV!!)
                            PlaceRow(p, selected,
                                onPick = { name = p.name; lat = fmt(p.lat); lng = fmt(p.lng) },
                                onDelete = { scope.launch { store.removePlace(p) } })
                        }
                    }
                }
            }

            Section("Realism") {
                LabeledSlider(
                    "Reported accuracy", "${accuracy.toInt()} m",
                    "How precise apps believe the fix is.", accuracy, 1f..50f
                ) { accuracy = it.toInt().toFloat() }
                LabeledSlider(
                    "Drift", if (jitter < 1f) "Off" else "${jitter.toInt()} m",
                    "Tiny movement around the point, like a real phone sitting still.", jitter, 0f..25f
                ) { jitter = it.toInt().toFloat() }
            }

            Text(
                "Works for every app while it is on, including ones that use Google Play services. " +
                    "Apps can see that the location is a test location.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (saveDialog) {
        var newName by remember { mutableStateOf(if (name == "Custom point") "" else name) }
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            title = { Text("Save place") },
            text = {
                OutlinedTextField(newName, { newName = it.take(40) }, singleLine = true, label = { Text("Name") })
            },
            confirmButton = {
                TextButton(enabled = newName.isNotBlank() && valid, onClick = {
                    val p = Place(newName.trim(), latV!!, lngV!!)
                    scope.launch { store.addPlace(p) }
                    name = p.name
                    saveDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton({ saveDialog = false }) { Text("Cancel") } }
        )
    }
}

private fun matchName(places: List<Place>, lat: String, lng: String): String {
    val a = lat.trim().toDoubleOrNull() ?: return "Custom point"
    val b = lng.trim().toDoubleOrNull() ?: return "Custom point"
    return places.firstOrNull { fmt(it.lat) == fmt(a) && fmt(it.lng) == fmt(b) }?.name ?: "Custom point"
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            title.uppercase(Locale.US),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            letterSpacing = 1.2.sp
        )
        content()
    }
}

@Composable
private fun Hero(
    live: Boolean, title: String, lat: Double?, lng: Double?,
    onCopy: () -> Unit, onMap: () -> Unit, actionsEnabled: Boolean,
) {
    val c = MaterialTheme.colorScheme
    val top by animateColorAsState(if (live) c.primaryContainer else c.surfaceContainerHigh, label = "top")
    val bottom by animateColorAsState(if (live) c.tertiaryContainer else c.surfaceContainer, label = "bottom")
    val ink = if (live) c.onPrimaryContainer else c.onSurface
    val accent = if (live) c.primary else c.outline

    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "p"
    )

    Box(
        Modifier
            .fillMaxWidth()
            .height(236.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(top, bottom)))
    ) {
        Canvas(Modifier.matchParentSize()) {
            val centre = Offset((size.width - 44.dp.toPx()) * 0.72f + 22.dp.toPx(), (size.height - 44.dp.toPx()) * 0.42f + 22.dp.toPx())
            val step = 26.dp.toPx()
            val grid = ink.copy(alpha = 0.06f)
            var x = centre.x % step
            while (x < size.width) { drawLine(grid, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
            var y = centre.y % step
            while (y < size.height) { drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f); y += step }
            // two "roads" so the grid reads as a map rather than graph paper
            val road = ink.copy(alpha = 0.10f)
            drawLine(road, Offset(0f, size.height * 0.78f), Offset(size.width, size.height * 0.18f), 7.dp.toPx(), StrokeCap.Round)
            drawLine(road, Offset(size.width * 0.38f, 0f), Offset(size.width * 0.95f, size.height), 5.dp.toPx(), StrokeCap.Round)

            val base = 22.dp.toPx()
            for (i in 1..3) drawCircle(accent.copy(alpha = 0.16f), base * i, centre, style = Stroke(1.5.dp.toPx()))
            if (live) {
                drawCircle(accent.copy(alpha = (1f - pulse) * 0.35f), base * (0.6f + pulse * 3f), centre)
            }
            drawCircle(accent.copy(alpha = 0.22f), base * 0.9f, centre)
        }

        Icon(
            Icons.Rounded.Place, null, tint = accent,
            modifier = Modifier.align(BiasAlignment(0.44f, -0.16f)).offset(y = (-18).dp).size(44.dp)
        )

        Row(
            Modifier.padding(16.dp).clip(CircleShape)
                .background(if (live) c.primary else c.surfaceContainerHighest)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (live) c.onPrimary else c.outline))
            Spacer(Modifier.width(8.dp))
            Text(
                if (live) "LIVE" else "OFF",
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                color = if (live) c.onPrimary else c.onSurfaceVariant,
                modifier = Modifier.testTag("status")
            )
        }

        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (lat != null && lng != null) "${fmt(lat)}, ${fmt(lng)}" else "Enter valid coordinates",
                    style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Monospace,
                    color = ink.copy(alpha = 0.8f), modifier = Modifier.testTag("coords")
                )
            }
            FilledTonalIconButton(onClick = onCopy, enabled = actionsEnabled) {
                Icon(Icons.Outlined.ContentCopy, "Copy coordinates")
            }
            Spacer(Modifier.width(4.dp))
            FilledTonalIconButton(onClick = onMap, enabled = actionsEnabled) {
                Icon(Icons.Outlined.Map, "View on map")
            }
        }
    }
}

@Composable
private fun SetupCard(devOn: Boolean, mockApp: Boolean, hasPerm: Boolean, onPerm: () -> Unit, onDev: () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("One-time setup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Step(hasPerm, "Allow location access", "Android requires it for the background service.",
                "Allow", onPerm)
            Step(devOn, "Turn on Developer options",
                "Settings → About phone → tap Build number 7 times.", "Open", onDev)
            Step(mockApp, "Choose Locus as mock location app",
                "Developer options → Select mock location app → Locus.", "Open", onDev, enabled = devOn)
        }
    }
}

@Composable
private fun Step(done: Boolean, title: String, hint: String, action: String, onClick: () -> Unit, enabled: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
            tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (!done) Text(hint, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f))
        }
        if (!done) FilledTonalButton(onClick = onClick, enabled = enabled) { Text(action) }
    }
}

@Composable
private fun CoordField(
    label: String, value: String, ok: Boolean, range: String, modifier: Modifier, onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || it == '.' || it == '-' }.take(12)) },
        label = { Text(label) },
        singleLine = true,
        isError = !ok,
        supportingText = { if (!ok) Text(range) },
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    )
}

@Composable
private fun PlaceRow(p: Place, selected: Boolean, onPick: () -> Unit, onDelete: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) c.primaryContainer.copy(alpha = 0.55f) else Color.Transparent)
            .clickable(onClick = onPick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Place, null, tint = if (selected) c.primary else c.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${fmt(p.lat)}, ${fmt(p.lng)}", style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace, color = c.onSurfaceVariant
            )
        }
        if (selected) Icon(Icons.Rounded.CheckCircle, "Selected", tint = c.primary)
        if (!p.builtIn) IconButton(onClick = onDelete) { Icon(Icons.Outlined.DeleteOutline, "Delete ${p.name}") }
    }
}

@Composable
private fun LabeledSlider(
    title: String, value: String, hint: String, v: Float,
    range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit,
) {
    Column {
        Row {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary)
        }
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value = v, onValueChange = onChange, valueRange = range)
    }
}
