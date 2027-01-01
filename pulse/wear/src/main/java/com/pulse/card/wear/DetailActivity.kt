package com.pulse.card.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * Opened by tapping the watch face: the full slide (name, message, avatar), which the face itself never shows.
 * Not shown over the lock screen, so a locked watch asks to be unlocked first.
 */
class DetailActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val wanted = intent.getStringExtra("id")
        setContent {
            val st by Store.state.collectAsState()
            var loaded by remember { mutableStateOf(false) }
            var id by remember { mutableStateOf(wanted.orEmpty()) }
            // Tapped on the watch face: open whichever card was on screen at that moment.
            LaunchedEffect(Unit) { Store.refresh(this@DetailActivity); if (wanted == null) id = Cards.currentId(this@DetailActivity).orEmpty(); loaded = true }
            val s = st.slides.firstOrNull { it.id == id }
            // Read both values now: inside the effect, `loaded` would be read live while `s` is a stale copy.
            val missing = loaded && s == null
            LaunchedEffect(missing) { if (missing) finish() }
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                if (s != null) SlidePage(s,
                    onSeen = { Store.dismissSlide(it.id); Cards.refreshAll(this@DetailActivity); Link.send(this@DetailActivity, "/pulse/seen", it.id); finish() },
                    onSnooze = { Snooze.set(this@DetailActivity, it.id); finish() })
            }
        }
    }
}
