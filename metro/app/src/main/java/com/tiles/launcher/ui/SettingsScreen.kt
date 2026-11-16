package com.tiles.launcher.ui

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiles.launcher.data.Accents

fun listenerEnabled(c: android.content.Context) = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners")?.contains(c.packageName) == true
fun isDefaultLauncher(c: android.content.Context): Boolean {
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    return c.packageManager.resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == c.packageName
}

@Composable
fun SettingsScreen(vm: LauncherViewModel, accent: Color, dark: Boolean, back: () -> Unit) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val connected by vm.listenerConnected.collectAsStateWithLifecycle()
    val fg = if (dark) Color.White else Color.Black
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Spacer(Modifier.height(36.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.ArrowBack, "Back", tint = fg, modifier = Modifier.clickable(onClick = back)); Spacer(Modifier.width(12.dp))
            Text("SETTINGS", color = fg, fontSize = 14.sp, letterSpacing = 2.sp)
        }
        Text("start + theme", color = fg, fontSize = 40.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(vertical = 12.dp))

        Label("Make Metro your home screen", fg)
        val isDefault = isDefaultLauncher(ctx)
        Text(if (isDefault) "Metro is the default launcher" else "Press Home after choosing Metro", color = fg.copy(0.6f), fontSize = 13.sp)
        MetroButton(if (isDefault) "default launcher ✓" else "set as default", accent) {
            if (Build.VERSION.SDK_INT >= 29) { val rm = ctx.getSystemService(RoleManager::class.java); if (rm.isRoleAvailable(RoleManager.ROLE_HOME)) ctx.startActivity(rm.createRequestRoleIntent(RoleManager.ROLE_HOME)) }
            else ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        }

        Label("Live tiles", fg)
        Text(if (connected) "Notification access on · tiles are live" else "Grant notification access so tiles show messages", color = fg.copy(0.6f), fontSize = 13.sp)
        MetroButton(if (listenerEnabled(ctx)) "notification access ✓" else "grant notification access", accent) { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }

        Label("Background", fg)
        Row { listOf(true to "dark", false to "light").forEach { (d, l) -> Row(Modifier.clickable { vm.setDark(d) }.padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(s.dark == d, { vm.setDark(d) }, colors = RadioButtonDefaults.colors(selectedColor = accent)); Text(l, color = fg, fontSize = 18.sp) } } }

        Row(verticalAlignment = Alignment.CenterVertically) { Text("Show app names on tiles", color = fg, fontSize = 16.sp, modifier = Modifier.weight(1f)); Switch(s.showLabels, { vm.setLabels(it) }, colors = SwitchDefaults.colors(checkedTrackColor = accent)) }

        Label("Accent colour", fg)
        LazyVerticalGrid(GridCells.Fixed(5), Modifier.height(260.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Accents) { (name, c) ->
                Box(Modifier.aspectRatio(1f).background(c).clickable { vm.setAccent(name) }, Alignment.Center) { if (s.accent == name) Icon(Icons.Filled.Check, null, tint = Color.White) }
            }
        }
        Text("Tip: long-press a tile to move, resize or unpin it. Long-press an app in the list to pin it.", color = fg.copy(0.6f), fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp))
        Spacer(Modifier.height(48.dp))
    }
}

@Composable private fun Label(t: String, fg: Color) = Text(t, color = fg, fontSize = 20.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(top = 20.dp, bottom = 6.dp))
@Composable private fun MetroButton(t: String, accent: Color, onClick: () -> Unit) =
    Box(Modifier.padding(top = 8.dp).background(accent).clickable(onClick = onClick).padding(18.dp, 10.dp)) { Text(t, color = Color.White, fontSize = 16.sp) }
