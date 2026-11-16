package com.tiles.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiles.launcher.data.*
import kotlin.math.roundToInt

private const val COLS = 4

@Composable
fun StartScreen(vm: LauncherViewModel, accent: Color, dark: Boolean, openApps: () -> Unit) {
    val tiles by vm.tiles.collectAsStateWithLifecycle()
    val feed by vm.feed.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val editing by vm.editing.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val pos = remember(tiles) { pack(tiles, COLS) }
    val rowCount = remember(tiles) { rows(tiles, pos) }
    val density = LocalDensity.current
    var widthPx by remember { mutableIntStateOf(0) }
    val gapPx = with(density) { 8.dp.toPx() }
    val sidePx = with(density) { 12.dp.toPx() }
    val cellPx = if (widthPx == 0) 0f else (widthPx - 2 * sidePx - gapPx * (COLS - 1)) / COLS
    val cellDp = with(density) { cellPx.toDp() }

    // Drag state
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    // Entrance: staggered fly-in like WP's turnstile.
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    Box(Modifier.fillMaxSize().onSizeChanged { widthPx = it.width }
        .pointerInput(editing) { detectTapGestures(onTap = { if (editing) { vm.editing.value = false; vm.selected.value = null } }) }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(48.dp))
            Box(Modifier.fillMaxWidth().height(cellDp * rowCount + 8.dp * (rowCount - 1).coerceAtLeast(0) + 24.dp)) {
                tiles.forEachIndexed { index, t ->
                    val (c, r) = pos[t.id] ?: (0 to 0)
                    val target = IntOffset((sidePx + c * (cellPx + gapPx)).roundToInt(), (r * (cellPx + gapPx)).roundToInt())
                    val animated by animateIntOffsetAsState(target, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.8f), label = "pos")
                    val isDragging = dragId == t.id
                    val isSel = selected == t.id
                    val w = cellDp * t.size.w + 8.dp * (t.size.w - 1); val h = cellDp * t.size.h + 8.dp * (t.size.h - 1)
                    val enterX by animateFloatAsState(if (entered) 0f else 1f, tween(500, delayMillis = 40 * index, easing = FastOutSlowInEasing), label = "in")
                    val editScale by animateFloatAsState(if (editing && !isSel) 0.88f else 1f, label = "es")
                    val editAlpha by animateFloatAsState(if (editing && !isSel) 0.6f else 1f, label = "ea")

                    Box(
                        Modifier.offset { if (isDragging) target + IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) else animated }
                            .size(w, h).zIndex(if (isDragging || isSel) 2f else 0f)
                            .graphicsLayer {
                                translationX = enterX * size.width * 1.5f; rotationY = enterX * -60f; alpha = (1 - enterX) * editAlpha
                                scaleX = editScale * (if (isDragging) 1.05f else 1f); scaleY = scaleX; cameraDistance = 14f * this.density
                            }
                            .pointerInput(editing, t.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { vm.editing.value = true; vm.selected.value = t.id; dragId = t.id; dragOffset = Offset.Zero },
                                    onDrag = { ch, d -> ch.consume(); dragOffset += d },
                                    onDragEnd = {
                                        // Drop → find the tile under the drop centre and take its index.
                                        val cx = target.x + dragOffset.x + cellPx * t.size.w / 2; val cy = target.y + dragOffset.y + cellPx * t.size.h / 2
                                        val col = ((cx - sidePx) / (cellPx + gapPx)).toInt().coerceIn(0, COLS - 1); val row = (cy / (cellPx + gapPx)).toInt().coerceAtLeast(0)
                                        val under = tiles.indexOfFirst { o -> o.id != t.id && pos[o.id]?.let { (oc, orow) -> col in oc until oc + o.size.w && row in orow until orow + o.size.h } == true }
                                        val newIdx = if (under >= 0) under else if (row >= rowCount) tiles.lastIndex else index
                                        if (newIdx != index) vm.move(t.id, newIdx)
                                        dragId = null; dragOffset = Offset.Zero
                                    },
                                    onDragCancel = { dragId = null; dragOffset = Offset.Zero },
                                )
                            }
                            .pointerInput(editing, t.id) { detectTapGestures(onTap = {
                                if (editing) vm.selected.value = t.id else if (t.kind == TileKind.APP) vm.open(t.pkg)
                                else vm.repo.launch(if (t.kind == TileKind.CLOCK) (vm.repo.find("com.google.android.deskclock")?.pkg ?: "com.android.deskclock") else (vm.repo.find("com.google.android.calendar")?.pkg ?: "com.android.calendar"))
                            }) }
                            .tilt(!editing),
                    ) {
                        when (t.kind) {
                            TileKind.CLOCK -> ClockTile(accent, t.size)
                            TileKind.CALENDAR -> CalendarTile(accent, t.size)
                            TileKind.APP -> AppTile(t, vm.repo.label(t.pkg), vm.repo.icon(t.pkg), feed[t.pkg] ?: emptyList(), accent, settings.showLabels, dark)
                        }
                        if (isSel) {
                            EditButton(Icons.Filled.PushPin, Modifier.align(Alignment.TopEnd).offset(8.dp, (-8).dp)) { vm.unpin(t.id) }
                            EditButton(Icons.Filled.OpenInFull, Modifier.align(Alignment.BottomEnd).offset(8.dp, 8.dp)) { vm.resize(t.id) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(80.dp))
        }
        // Arrow to the app list (WP style), bottom-right.
        Box(Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 12.dp).size(40.dp)
            .background(if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f), androidx.compose.foundation.shape.CircleShape)
            .clickable(MutableInteractionSource(), null, onClick = openApps), Alignment.Center) {
            Icon(Icons.Filled.ArrowForward, "All apps", tint = if (dark) Color.White else Color.Black)
        }
        AnimatedVisibility(editing, Modifier.align(Alignment.BottomCenter)) {
            Text("tap a tile to edit · drag to move · tap empty space when done", Modifier.padding(bottom = 24.dp), color = if (dark) Color.White.copy(0.7f) else Color.Black.copy(0.6f), fontSize = 12.sp)
        }
    }
}
