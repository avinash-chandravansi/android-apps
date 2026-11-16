package com.tommy.app.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tommy.app.data.AlertEntity
import com.tommy.app.data.Priority
import com.tommy.app.service.TommyListenerService
import java.text.SimpleDateFormat
import java.util.*

fun listenerEnabled(c: Context): Boolean =
    Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners")
        ?.contains(c.packageName + "/" + TommyListenerService::class.java.name) == true

fun fmtTime(t: Long): String {
    val d = Date(t); val now = Calendar.getInstance(); val c = Calendar.getInstance().apply { time = d }
    val sameDay = now.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR) && now.get(Calendar.YEAR) == c.get(Calendar.YEAR)
    return SimpleDateFormat(if (sameDay) "h:mm a" else "MMM d, h:mm a", Locale.getDefault()).format(d)
}
fun fmtMinutes(m: Int) = String.format(Locale.getDefault(), "%02d:%02d", m / 60, m % 60)

@Composable
fun Panel(modifier: Modifier = Modifier, tonal: Boolean = false, content: @Composable ColumnScope.() -> Unit) = Surface(
    modifier = modifier, shape = RoundedCornerShape(22.dp),
    color = if (tonal) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
) { Column(Modifier.padding(18.dp), content = content) }

@Composable
fun Eyebrow(t: String, modifier: Modifier = Modifier) = Text(
    t.uppercase(), modifier, color = MaterialTheme.colorScheme.onSurfaceVariant,
    fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
)

@Composable
fun ScreenTitle(title: String, subtitle: String? = null) = Column(Modifier.padding(bottom = 4.dp)) {
    Text(title, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
    if (subtitle != null) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Dot(color: androidx.compose.ui.graphics.Color, size: Int = 8) = Box(Modifier.size(size.dp).clip(CircleShape).background(color))

@Composable
fun PriorityPill(p: Priority, muted: Boolean = false) = Surface(shape = CircleShape, color = p.tint.copy(alpha = 0.14f)) {
    Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(p.tint); Spacer(Modifier.width(6.dp))
        Text(p.label.uppercase() + if (muted) " · MUTED" else "", color = p.tint, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

@Composable
fun AppAvatar(name: String, size: Int = 40) = Box(
    Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center,
) { Text(name.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold, fontSize = (size / 2.2).sp) }

@Composable
fun Stat(value: String, label: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface) =
    Panel(modifier) {
        Text(value, color = color, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Eyebrow(label)
    }

@Composable
fun EmptyState(title: String, body: String) = Panel(Modifier.fillMaxWidth()) {
    Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
