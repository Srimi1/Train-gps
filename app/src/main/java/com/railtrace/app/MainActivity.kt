package com.railtrace.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.railtrace.app.data.ThemeMode
import com.railtrace.app.ui.AppViewModel
import com.railtrace.app.ui.navigation.AppRoot
import com.railtrace.app.ui.theme.RailTraceTheme

class MainActivity : ComponentActivity() {
    private var openLiveSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            val vm: AppViewModel = viewModel()
            val themeMode by vm.themeMode.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val useDarkBars = when (themeMode) {
                ThemeMode.DARK, ThemeMode.AMOLED -> true
                ThemeMode.PAPER -> false
                ThemeMode.SYSTEM -> systemDark
            }
            LaunchedEffect(useDarkBars) {
                val style = if (useDarkBars) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            RailTraceTheme(themeMode = themeMode) {
                AppRoot(
                    vm = vm,
                    openLiveTrigger = openLiveSignal,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_LIVE, false) == true) {
            openLiveSignal++
            intent.removeExtra(EXTRA_OPEN_LIVE)
        }
    }

    companion object {
        const val EXTRA_OPEN_LIVE = "com.railtrace.app.extra.OPEN_LIVE"
    }
}
