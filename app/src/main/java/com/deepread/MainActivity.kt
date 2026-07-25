package com.deepread

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.deepread.data.DisplaySettingsRepository
import com.deepread.data.ThemeMode
import com.deepread.ui.navigation.DeepReadNavHost
import com.deepread.ui.theme.DeepReadTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var displaySettingsRepository: DisplaySettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by displaySettingsRepository.settings.collectAsState(
                initial = com.deepread.data.DisplaySettings()
            )
            DeepReadTheme(themeMode = settings.themeMode) {
                DeepReadNavHost()
            }
        }
    }
}
