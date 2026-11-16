package com.tiles.launcher.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tiles.launcher.data.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*
import kotlin.random.Random

/** Windows Phone tilt: the tile rotates toward where you press it. */
fun Modifier.tilt(enabled: Boolean = true): Modifier = composed {
    var rx by remember { mutableFloatStateOf(0f) }; var ry by remember { mutableFloatStateOf(0f) }; var pressed by remember { mutableStateOf(false) }
    val ax by animateFloatAsState(if (pressed) rx else 0f, spring(stiffness = Spring.StiffnessMedium), label = "rx")
    val ay by animateFloatAsState(if (pressed) ry else 0f, spring(stiffness = Spring.StiffnessMedium), label = "ry")
    val sc by animateFloatAsState(if (pressed) 0.96f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "sc")
    this.graphicsLayer { rotationX = ax; rotationY = ay; scaleX = sc; scaleY = sc; cameraDistance = 12f * this.density }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val d = awaitFirstDown(requireUnconsumed = false)
                val nx = (d.position.x / size.width - 0.5f) * 2; val ny = (d.position.y / size.height - 0.5f) * 2
                ry = nx * 10f; rx = -ny * 10f; pressed = true
                waitForUpOrCancellation(); pressed = false
            }
        }
}

@Composable
fun AppTile(tile: Tile, label: String, icon: ImageBitmap?, notifs: List<Notif>, accent: Color, showLabel: Boolean, dark: Boolean) {
    val size = tile.size
    Box(Modifier.fillMaxSize().background(accent).clipToBounds()) {
        if (notifs.isEmpty() || size == TileSize.SMALL) IconFace(label, icon, size, showLabel, notifs.size)
        else LiveFlip(tile.id, notifs, front = { IconFace(label, icon, size, showLabel, notifs.size) }) { n -> NotifFace(label, icon, n, size, notifs.size) }
    }
}

@Composable
private fun IconFace(label: String, icon: ImageBitmap?, size: TileSize, showLabel: Boolean, count: Int) = Box(Modifier.fillMaxSize()) {
    val iconSize = when (size) { TileSize.SMALL -> 34.dp; TileSize.MEDIUM -> 64.dp; TileSize.WIDE -> 72.dp }
    if (icon != null) Image(icon, label, Modifier.size(iconSize).align(Alignment.Center))
    if (showLabel && size != TileSize.SMALL) Text(label, Modifier.align(Alignment.BottomStart).padding(8.dp, 0.dp, 8.dp, 6.dp), color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (count > 0) Text("$count", Modifier.align(Alignment.BottomEnd).padding(10.dp, 0.dp, 10.dp, 4.dp), color = Color.White, fontSize = if (size == TileSize.SMALL) 16.sp else 26.sp, fontWeight = FontWeight.Light)
}

@Composable
private fun NotifFace(label: String, icon: ImageBitmap?, n: Notif, size: TileSize, count: Int) = Column(Modifier.fillMaxSize().padding(10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Image(icon, null, Modifier.size(22.dp)); Spacer(Modifier.width(6.dp))
        Text(n.title.ifBlank { label }, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(SimpleDateFormat("h:mm", Locale.getDefault()).format(Date(n.time)), color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp)
    }
    Spacer(Modifier.height(4.dp))
    Text(n.text, color = Color.White, fontSize = if (size == TileSize.WIDE) 15.sp else 13.sp, lineHeight = if (size == TileSize.WIDE) 19.sp else 16.sp,
        maxLines = if (size == TileSize.WIDE) 3 else 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f)); if (count > 1) Text("$count", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Light)
    }
}

/**
 * Live-tile flip: periodically rotates on X to reveal the next face, like Windows Phone.
 * Cycles front → notif 1 → notif 2 … → front, each tile on its own random cadence.
 */
@Composable
fun LiveFlip(key: String, notifs: List<Notif>, front: @Composable () -> Unit, back: @Composable (Notif) -> Unit) {
    val faces = notifs.size + 1
    var face by remember(key) { mutableIntStateOf(0) }
    val rot = remember(key) { Animatable(0f) }
    LaunchedEffect(key, faces) {
        delay(Random(key.hashCode()).nextLong(1500, 5000))
        while (true) {
            rot.animateTo(90f, tween(260, easing = FastOutLinearInEasing))
            face = (face + 1) % faces
            rot.snapTo(-90f)
            rot.animateTo(0f, tween(320, easing = LinearOutSlowInEasing))
            delay(Random.nextLong(5000, 11000))
        }
    }
    Box(Modifier.fillMaxSize().graphicsLayer { rotationX = rot.value; cameraDistance = 10f * this.density; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.5f) }) {
        if (face == 0) front() else back(notifs[(face - 1).coerceIn(0, notifs.lastIndex)])
    }
}

@Composable
fun ClockTile(accent: Color, size: TileSize) {
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { now = Date(); delay(1000) } }
    Box(Modifier.fillMaxSize().background(accent)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(SimpleDateFormat("h:mm", Locale.getDefault()).format(now), color = Color.White, fontSize = if (size == TileSize.SMALL) 20.sp else 44.sp, fontWeight = FontWeight.Light)
            if (size != TileSize.SMALL) Text(SimpleDateFormat("a", Locale.getDefault()).format(now).lowercase(), color = Color.White, fontSize = 14.sp)
        }
        if (size != TileSize.SMALL) Text("Clock", Modifier.align(Alignment.BottomStart).padding(8.dp, 0.dp, 8.dp, 6.dp), color = Color.White, fontSize = 13.sp)
    }
}

@Composable
fun CalendarTile(accent: Color, size: TileSize) {
    val now = remember { Date() }
    Box(Modifier.fillMaxSize().background(accent)) {
        if (size == TileSize.SMALL) Text(SimpleDateFormat("d", Locale.getDefault()).format(now), Modifier.align(Alignment.Center), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Light)
        else Column(Modifier.padding(10.dp)) {
            Text(SimpleDateFormat("EEEE", Locale.getDefault()).format(now), color = Color.White, fontSize = 15.sp)
            Text(SimpleDateFormat("d", Locale.getDefault()).format(now), color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Light, lineHeight = 50.sp)
            Text(SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(now), color = Color.White, fontSize = 13.sp)
        }
        if (size != TileSize.SMALL) Text("Calendar", Modifier.align(Alignment.BottomStart).padding(8.dp, 0.dp, 8.dp, 6.dp), color = Color.White, fontSize = 13.sp)
    }
}

/** Little round WP-style edit buttons. */
@Composable
fun EditButton(icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.size(30.dp).background(Color.White, androidx.compose.foundation.shape.CircleShape).pointerInput(Unit) { detectTapGesturesSimple(onClick) }, Alignment.Center) {
        Icon(icon, null, tint = Color.Black, modifier = Modifier.size(18.dp))
    }

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectTapGesturesSimple(onTap: () -> Unit) = awaitEachGesture {
    awaitFirstDown().consume(); val up = waitForUpOrCancellation(); if (up != null) { up.consume(); onTap() }
}
