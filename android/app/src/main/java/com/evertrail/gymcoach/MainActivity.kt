package com.evertrail.gymcoach

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.evertrail.gymcoach.core.units.AppThemeMode
import com.evertrail.gymcoach.ui.navigation.GymCoachNavHost
import com.evertrail.gymcoach.ui.theme.GymCoachTheme
import com.evertrail.gymcoach.ui.viewmodel.GymCoachViewModel

/**
 * Thin Activity shell hosting GymCoachTheme and Navigation Compose (`GymCoachNavHost`).
 * All state, Room/DataStore persistence, ML pipelines, and encrypted keys live in GymCoachViewModel.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent {
            val vm: GymCoachViewModel = viewModel()
            val state by vm.uiState.collectAsStateWithLifecycle()
            val themeMode = state.prefs.themeMode
            enableEdgeToEdge(
                statusBarStyle = if (themeMode == AppThemeMode.LIGHT) {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                },
                navigationBarStyle = if (themeMode == AppThemeMode.LIGHT) {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                }
            )
            GymCoachTheme(themeMode = themeMode) {
                GymCoachNavHost(viewModel = vm)
            }
        }
    }
}
