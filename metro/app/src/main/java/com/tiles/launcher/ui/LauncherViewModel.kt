package com.tiles.launcher.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tiles.launcher.App
import com.tiles.launcher.data.*
import com.tiles.launcher.service.LiveFeed
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    private val a = app as App
    val repo = a.apps
    val apps = repo.apps
    val feed = LiveFeed.feed
    val listenerConnected = LiveFeed.connected

    val settings = a.prefs.flow.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    /** Tiles as shown; null until loaded. Falls back to defaults on first run. */
    val tiles: StateFlow<List<Tile>> = combine(a.prefs.flow, apps) { s, list ->
        val t = s.tiles ?: if (list.isNotEmpty()) repo.defaultTiles().also { d -> viewModelScope.launch { a.prefs.update { it.copy(tiles = d) } } } else emptyList()
        t.filter { it.kind != TileKind.APP || list.any { ap -> ap.pkg == it.pkg } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val editing = MutableStateFlow(false)
    val selected = MutableStateFlow<String?>(null)   // tile id in edit mode

    private fun save(t: List<Tile>) = viewModelScope.launch { a.prefs.update { it.copy(tiles = t) } }
    fun setTiles(t: List<Tile>) = save(t)
    fun pin(pkg: String) { if (tiles.value.none { it.pkg == pkg }) save(tiles.value + Tile(UUID.randomUUID().toString(), pkg, TileSize.MEDIUM)) }
    fun unpin(id: String) { save(tiles.value.filter { it.id != id }); if (selected.value == id) selected.value = null }
    fun resize(id: String) = save(tiles.value.map { if (it.id == id) it.copy(size = it.size.next()) else it })
    fun move(id: String, toIndex: Int) {
        val l = tiles.value.toMutableList(); val i = l.indexOfFirst { it.id == id }; if (i < 0) return
        val t = l.removeAt(i); l.add(toIndex.coerceIn(0, l.size), t); save(l)
    }
    fun open(pkg: String) { LiveFeed.clear(pkg); repo.launch(pkg) }
    fun setAccent(a: String) = viewModelScope.launch { this@LauncherViewModel.a.prefs.update { it.copy(accent = a) } }
    fun setDark(d: Boolean) = viewModelScope.launch { a.prefs.update { it.copy(dark = d) } }
    fun setLabels(v: Boolean) = viewModelScope.launch { a.prefs.update { it.copy(showLabels = v) } }
}
