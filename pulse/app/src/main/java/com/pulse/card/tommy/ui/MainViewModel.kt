package com.pulse.card.tommy.ui

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pulse.card.App
import com.pulse.card.tommy.data.*
import com.pulse.card.tommy.service.DigestWorker
import com.pulse.card.tommy.service.SnoozeWorker
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.util.TimeZone

data class InstalledApp(val label: String, val pkg: String)
data class Stats(val total: Int = 0, val passed: Int = 0, val muted: Int = 0)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val a = app as App
    private val dao = a.db.dao()
    private val actions = a.db.actions()
    private val memory = a.db.memory()
    private val repo = a.settings

    private fun daysAgo(d: Int) = System.currentTimeMillis() - d * 86_400_000L
    private val tz get() = TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
    private fun <T> Flow<T>.state(init: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), init)

    val settings = repo.flow.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    // Today
    private val todayStart get() = run { val t = (System.currentTimeMillis() + tz) / 86_400_000 * 86_400_000 - tz; t }
    val today = combine(dao.total(todayStart), dao.count(todayStart, true), dao.count(todayStart, false)) { t, p, m -> Stats(t, p, m) }.state(Stats())
    val week = combine(dao.total(daysAgo(7)), dao.count(daysAgo(7), true), dao.count(daysAgo(7), false)) { t, p, m -> Stats(t, p, m) }.state(Stats())
    val byPriority = dao.byPriority(daysAgo(7)).state(emptyList())
    val topApps = dao.topApps(daysAgo(7), 8).state(emptyList())
    val latest = dao.latest(6).state(emptyList())
    val perHour = dao.perHour(daysAgo(7), tz).map { rows -> IntArray(24) { h -> rows.firstOrNull { it.h == h }?.n ?: 0 } }.state(IntArray(24))
    val trend = dao.perDay(daysAgo(7), tz).map { rows ->
        val today = (System.currentTimeMillis() + tz) / 86_400_000
        (today - 6..today).map { d -> rows.firstOrNull { it.day == d }?.let { it.passed to (it.total - it.passed) } ?: (0 to 0) }
    }.state(List(7) { 0 to 0 })

    // Inbox
    val query = MutableStateFlow("")
    val archivedOnly = MutableStateFlow(false)
    val filter = MutableStateFlow<Priority?>(null)
    val mutedOnly = MutableStateFlow(false)
    val alerts = archivedOnly.flatMapLatest { dao.observe(it) }
        .combine(query) { l, q -> if (q.isBlank()) l else l.filter { listOf(it.appName, it.pkg, it.title, it.text).any { f -> f.contains(q, true) } } }
        .combine(filter) { l, f -> if (f == null) l else l.filter { it.priority == f } }
        .combine(mutedOnly) { l, m -> if (m) l.filter { !it.passed } else l }
        .state(emptyList())

    // Actions
    val showDone = MutableStateFlow(false)
    val actionList = showDone.flatMapLatest { actions.observe(it) }.state(emptyList())
    val pendingActions = actions.pending().state(0)
    fun setDone(id: Long, v: Boolean) = viewModelScope.launch { actions.setDone(id, v) }
    fun deleteAction(id: Long) = viewModelScope.launch { actions.delete(id) }
    fun clearDone() = viewModelScope.launch { actions.clearDone() }

    // Memory
    val memories = memory.observe().state(emptyList())
    fun forget(m: MemoryEntity) = viewModelScope.launch { memory.delete(m.pkg, m.key) }
    fun forgetAll() = viewModelScope.launch { memory.clear() }

    val nanoStatus = MutableStateFlow("Checking…")
    fun refreshNano() = viewModelScope.launch { nanoStatus.value = a.pipeline.nano.status() }

    fun archive(id: Long, v: Boolean) = viewModelScope.launch { dao.archive(id, v) }
    fun delete(id: Long) = viewModelScope.launch { dao.delete(id) }
    fun clearAll() = viewModelScope.launch { dao.clear() }
    fun snooze(id: Long, minutes: Int) = viewModelScope.launch {
        val at = System.currentTimeMillis() + minutes * 60_000L
        dao.snooze(id, at); SnoozeWorker.scheduleAt(a, at)
    }
    /** Relabel + teach Tommy so the same app/sender gets this priority next time. */
    fun relabel(al: AlertEntity, p: Priority) = viewModelScope.launch {
        dao.setPriority(al.id, p)
        if (settings.value.learn) memory.put(MemoryEntity(al.pkg, al.title.trim().lowercase().take(60), p, System.currentTimeMillis()))
    }

    fun update(f: (Settings) -> Settings) = viewModelScope.launch {
        repo.update(f)
        val s = repo.current()
        DigestWorker.schedule(a, s.digestHours, s.digestEnabled)
    }

    val installed = MutableStateFlow<List<InstalledApp>>(emptyList())
    fun loadInstalled() = viewModelScope.launch(Dispatchers.IO) {
        val pm = a.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        installed.value = pm.queryIntentActivities(i, PackageManager.MATCH_ALL)
            .map { InstalledApp(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
    }
    fun labelFor(pkg: String) = installed.value.firstOrNull { it.pkg == pkg }?.label ?: pkg

    /** Export last 30 days as CSV and return a share intent. */
    suspend fun exportCsv(): Intent = withContext(Dispatchers.IO) {
        val rows = dao.since(daysAgo(30))
        val dir = File(a.cacheDir, "export").apply { mkdirs() }
        val f = File(dir, "tommy-alerts.csv")
        fun q(s: String) = "\"" + s.replace("\"", "\"\"").replace("\n", " ") + "\""
        f.writeText(buildString {
            appendLine("time,app,package,priority,passed,source,title,text")
            rows.forEach { appendLine(listOf(java.util.Date(it.time).toString(), it.appName, it.pkg, it.priority.name, it.passed.toString(), it.source.name, it.title, it.text).joinToString(",") { v -> q(v) }) }
        })
        val uri = FileProvider.getUriForFile(a, "com.pulse.card.files", f)
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Export alerts")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
