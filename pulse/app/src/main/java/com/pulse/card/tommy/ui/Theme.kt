package com.pulse.card.tommy.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.pulse.card.R
import com.pulse.card.tommy.data.Priority

/** Outfit (variable, SIL Open Font License): geometric and friendly, with tight numerals for the big figures. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Outfit = FontFamily(listOf(300, 400, 500, 600, 700, 800).map { w -> Font(R.font.outfit, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) })

private val Type = Typography().run {
    fun TextStyle.o() = copy(fontFamily = Outfit)
    Typography(displayLarge.o(), displayMedium.o(), displaySmall.o(), headlineLarge.o(), headlineMedium.o(), headlineSmall.o(),
        titleLarge.o(), titleMedium.o(), titleSmall.o(), bodyLarge.o(), bodyMedium.o(), bodySmall.o(), labelLarge.o(), labelMedium.o(), labelSmall.o())
}

// Fallback palette below Android 12 (no wallpaper colours).
private val FallbackDark = darkColorScheme(primary = Color(0xFF7CF0B8), onPrimary = Color(0xFF00382A), primaryContainer = Color(0xFF0E4A38), onPrimaryContainer = Color(0xFFB6F7DA),
    secondary = Color(0xFF9DB4FF), tertiary = Color(0xFFFFB86B), error = Color(0xFFFF7A7A))
private val FallbackLight = lightColorScheme(primary = Color(0xFF006C4F), secondary = Color(0xFF3650C8), tertiary = Color(0xFF9A5B00))

val Priority.tint: Color @Composable get() = when (this) {
    Priority.URGENT -> MaterialTheme.colorScheme.error
    Priority.IMPORTANT -> MaterialTheme.colorScheme.tertiary
    Priority.LOW -> MaterialTheme.colorScheme.secondary
    Priority.SILENT -> MaterialTheme.colorScheme.onSurfaceVariant
}

/**
 * Wallpaper colours (Material You) for the accents, on the same true-black canvas as the widget and the watch face in dark mode:
 * cards are a barely tinted black with a hairline edge, so colour is saved for what matters.
 */
@Composable
fun TommyTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme(); val ctx = LocalContext.current
    val base = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> FallbackDark
        else -> FallbackLight
    }
    val scheme = if (!dark) base else {
        fun tint(a: Float) = lerp(Color(0xFF0B0B0D), base.primary, a)
        base.copy(background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black, surfaceContainerLow = tint(0.03f),
            surfaceContainer = tint(0.055f), surfaceContainerHigh = tint(0.10f), surfaceContainerHighest = tint(0.15f),
            surfaceVariant = tint(0.13f), outlineVariant = lerp(Color(0xFF1C1C20), base.primary, 0.14f))
    }
    MaterialTheme(colorScheme = scheme, typography = Type, content = content)
}
