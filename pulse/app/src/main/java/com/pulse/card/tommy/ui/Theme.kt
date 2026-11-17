package com.pulse.card.tommy.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.pulse.card.tommy.data.Priority

// Indigo + mint palette, light and dark.
private val Dark = darkColorScheme(
    primary = Color(0xFF9DB4FF), onPrimary = Color(0xFF0B1A4A), primaryContainer = Color(0xFF2C3E8F), onPrimaryContainer = Color(0xFFDDE4FF),
    secondary = Color(0xFF5CE2B0), onSecondary = Color(0xFF003828), secondaryContainer = Color(0xFF0F4E3A), onSecondaryContainer = Color(0xFFB6F2DA),
    tertiary = Color(0xFFFFB86B), background = Color(0xFF0E1017), onBackground = Color(0xFFE6E7EE),
    surface = Color(0xFF0E1017), onSurface = Color(0xFFE6E7EE), surfaceVariant = Color(0xFF1A1D28), onSurfaceVariant = Color(0xFFA7ABBD),
    surfaceContainer = Color(0xFF161925), surfaceContainerHigh = Color(0xFF1E2230), outline = Color(0xFF3A3F52), error = Color(0xFFFF7A7A),
)
private val Light = lightColorScheme(
    primary = Color(0xFF3650C8), onPrimary = Color.White, primaryContainer = Color(0xFFDDE4FF), onPrimaryContainer = Color(0xFF0B1A4A),
    secondary = Color(0xFF007A56), onSecondary = Color.White, secondaryContainer = Color(0xFFB6F2DA), onSecondaryContainer = Color(0xFF003828),
    tertiary = Color(0xFF9A5B00), background = Color(0xFFF6F7FB), onBackground = Color(0xFF171923),
    surface = Color(0xFFF6F7FB), onSurface = Color(0xFF171923), surfaceVariant = Color(0xFFE6E8F0), onSurfaceVariant = Color(0xFF50556A),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFEEF0F6), outline = Color(0xFFC4C8D6), error = Color(0xFFB3261E),
)

val Priority.tint: Color @Composable get() = when (this) {
    Priority.URGENT -> MaterialTheme.colorScheme.error
    Priority.IMPORTANT -> MaterialTheme.colorScheme.tertiary
    Priority.LOW -> MaterialTheme.colorScheme.secondary
    Priority.SILENT -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun TommyTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
