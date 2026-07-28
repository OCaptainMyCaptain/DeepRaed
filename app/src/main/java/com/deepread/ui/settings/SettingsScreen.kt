package com.deepread.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deepread.data.DisplaySettings
import com.deepread.data.DisplaySettingsRepository
import com.deepread.data.FontFamily as AppFontFamily
import com.deepread.data.ThemeMode
import com.deepread.translation.BaiduTranslateService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val baiduTranslateService: BaiduTranslateService,
    private val displaySettingsRepository: DisplaySettingsRepository
) : ViewModel() {

    val displaySettings = displaySettingsRepository.settings

    fun isConfigured(): Boolean = baiduTranslateService.isConfigured()

    fun saveConfig(appId: String, apiKey: String) {
        baiduTranslateService.setAppId(appId)
        baiduTranslateService.setApiKey(apiKey)
    }

    fun updateFontSize(size: Int) {
        viewModelScope.launch { displaySettingsRepository.updateFontSize(size) }
    }

    fun updateLineSpacing(spacing: Float) {
        viewModelScope.launch { displaySettingsRepository.updateLineSpacing(spacing) }
    }

    fun updateFontFamily(family: AppFontFamily) {
        viewModelScope.launch { displaySettingsRepository.updateFontFamily(family) }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch { displaySettingsRepository.updateThemeMode(mode) }
    }

    fun updateBrightness(value: Float) {
        viewModelScope.launch { displaySettingsRepository.updateBrightness(value) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val displaySettings by viewModel.displaySettings.collectAsState(initial = DisplaySettings())
    var appId by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // 阅读设置
            Text(
                text = "阅读设置",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(12.dp))

            // 字号设置
            SettingSlider(
                title = "字号",
                value = displaySettings.fontSize.toFloat(),
                valueRange = 14f..32f,
                steps = 17,
                valueText = "${displaySettings.fontSize}sp",
                onValueChange = { viewModel.updateFontSize(it.toInt()) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 行距设置
            SettingSlider(
                title = "行距",
                value = displaySettings.lineSpacing,
                valueRange = 1.2f..2.5f,
                steps = 12,
                valueText = String.format("%.1f", displaySettings.lineSpacing),
                onValueChange = { viewModel.updateLineSpacing(it) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 字体设置
            Text(
                text = "字体",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth()
            ) {
                AppFontFamily.values().forEach { family ->
                    val isSelected = displaySettings.fontFamily == family
                    val text = when (family) {
                        AppFontFamily.SYSTEM -> "系统"
                        AppFontFamily.SERIF -> "衬线"
                        AppFontFamily.MONOSPACE -> "等宽"
                    }
                    TextButton(
                        onClick = { viewModel.updateFontFamily(family) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = text,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 主题设置
            Text(
                text = "主题",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth()
            ) {
                ThemeMode.values().forEach { mode ->
                    val isSelected = displaySettings.themeMode == mode
                    val text = when (mode) {
                        ThemeMode.LIGHT -> "日间"
                        ThemeMode.DARK -> "夜间"
                        ThemeMode.SEPIA -> "护眼"
                        ThemeMode.SYSTEM -> "跟随系统"
                    }
                    TextButton(
                        onClick = { viewModel.updateThemeMode(mode) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = text,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(24.dp))

            // 百度翻译 API 配置
            Text(
                text = "百度翻译 API",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (viewModel.isConfigured()) {
                Text(
                    text = "已配置",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                Text(
                    text = "未配置 — 翻译功能不可用",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = appId,
                onValueChange = { appId = it; saved = false },
                label = { Text("App ID") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it; saved = false },
                label = { Text("API Key") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    if (appId.isNotBlank() && apiKey.isNotBlank()) {
                        viewModel.saveConfig(appId, apiKey)
                        saved = true
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = appId.isNotBlank() && apiKey.isNotBlank()
            ) {
                Text("保存")
            }

            if (saved) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "保存成功",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(24.dp))

            // 关于
            Text(
                text = "关于",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "知阅 (DeepRead) v1.0",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Gray
            )
            Text(
                text = "语言学习阅读助手",
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray
            )
        }
    }
}

@Composable
fun SettingSlider(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueText: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
