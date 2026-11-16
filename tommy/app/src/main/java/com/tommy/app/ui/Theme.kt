package com.tommy.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.tommy.app.data.Priority

val Bg = Color(0xFF000000)
val Card = Color(0xFF1C1D22)
val Outline = Color(0xFF34353C)
val Green = Color(0xFF00E676)
val Red = Color(0xFFFF5252)
val Amber = Color(0xFFFFC107)
val Muted = Color(0xFF9A9BA3)

fun Priority.color() = when (this) {
    Priority.URGENT -> Red; Priority.IMPORTANT -> Amber; Priority.LOW -> Green; Priority.SILENT -> Color(0xFFE0E0E0)
}

@Composable
fun TommyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Green, onPrimary = Color.Black, background = Bg, surface = Card,
            onSurface = Color.White, onBackground = Color.White, secondaryContainer = Color(0xFF26352D),
            onSecondaryContainer = Green, surfaceVariant = Card, outline = Outline, error = Red,
        ),
        content = content,
    )
}
