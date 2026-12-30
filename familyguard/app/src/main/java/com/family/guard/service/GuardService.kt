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
    private val settingsApps = setOf("com.android.settings", "com.google.android.packageinstaller", "com.android.packageinstaller",
        "com.google.android.permissioncontroller", "com.android.permissioncontroller", "com.miui.securitycenter", "com.samsung.android.packageinstaller",
        "com.motorola.securityhub", "com.coloros.safecenter", "com.oplus.safecenter")
    /** Words that, next to this app's name, mean "a page that can switch the guard off". */
    private val dangerWords = listOf("uninstall", "force stop", "deactivate", "device admin", "remove", "turn off", "stop", "disable", "clear data", "clear storage",
        "अनइंस्टॉल", "बंद करें", "हटाएं")

    override fun onServiceConnected() { store = Store(this); Sync.schedule(this) }
    override fun onInterrupt() {}
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy() }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        val now = System.currentTimeMillis()
        val windowChanged = e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        // Content events are very frequent: look at them only for browsers and settings, a few times a second at most.
        if (!windowChanged) { if (pkg !in browsers && pkg !in settingsApps) return; if (now - lastContentCheck < 350) return; lastContentCheck = now }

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

        if (pkg in settingsApps && store.setupDone && now > store.parentUntil && looksLikeOurOffSwitch()) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            startActivity(Intent(this, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("guard", true))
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

    /** True when the screen shows this app's name together with an off / uninstall control. */
    private fun looksLikeOurOffSwitch(): Boolean {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return false
        val name = getString(R.string.app_name).lowercase()
        var sawName = false; var sawDanger = false; var seen = 0
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || seen++ > 400 || (sawName && sawDanger)) return
            val t = (n.text ?: n.contentDescription)?.toString()?.lowercase()
            if (!t.isNullOrEmpty()) {
                if (name in t) sawName = true
                if (dangerWords.any { it in t } || "use $name" in t || "$name shortcut" in t) sawDanger = true   // "Use Family Guard" is the on/off switch
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        return sawName && sawDanger
    }
}
