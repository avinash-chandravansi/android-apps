package com.pulse.card.alert

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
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
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulse.card.feed.Art
import com.pulse.card.feed.Feed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The urgent alert over the lock screen. While the phone is locked it shows only the app icon, the app name, a generic label and the time.
 * "Unlock to read" asks for your PIN/fingerprint; after that the real title and text appear, with Open and Dismiss.
 */
class UrgentLockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val key = intent.getStringExtra("key").orEmpty(); val pkg = intent.getStringExtra("pkg").orEmpty()
        val app = intent.getStringExtra("app").orEmpty(); val label = intent.getStringExtra("label").orEmpty()
        val accent = Color(0xFF000000.toInt() or intent.getIntExtra("rgb", 0x6BE3A6)); val time = intent.getLongExtra("time", System.currentTimeMillis())
        val km = getSystemService(KeyguardManager::class.java)

        setContent {
            var unlocked by remember { mutableStateOf(!km.isKeyguardLocked) }
            val item = remember(unlocked) { if (unlocked) Feed.items.value.firstOrNull { it.key == key } else null }   // real content only after unlock
            val breathe by rememberInfiniteTransition(label = "u").animateFloat(0.10f, 0.42f, infiniteRepeatable(tween(1000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
            val icon = remember(pkg) { Art.appIcon(this, pkg, 256)?.let { Art.circle(it, 256).asImageBitmap() } }

            Box(Modifier.fillMaxSize().background(Color.Black)
                .background(Brush.radialGradient(listOf(Color.Transparent, accent.copy(alpha = breathe + 0.2f)), radius = 1400f))) {
                Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 28.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(132.dp).border(5.dp, accent.copy(alpha = 0.55f + breathe), CircleShape).padding(10.dp), contentAlignment = Alignment.Center) {
                        if (icon != null) Image(icon, null, Modifier.fillMaxSize().clip(CircleShape))
                        else Box(Modifier.fillMaxSize().clip(CircleShape).background(accent), contentAlignment = Alignment.Center) { Text(app.take(1).uppercase(), fontSize = 54.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
                    }
                    Spacer(Modifier.height(22.dp))
                    Text("URGENT", Modifier.clip(RoundedCornerShape(50)).background(accent).padding(horizontal = 18.dp, vertical = 6.dp),
                        color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    Spacer(Modifier.height(20.dp))
                    Text(app.uppercase(), color = accent, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, textAlign = TextAlign.Center)
                    Text(label, color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                    Text(SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(time)), color = Color(0xFF9AA39F), fontSize = 16.sp)

                    if (unlocked && item != null) {
                        Spacer(Modifier.height(22.dp))
                        Text(item.title.ifBlank { app }, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1)
                        Text(item.text, color = Color(0xFFCFD8D3), fontSize = 16.sp, textAlign = TextAlign.Center, maxLines = 4, modifier = Modifier.padding(top = 4.dp))
                    }
                    Spacer(Modifier.weight(1f))

                    if (!unlocked) {
                        // One step: after your fingerprint/PIN you land straight in the app, no second tap.
                        Button("Unlock & open", accent, Color.Black) {
                            km.requestDismissKeyguard(this@UrgentLockActivity, object : KeyguardManager.KeyguardDismissCallback() {
                                override fun onDismissSucceeded() { openAndFinish(key, pkg) }
                            })
                        }
                    } else {
                        Button("Open", accent, Color.Black) { openAndFinish(key, pkg) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Dismiss", Modifier.clip(RoundedCornerShape(50)).clickable { finishAlert() }.padding(horizontal = 28.dp, vertical = 12.dp), color = Color(0xFFCFD8D3), fontSize = 17.sp)
                }
            }
        }
    }

    @Composable
    private fun Button(text: String, bg: Color, fg: Color, onClick: () -> Unit) =
        Text(text, Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(bg).clickable { onClick() }.padding(vertical = 16.dp),
            color = fg, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)

    private fun open(target: PendingIntent?, pkg: String) {
        val ok = target != null && runCatching { target.send() }.isSuccess
        if (!ok) runCatching { packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    /** Open what the notification points to (or the app), take the card off the widget like a tap on it would, and close the alert. */
    private fun openAndFinish(key: String, pkg: String) {
        val item = Feed.items.value.firstOrNull { it.key == key }
        if (item != null) { Feed.remove(key); com.pulse.card.widget.PulseWidget.request(this) }
        open(item?.intent, pkg)
        finishAlert()
    }

    private fun finishAlert() { UrgentAlert.dismiss(this); finish() }
}
