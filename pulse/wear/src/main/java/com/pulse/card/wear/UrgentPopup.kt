package com.pulse.card.wear

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat

/** Full-page popup on the watch for urgent items, over whatever watch face is active. Masked: app, label, URGENT. "Open" shows the details. */
object UrgentPopup {
    private const val CHANNEL = "tommy_urgent"
    private const val ID = 77

    fun show(c: Context, s: WSlide) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Urgent", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) })
        val open = PendingIntent.getActivity(c, 31, Intent(c, UrgentPopupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("id", s.id).putExtra("pkg", s.pkg).putExtra("app", s.eyebrow.substringBefore(" · ")).putExtra("label", Cards.maskedLabel(s)).putExtra("accent", s.accent),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_launcher_mono)
            .setContentTitle("Urgent").setContentText("${s.eyebrow.substringBefore(" · ")} · ${Cards.maskedLabel(s)}")
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setFullScreenIntent(open, true).setContentIntent(open).setAutoCancel(true).build()
        runCatching { nm.notify(ID, n) }.onFailure { Log.w("TommyWear", "popup failed", it) }
        Log.i("TommyWear", "urgent popup posted; full-screen allowed=${nm.canUseFullScreenIntent()}")
    }

    fun clear(c: Context) { c.getSystemService(NotificationManager::class.java).cancel(ID) }
}

class UrgentPopupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true); setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val id = intent.getStringExtra("id").orEmpty(); val pkg = intent.getStringExtra("pkg").orEmpty()
        val app = intent.getStringExtra("app").orEmpty(); val label = intent.getStringExtra("label").orEmpty()
        val accent = Color(intent.getIntExtra("accent", 0xFF6BE3A6.toInt()))
        // Auto-snooze: untouched for 30 s, the popup closes and this item is snoozed for 30 minutes (no glow, no repeat).
        autoSnooze = Runnable { Snooze.set(this, id); android.util.Log.i("TommyWear", "popup auto-snoozed"); done() }
        window.decorView.postDelayed(autoSnooze, AUTO_SNOOZE_MS)
        setContent {
            val breathe by rememberInfiniteTransition(label = "u").animateFloat(0.15f, 0.55f, infiniteRepeatable(tween(1000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
            val icon = remember(pkg) { Icons.get(pkg)?.asImageBitmap() }
            Box(Modifier.fillMaxSize().background(Color.Black).background(Brush.radialGradient(listOf(Color.Transparent, accent.copy(alpha = breathe)))), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 26.dp)) {
                    Box(Modifier.size(58.dp).border(3.dp, accent.copy(alpha = 0.5f + breathe / 2), CircleShape).padding(5.dp), contentAlignment = Alignment.Center) {
                        if (icon != null) Image(icon, null, Modifier.fillMaxSize().clip(CircleShape))
                        else Box(Modifier.fillMaxSize().clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                            BasicText(app.take(1).uppercase(), style = TextStyle(color = Color.Black, fontSize = 22.sp, fontWeight = FontWeight.Bold))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    BasicText("URGENT", Modifier.clip(RoundedCornerShape(50)).background(accent).padding(horizontal = 10.dp, vertical = 3.dp),
                        style = TextStyle(color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
                    Spacer(Modifier.height(6.dp))
                    BasicText(app.uppercase(), style = TextStyle(color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(label, style = TextStyle(color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BasicText("Open", Modifier.clip(RoundedCornerShape(50)).background(accent).clickable {
                            startActivity(Intent(this@UrgentPopupActivity, DetailActivity::class.java).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); done()
                        }.padding(horizontal = 16.dp, vertical = 7.dp), style = TextStyle(color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                        BasicText("Later", Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).clickable {
                            Snooze.set(this@UrgentPopupActivity, id); done()
                        }.padding(horizontal = 16.dp, vertical = 7.dp), style = TextStyle(color = Color.White, fontSize = 13.sp))
                    }
                }
            }
        }
    }

    private var autoSnooze: Runnable? = null
    private fun done() { autoSnooze?.let { window.decorView.removeCallbacks(it) }; UrgentPopup.clear(this); finish() }

    companion object { const val AUTO_SNOOZE_MS = 30_000L }
}
