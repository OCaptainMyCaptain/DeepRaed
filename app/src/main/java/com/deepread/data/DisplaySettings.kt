package com.deepread.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.displaySettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "display_settings")

enum class ThemeMode { LIGHT, DARK, SEPIA, SYSTEM }
enum class FontFamily { SYSTEM, SERIF, MONOSPACE }

data class DisplaySettings(
    val fontSize: Int = 18,          // 14-32sp
    val lineSpacing: Float = 1.8f,   // 1.2-2.5
    val fontFamily: FontFamily = FontFamily.SYSTEM,
    val themeMode: ThemeMode = ThemeMode.SEPIA,
    val brightness: Float = -1f,     // -1 = 跟随系统, 0.0-1.0 = 手动
)

class DisplaySettingsRepository(private val context: Context) {

    companion object {
        private val KEY_FONT_SIZE = intPreferencesKey("font_size")
        private val KEY_LINE_SPACING = floatPreferencesKey("line_spacing")
        private val KEY_FONT_FAMILY = stringPreferencesKey("font_family")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_BRIGHTNESS = floatPreferencesKey("brightness")
    }

    val settings: Flow<DisplaySettings> = context.displaySettingsDataStore.data.map { prefs ->
        DisplaySettings(
            fontSize = prefs[KEY_FONT_SIZE] ?: 18,
            lineSpacing = prefs[KEY_LINE_SPACING] ?: 1.8f,
            fontFamily = try { FontFamily.valueOf(prefs[KEY_FONT_FAMILY] ?: "SYSTEM") } catch (_: Exception) { FontFamily.SYSTEM },
            themeMode = try { ThemeMode.valueOf(prefs[KEY_THEME_MODE] ?: "SYSTEM") } catch (_: Exception) { ThemeMode.SYSTEM },
            brightness = prefs[KEY_BRIGHTNESS] ?: -1f
        )
    }

    suspend fun updateFontSize(size: Int) {
        context.displaySettingsDataStore.edit { it[KEY_FONT_SIZE] = size.coerceIn(14, 32) }
    }

    suspend fun updateLineSpacing(spacing: Float) {
        context.displaySettingsDataStore.edit { it[KEY_LINE_SPACING] = spacing.coerceIn(1.2f, 2.5f) }
    }

    suspend fun updateFontFamily(family: FontFamily) {
        context.displaySettingsDataStore.edit { it[KEY_FONT_FAMILY] = family.name }
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.displaySettingsDataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun updateBrightness(value: Float) {
        context.displaySettingsDataStore.edit { it[KEY_BRIGHTNESS] = value }
    }
}
