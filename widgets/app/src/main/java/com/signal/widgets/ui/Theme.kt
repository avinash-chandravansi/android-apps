package com.signal.widgets.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun SignalTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFF5CE2B0), onPrimary = Color(0xFF003828), background = Color(0xFF0E1017), surface = Color(0xFF0E1017), surfaceContainer = Color(0xFF171A25), surfaceContainerHigh = Color(0xFF1F2330))
    else lightColorScheme(primary = Color(0xFF007A56), background = Color(0xFFF6F7FB), surface = Color(0xFFF6F7FB), surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFEEF0F6)),
    content = content,
)
