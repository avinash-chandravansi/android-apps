package com.tommy.app.ui

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tommy.app.TommyApp
import com.tommy.app.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.TimeZone

data class InstalledApp(val label: String, val pkg: String)
data class Stats(val total: Int = 0, val passed: Int = 0, val muted: Int = 0)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val a = app as TommyApp
    private val dao = a.db.dao()
    private val repo = a.settings

    private val weekAgo get() = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
    private val tz get() = TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()

    val settings = repo.flow.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    val stats = combine(dao.total(0), dao.count(0, true), dao.count(0, false)) { t, p, m -> Stats(t, p, m) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Stats())
    val topApps = dao.topApps(0).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val latest = dao.latest(8).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val busiestHour = dao.busiestHour(0, tz).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Last 7 days, oldest first, zero-filled: Pair(passed, muted). */
    val trend = dao.perDay(weekAgo, tz).map { rows ->
        val today = (System.currentTimeMillis() + tz) / 86_400_000
        (today - 6..today).map { day ->
            rows.firstOrNull { it.day == day }?.let { it.passed to (it.total - it.passed) } ?: (0 to 0)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), List(7) { 0 to 0 })

    val query = MutableStateFlow("")
    val archivedOnly = MutableStateFlow(false)
    val filter = MutableStateFlow<Priority?>(null)

    val alerts = archivedOnly.flatMapLatest { dao.observe(it) }
        .combine(query) { l, q ->
            if (q.isBlank()) l else l.filter {
                it.appName.contains(q, true) || it.pkg.contains(q, true) ||
                    it.title.contains(q, true) || it.text.contains(q, true)
            }
        }
        .combine(filter) { l, f -> if (f == null) l else l.filter { it.priority == f } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val nanoStatus = MutableStateFlow("Checking…")
    fun refreshNano() = viewModelScope.launch { nanoStatus.value = a.pipeline.nano.status() }

    fun archive(id: Long, v: Boolean) = viewModelScope.launch { dao.archive(id, v) }
    fun delete(id: Long) = viewModelScope.launch { dao.delete(id) }
    fun clearAll() = viewModelScope.launch { dao.clear() }
    fun relabel(id: Long, p: Priority) = viewModelScope.launch { dao.setPriority(id, p) }

    fun update(f: (Settings) -> Settings) = viewModelScope.launch { repo.update(f) }

    val installed = MutableStateFlow<List<InstalledApp>>(emptyList())
    fun loadInstalled() = viewModelScope.launch(Dispatchers.IO) {
        val pm = a.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        installed.value = pm.queryIntentActivities(i, PackageManager.MATCH_ALL)
            .map { InstalledApp(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
    }

    fun labelFor(pkg: String) = installed.value.firstOrNull { it.pkg == pkg }?.label ?: pkg
}
