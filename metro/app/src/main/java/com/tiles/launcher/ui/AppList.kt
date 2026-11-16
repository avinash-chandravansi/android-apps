package com.tiles.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiles.launcher.data.AppInfo
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppList(vm: LauncherViewModel, accent: Color, dark: Boolean, openSettings: () -> Unit) {
    val apps by vm.apps.collectAsStateWithLifecycle()
    val tiles by vm.tiles.collectAsStateWithLifecycle()
    val fg = if (dark) Color.White else Color.Black
    var q by remember { mutableStateOf("") }
    var jump by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<AppInfo?>(null) }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val filtered = remember(apps, q) { if (q.isBlank()) apps else apps.filter { it.label.contains(q, true) } }
    // Build rows: letter headers + apps, like WP's grouped list.
    val rows = remember(filtered, q) {
        if (q.isNotBlank()) filtered.map { "app" to it } else buildList<Pair<String, Any>> {
            var last = ""
            filtered.forEach { a -> val l = a.label.first().let { if (it.isLetter()) it.uppercaseChar().toString() else "#" }; if (l != last) { add("hdr" to l); last = l }; add("app" to a) }
        }
    }
    val headerIndex = remember(rows) { rows.withIndex().filter { it.value.first == "hdr" }.associate { it.value.second as String to it.index } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height(44.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).background(if (dark) Color.White.copy(0.1f) else Color.Black.copy(0.06f)).padding(12.dp)) {
                    if (q.isEmpty()) Text("search apps", color = fg.copy(0.5f), fontSize = 16.sp)
                    BasicTextField(q, { q = it }, singleLine = true, textStyle = TextStyle(color = fg, fontSize = 16.sp), cursorBrush = SolidColor(accent))
                }
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Filled.Settings, "Settings", tint = fg, modifier = Modifier.size(28.dp).clickable(onClick = openSettings))
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 80.dp)) {
                items(rows.size) { i ->
                    val (kind, v) = rows[i]
                    if (kind == "hdr") Box(Modifier.padding(16.dp, 14.dp, 0.dp, 6.dp).size(44.dp).background(accent).clickable { jump = true }, Alignment.BottomStart) {
                        Text((v as String).lowercase(), Modifier.padding(start = 6.dp, bottom = 2.dp), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Light)
                    } else {
                        val a = v as AppInfo
                        Row(Modifier.fillMaxWidth().combinedClickable(onClick = { vm.open(a.pkg) }, onLongClick = { menuFor = a }).padding(16.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(46.dp).background(accent), Alignment.Center) { vm.repo.icon(a.pkg)?.let { Image(it, null, Modifier.size(30.dp)) } }
                            Spacer(Modifier.width(12.dp))
                            Text(a.label, color = fg, fontSize = 20.sp, fontWeight = FontWeight.Light, maxLines = 1)
                        }
                    }
                }
            }
        }

        if (jump) Box(Modifier.fillMaxSize().background((if (dark) Color.Black else Color.White).copy(0.92f)).clickable { jump = false }) {
            LazyVerticalGrid(GridCells.Fixed(4), Modifier.align(Alignment.Center).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("#") + ('A'..'Z').map { it.toString() }) { l ->
                    val has = headerIndex.containsKey(l)
                    Box(Modifier.aspectRatio(1f).background(if (has) accent else (if (dark) Color.White.copy(0.08f) else Color.Black.copy(0.06f)))
                        .clickable(enabled = has) { jump = false; scope.launch { state.animateScrollToItem(headerIndex[l] ?: 0) } }, Alignment.BottomStart) {
                        Text(l.lowercase(), Modifier.padding(6.dp), color = if (has) Color.White else fg.copy(0.3f), fontSize = 24.sp, fontWeight = FontWeight.Light)
                    }
                }
            }
        }

        menuFor?.let { a ->
            val pinned = tiles.any { it.pkg == a.pkg }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(0.5f)).clickable { menuFor = null }) {
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(if (dark) Color(0xFF1F1F1F) else Color.White).padding(16.dp, 12.dp, 16.dp, 32.dp)) {
                    Text(a.label, color = fg, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
                    MenuItem(if (pinned) "unpin from start" else "pin to start", fg) { if (pinned) vm.unpin(tiles.first { it.pkg == a.pkg }.id) else vm.pin(a.pkg); menuFor = null }
                    MenuItem("app info", fg) { vm.repo.run { val i = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${a.pkg}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK); (vm.getApplication() as android.content.Context).startActivity(i) }; menuFor = null }
                    MenuItem("uninstall", fg) { (vm.getApplication() as android.content.Context).startActivity(android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.parse("package:${a.pkg}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); menuFor = null }
                }
            }
        }
    }
}

@Composable private fun MenuItem(t: String, fg: Color, onClick: () -> Unit) = Text(t, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), color = fg, fontSize = 20.sp, fontWeight = FontWeight.Light)
