package com.pulse.card.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Needed for the full-page urgent popup (shown through a full-screen notification).
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        setContent {
            val state by Store.state.collectAsState()
            WatchApp(
                state,
                onSeen = { Store.dismissSlide(it.id); Cards.refreshAll(this); Link.send(this, "/pulse/seen", it.id) },
                onDone = { Store.dismissAction(it.id); Link.send(this, "/pulse/done", it.id.toString()) },
                onRetry = { Link.send(this, "/pulse/hello") },
                onSnooze = { Snooze.set(this, it.id) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            Store.refresh(this@MainActivity)
            // Ask the phone for a fresh copy of everything (and for the app icons, if this watch has none yet).
            Link.send(this@MainActivity, "/pulse/hello", if (Icons.count() == 0) "icons" else "")
        }
    }
}
