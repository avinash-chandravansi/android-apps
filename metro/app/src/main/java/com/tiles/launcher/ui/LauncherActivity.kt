package com.tiles.launcher.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tiles.launcher.data.Accents
import kotlinx.coroutines.launch

class LauncherActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Root() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Root(vm: LauncherViewModel = viewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val accent = Accents.firstOrNull { it.first == s.accent }?.second ?: Accents[5].second
    val bg = if (s.dark) Color.Black else Color.White
    val pager = rememberPagerState { 2 }
    var showSettings by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val editing by vm.editing.collectAsStateWithLifecycle()

    // Home/back: always return to Start.
    BackHandler(enabled = showSettings || pager.currentPage != 0 || editing) {
        when { showSettings -> showSettings = false; editing -> { vm.editing.value = false; vm.selected.value = null }; else -> scope.launch { pager.animateScrollToPage(0) } }
    }

    MaterialTheme(colorScheme = if (s.dark) darkColorScheme(primary = accent) else lightColorScheme(primary = accent)) {
        Box(Modifier.fillMaxSize().background(bg)) {
            if (showSettings) SettingsScreen(vm, accent, s.dark) { showSettings = false }
            else HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !editing, beyondViewportPageCount = 1) { page ->
                // WP-style page transition: slight parallax + fade.
                val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - kotlin.math.abs(offset) * 0.4f; translationX = offset * size.width * 0.15f }) {
                    if (page == 0) StartScreen(vm, accent, s.dark) { scope.launch { pager.animateScrollToPage(1) } }
                    else AppList(vm, accent, s.dark) { showSettings = true }
                }
            }
        }
    }
}
