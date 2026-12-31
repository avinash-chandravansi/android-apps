package com.family.guard.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.family.guard.R
import com.family.guard.core.Rules
import com.family.guard.core.Store
import com.family.guard.core.Sync
import com.family.guard.ui.LockActivity

/**
 * Watches which app is in front. A blocked app (or a blocked site in a browser) is replaced by the
 * "blocked" screen. It also keeps people out of the settings pages that would switch this app off,
 * unless a parent has just entered the password.
 */
class GuardService : AccessibilityService() {
    private lateinit var store: Store
    private val handler = Handler(Looper.getMainLooper())
    private var front: String? = null          // the listed app currently open (allowed for now)
    private var lastContentCheck = 0L

    private val browsers = mapOf(
        "com.android.chrome" to "com.android.chrome:id/url_bar", "com.brave.browser" to "com.brave.browser:id/url_bar",
        "com.microsoft.emmx" to "com.microsoft.emmx:id/url_bar", "org.mozilla.firefox" to "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
        "com.sec.android.app.sbrowser" to "com.sec.android.app.sbrowser:id/location_bar_edit_text", "com.opera.browser" to "com.opera.browser:id/url_field",
        "com.duckduckgo.mobile.android" to "com.duckduckgo.mobile.android:id/omnibarTextInput", "com.vivaldi.browser" to "com.vivaldi.browser:id/url_bar",
    )
    /** Apps whose screens can switch the guard off: system settings, installers, and phone makers' own security apps. */
    private val settingsApps = setOf("com.android.settings", "com.google.android.packageinstaller", "com.android.packageinstaller",
        "com.google.android.permissioncontroller", "com.android.permissioncontroller", "com.samsung.android.packageinstaller",
        "com.miui.securitycenter", "com.motorola.securityhub", "com.coloros.safecenter", "com.oplus.safecenter", "com.oplus.securitypermission",
        // Vivo / iQOO (Funtouch OS, OriginOS)
        "com.vivo.permissionmanager", "com.iqoo.secure", "com.vivo.settings", "com.vivo.safecenter", "com.vivo.abe", "com.vivo.appfilter", "com.bbk.account")
    private val settingsHints = listOf("settings", "packageinstaller", "permissioncontroller", "permissionmanager", "securitycenter", "safecenter", "iqoo.secure")
    private fun settingsLike(pkg: String) = pkg in settingsApps || settingsHints.any { it in pkg }
    private fun launcherLike(pkg: String) = "launcher" in pkg || pkg == "com.bbk.launcher2"

    /** Words that, next to this app's name, mean "a page that can switch the guard off". English plus Hindi. */
    private val dangerWords = listOf("uninstall", "force stop", "deactivate", "device admin", "remove", "turn off", "stop", "disable", "clear data", "clear storage", "delete",
        "अनइंस्टॉल", "बंद करें", "हटाएं", "हटाएँ", "निष्क्रिय", "रोकें", "फ़ोर्स स्टॉप", "डिवाइस एडमिन", "डिवाइस व्यवस्थापक", "मिटाएं")
    /** Screen names (Android's own) for those pages: these work in every language. */
    private val dangerClasses = listOf("deviceadmin", "uninstall", "installedappdetails", "appinfo", "toggleaccessibility", "accessibilitydetails", "appdetails", "manageapplications.appinfo")
    /** Button / switch ids used on those pages: also language-independent. */
    private val dangerIds = listOf("uninstall", "force_stop", "forcestop", "deactivate", "remove_admin", "admin", "clear_data", "main_switch", "switch_bar", "switch_widget", "disable")

    override fun onServiceConnected() { store = Store(this); Sync.schedule(this); com.family.guard.core.Owner.protect(this, store.blockReset) }
    override fun onInterrupt() {}
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy() }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        val now = System.currentTimeMillis()
        val windowChanged = e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        // Content events are very frequent: look at them only for browsers and settings, a few times a second at most.
        val isSettings = settingsLike(pkg); val isLauncher = launcherLike(pkg)
        if (!windowChanged) { if (pkg !in browsers && !isSettings && !isLauncher) return; if (now - lastContentCheck < 350) return; lastContentCheck = now }
        store.serviceSeenAt = now

        val policy = store.policy()
        if (pkg in policy.apps) {
            if (Rules.isBlocked(policy, pkg, now)) { block(pkg); return }
            // Allowed right now: keep an eye on it (the schedule may start, or the control page may change).
            if (windowChanged) { front = pkg; watch(); if (store.controlUrl.isNotBlank() && now - store.remoteAt > 2 * 60_000) Sync.soon(this) }
            return
        }
        if (windowChanged && pkg !in browsers) front = null

        browsers[pkg]?.let { id ->
            if (!Rules.blockingNow(policy, now)) return
            val url = runCatching { rootInActiveWindow?.findAccessibilityNodeInfosByViewId(id)?.firstOrNull()?.text?.toString() }.getOrNull() ?: return
            Rules.siteApp(policy, url)?.let { block(it) }
            return
        }

        if ((isSettings || isLauncher) && store.setupDone) {
            val unlocked = now <= store.parentUntil
            val cls = e.className?.toString().orEmpty()
            val why = when {
                isSettings && store.lockSettings -> "whole Settings app is locked"
                else -> offSwitchReason(cls, smallWindowOnly = isLauncher)
            }
            if (isSettings && windowChanged) store.diag("${if (why != null) (if (unlocked) "SEEN(unlocked)" else "LOCKED") else "passed"} | $pkg | ${cls.substringAfterLast('.')} | ${why ?: lastScan}")
            if (why != null && !unlocked) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                startActivity(Intent(this, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("guard", true))
            }
        }
    }

    private fun block(pkg: String) {
        front = null
        performGlobalAction(GLOBAL_ACTION_HOME)
        startActivity(Intent(this, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("pkg", pkg))
    }

    /** While a listed app is open and allowed, re-check twice a minute so it closes when blocking starts. */
    private val tick = object : Runnable { override fun run() {
        val pkg = front ?: return
        if (rootInActiveWindow?.packageName?.toString() != pkg) { front = null; return }
        if (Rules.isBlocked(store.policy(), pkg, System.currentTimeMillis())) block(pkg) else handler.postDelayed(this, 30_000)
    } }
    private fun watch() { handler.removeCallbacks(tick); handler.postDelayed(tick, 30_000) }

    private var lastScan = ""

    /**
     * Why this screen can switch the guard off, or null. It must show this app's name, plus one of:
     * a known screen class, a known button/switch id, or an off/uninstall word. Launchers only count
     * when the window is a small dialog (e.g. "Uninstall Family Guard?"), not the whole home screen.
     */
    private fun offSwitchReason(className: String, smallWindowOnly: Boolean): String? {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        val name = getString(R.string.app_name).lowercase()
        var sawName = false; var word: String? = null; var id: String? = null; var seen = 0
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || seen++ > 500) return
            val t = (n.text ?: n.contentDescription)?.toString()?.lowercase()
            if (!t.isNullOrEmpty()) {
                if (name in t) sawName = true
                if (word == null) word = dangerWords.firstOrNull { it in t } ?: (if ("use $name" in t || "$name shortcut" in t) "use $name" else null)
            }
            if (id == null) n.viewIdResourceName?.substringAfter('/')?.lowercase()?.let { rid -> id = dangerIds.firstOrNull { it in rid } }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        val cls = dangerClasses.firstOrNull { it in className.lowercase() }
        lastScan = "name=${if (sawName) "yes" else "no"} word=${word ?: "-"} id=${id ?: "-"} class=${cls ?: "-"} nodes=$seen"
        if (!sawName) return null
        if (smallWindowOnly && seen > 45) return null
        return when { cls != null -> "screen $cls"; word != null -> "word “$word”"; id != null -> "control $id"; else -> null }
    }
}
