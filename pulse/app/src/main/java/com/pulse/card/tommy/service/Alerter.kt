package com.pulse.card.tommy.service

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import com.pulse.card.tommy.data.Priority

/**
 * When Tommy decides what buzzes, the system plays no notification sounds or vibrations (a listener hint) and this plays them instead,
 * only for notifications that pass triage. It follows the ringer mode (silent / vibrate / sound) and Do Not Disturb, respects apps whose
 * channel you set to silent, and never fires more than once every few seconds.
 */
object Alerter {
    private const val TAG = "TommyAlert"
    private const val MIN_GAP_MS = 4_000L
    @Volatile private var last = 0L

    /** [channelImportance]: the app's own channel importance (-1 if unknown); below DEFAULT means you made it silent. */
    fun alert(c: Context, priority: Priority, channelImportance: Int = -1) {
        val urgent = priority == Priority.URGENT
        if (!urgent && channelImportance in 0 until NotificationManager.IMPORTANCE_DEFAULT) return
        val nm = c.getSystemService(NotificationManager::class.java)
        if (!urgent && nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return   // Do Not Disturb: urgent only
        val now = System.currentTimeMillis()
        if (!urgent && now - last < MIN_GAP_MS) return
        last = now
        val ringer = c.getSystemService(AudioManager::class.java).ringerMode
        if (ringer == AudioManager.RINGER_MODE_SILENT) return
        val pattern = if (urgent) longArrayOf(0, 300, 150, 300, 150, 300, 150, 600) else longArrayOf(0, 140, 90, 140)
        // While the system's notification effects are handed to Tommy, Android blocks every app's *notification* vibration and sound
        // (status IGNORED_APP_OPS), Tommy's included. So: vibrate as an alarm and play the sound as a system sound (ring volume on phones).
        // Ringer mode and Do Not Disturb are enforced above, so this never rings through silent mode or DND.
        val buzz = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val usage = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        @Suppress("DEPRECATION")
        runCatching { c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(pattern, -1), buzz) }
            .onFailure { Log.w(TAG, "vibration failed", it) }
        if (ringer == AudioManager.RINGER_MODE_NORMAL) runCatching {
            RingtoneManager.getRingtone(c, Settings.System.DEFAULT_NOTIFICATION_URI)?.apply { audioAttributes = usage; play() }
        }.onFailure { Log.w(TAG, "sound failed", it) }
        Log.i(TAG, "alert ${priority.name} (ringer=$ringer)")
    }
}
