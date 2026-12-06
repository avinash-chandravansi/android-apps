package com.avinash.bandpilot

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Tommy family look: true black, mint accent, blue for 4G, violet for 5G. */
object C {
    val Bg = Color(0xFF000000); val Surface = Color(0xFF0E1210); val SurfaceHigh = Color(0xFF171C19); val Outline = Color(0xFF232A26)
    val Text = Color(0xFFF2F5F3); val Dim = Color(0xFF9AA5A0); val Faint = Color(0xFF5C6661)
    val Accent = Color(0xFF6BE3A6); val OnAccent = Color(0xFF00150B)
    val G4 = Color(0xFF5AA9FF); val G5 = Color(0xFFB18CFF)
    val Good = Color(0xFF6BE3A6); val Fair = Color(0xFFF2C14E); val Poor = Color(0xFFFF6B6B)
    fun tech(rat: String) = if (rat == "NR") G5 else G4
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Outfit = FontFamily(listOf(400, 500, 600).map { w -> Font(R.font.outfit, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) })

object T {
    private fun s(size: Int, w: Int, track: Double = 0.0) = TextStyle(fontFamily = Outfit, fontSize = size.sp, fontWeight = FontWeight(w), letterSpacing = track.sp, fontFeatureSettings = "tnum")
    val Display = s(64, 500, -2.0); val Headline = s(28, 600, -0.5); val Title = s(20, 500); val Body = s(15, 400); val Label = s(13, 500); val Caption = s(11, 400, 0.3)
    val Overline = s(11, 600, 1.6)
}

@Composable
fun SignalTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(background = C.Bg, surface = C.Surface, primary = C.Accent, onPrimary = C.OnAccent, onSurface = C.Text, onBackground = C.Text, outline = C.Outline),
    typography = Typography(bodyLarge = T.Body, bodyMedium = T.Body, labelLarge = T.Label, titleLarge = T.Title),
    content = content,
)
