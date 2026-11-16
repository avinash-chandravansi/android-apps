package com.pulse.card.ui

import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.core.content.IntentCompat
import com.pulse.card.feed.Feed
import com.pulse.card.widget.PulseWidget

/** Invisible hop for widget taps: drop the slide from the card, then open what it points to. */
class OpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra("id")
        if (id != null && id != "greeting") { Feed.remove(id); PulseWidget.request(this) }

        val target = IntentCompat.getParcelableExtra(intent, "target", PendingIntent::class.java)
        val fallback = IntentCompat.getParcelableExtra(intent, "fallback", Intent::class.java)
        val opened = target != null && runCatching {
            val opts = if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
            target.send(this, 0, null, null, null, null, opts)
        }.isSuccess
        if (!opened) runCatching {
            startActivity((fallback ?: packageManager.getLaunchIntentForPackage(packageName))!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }
}
