package com.tiles.launcher.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.ConcurrentHashMap

class AppRepo(private val ctx: Context) {
    val apps = MutableStateFlow<List<AppInfo>>(emptyList())
    private val icons = ConcurrentHashMap<String, ImageBitmap>()

    init {
        refresh()
        ctx.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { icons.clear(); refresh() }
        }, IntentFilter().apply { addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package") })
    }

    fun refresh() {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps.value = pm.queryIntentActivities(i, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != ctx.packageName }
            .map { AppInfo(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.activityInfo.name) }
            .distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
    }

    fun find(pkg: String) = apps.value.firstOrNull { it.pkg == pkg }
    fun label(pkg: String) = find(pkg)?.label ?: pkg.substringAfterLast('.')

    fun icon(pkg: String): ImageBitmap? = icons[pkg] ?: runCatching {
        val d: Drawable = ctx.packageManager.getApplicationIcon(pkg)
        d.toBitmap(192, 192).asImageBitmap().also { icons[pkg] = it }
    }.getOrNull()

    fun launch(pkg: String) {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** First-run start screen: well-known apps if installed. */
    fun defaultTiles(): List<Tile> {
        fun t(pkgs: List<String>, size: TileSize) = pkgs.firstOrNull { find(it) != null }?.let { Tile(java.util.UUID.randomUUID().toString(), it, size) }
        return listOfNotNull(
            t(listOf("com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer"), TileSize.MEDIUM),
            t(listOf("com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms"), TileSize.MEDIUM),
            t(listOf("com.whatsapp"), TileSize.WIDE),
            t(listOf("com.instagram.android"), TileSize.MEDIUM),
            t(listOf("com.google.android.gm"), TileSize.MEDIUM),
            Tile(java.util.UUID.randomUUID().toString(), "clock", TileSize.MEDIUM, TileKind.CLOCK),
            Tile(java.util.UUID.randomUUID().toString(), "calendar", TileSize.MEDIUM, TileKind.CALENDAR),
            t(listOf("com.android.chrome", "org.mozilla.firefox"), TileSize.SMALL),
            t(listOf("com.google.android.GoogleCamera", "com.android.camera", "com.sec.android.app.camera"), TileSize.SMALL),
            t(listOf("com.google.android.apps.photos"), TileSize.SMALL),
            t(listOf("com.android.settings"), TileSize.SMALL),
            t(listOf("com.google.android.youtube"), TileSize.WIDE),
            t(listOf("com.google.android.apps.maps"), TileSize.MEDIUM),
            t(listOf("com.spotify.music", "com.google.android.apps.youtube.music"), TileSize.MEDIUM),
            t(listOf("com.whatsapp.w4b"), TileSize.MEDIUM),
            t(listOf("org.telegram.messenger"), TileSize.MEDIUM),
            t(listOf("com.snapchat.android"), TileSize.SMALL),
            t(listOf("com.twitter.android"), TileSize.SMALL),
        )
    }
}
