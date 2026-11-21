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
        val card = Store.state.value.slides.firstOrNull { it.id == id }
        setContent {
            val breathe by rememberInfiniteTransition(label = "u").animateFloat(0.25f, 1f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
            Box(Modifier.fillMaxSize().background(Color.Black).background(Brush.radialGradient(listOf(accent.copy(alpha = 0.10f + 0.16f * breathe), Color.Transparent))), contentAlignment = Alignment.Center) {
                // The whole bezel breathes in the card's colour.
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val sw = 5.dp.toPx(); val inset = 4.dp.toPx()
                    val tl = androidx.compose.ui.geometry.Offset(inset, inset); val sz = androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset)
                    drawArc(accent.copy(alpha = 0.18f * breathe), 0f, 360f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(sw + 8.dp.toPx()))
                    drawArc(accent.copy(alpha = 0.35f + 0.65f * breathe), 0f, 360f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 26.dp)) {
                    if (card != null) CardIcon(card, if (card.buttons.isEmpty()) 62 else 44, 0.4f + 0.6f * breathe)
                    else Box(Modifier.size(62.dp).clip(CircleShape).background(accent.copy(alpha = 0.3f)).border(1.5.dp, accent, CircleShape), contentAlignment = Alignment.Center) {
                        val icon = remember(pkg) { Icons.get(pkg)?.asImageBitmap() }
                        if (icon != null) Image(icon, null, Modifier.size(40.dp).clip(CircleShape)) else BasicText(app.take(1).uppercase(), style = type(24, accent, 700))
                    }
                    Spacer(Modifier.height(9.dp))
                    // Only the public label here: anyone can see your wrist. The wording is one tap away.
                    BasicText(label, style = type(19, Color.White, 600, -0.3f, line = 22), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(if (card?.buttons.isNullOrEmpty()) 11.dp else 7.dp))
                    // Buttons the agent put on this card: one tap here presses the notification's own action on the phone.
                    if (card != null && card.buttons.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            card.buttons.take(2).forEachIndexed { i, b -> Pill(b, if (i == 0) accent else accent.copy(alpha = 0.25f), if (i == 0) Color.Black else Color.White, bold = true) { Link.act(this@UrgentPopupActivity, card, i); done() } }
                        }
                        Spacer(Modifier.height(5.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Pill("Open", Color.White.copy(alpha = 0.14f), Color.White, small = true) {
                                startActivity(Intent(this@UrgentPopupActivity, DetailActivity::class.java).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); done()
                            }
                            Pill("Later", Color.White.copy(alpha = 0.14f), Color.White, small = true) { Snooze.set(this@UrgentPopupActivity, id); done() }
                        }
                    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("Open", accent, Color.Black, bold = true) {
                            startActivity(Intent(this@UrgentPopupActivity, DetailActivity::class.java).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); done()
                        }
                        Pill("Later", Color.White.copy(alpha = 0.14f), Color.White) { Snooze.set(this@UrgentPopupActivity, id); done() }
                    }
                }
            }
        }
    }

    private var autoSnooze: Runnable? = null
    private fun done() { autoSnooze?.let { window.decorView.removeCallbacks(it) }; UrgentPopup.clear(this); finish() }

    companion object { const val AUTO_SNOOZE_MS = 30_000L }
}
