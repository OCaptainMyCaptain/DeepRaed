package com.deepread.ui.settings

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deepread.data.DisplaySettings
import com.deepread.data.DisplaySettingsRepository
import com.deepread.data.FontFamily as AppFontFamily
import com.deepread.data.ThemeMode
import com.deepread.translation.ApiKeyManager
import com.deepread.translation.BaiduLlmService
import com.deepread.translation.BaiduTranslateService
import com.deepread.translation.LlmPresets
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val baiduTranslateService: BaiduTranslateService,
    private val baiduLlmService: BaiduLlmService,
    private val apiKeyManager: ApiKeyManager,
    private val displaySettingsRepository: DisplaySettingsRepository
) : ViewModel() {

    val displaySettings = displaySettingsRepository.settings

    // LLM 引擎启用状态
    private val _enabledLlmIds = MutableStateFlow(loadEnabledLlmIds())
    val enabledLlmIds: StateFlow<Set<String>> = _enabledLlmIds.asStateFlow()

    private fun loadEnabledLlmIds(): Set<String> {
        val prefs = context.getSharedPreferences("llm_settings", Context.MODE_PRIVATE)
        return prefs.getStringSet("enabled_ids", emptySet()) ?: emptySet()
    }

    fun toggleLlmEngine(id: String) {
        val current = _enabledLlmIds.value.toMutableSet()
        if (current.contains(id)) {
            current.remove(id)
            // 清除该引擎的配置
            apiKeyManager.setLlmApiKey(id, "")
            apiKeyManager.setLlmModel(id, "")
        } else {
            current.add(id)
        }
        context.getSharedPreferences("llm_settings", Context.MODE_PRIVATE)
            .edit().putStringSet("enabled_ids", current).apply()
        _enabledLlmIds.value = current
    }

    // --- 百度翻译 ---
    fun isBaiduConfigured(): Boolean = baiduTranslateService.isConfigured()
    fun saveBaiduConfig(appId: String, apiKey: String) {
        baiduTranslateService.setAppId(appId)
        baiduTranslateService.setApiKey(apiKey)
    }

    // --- 百度大模型（与「百度翻译」共用同一套 APPID / API Key）---
    fun isBaiduLlmConfigured(): Boolean = baiduLlmService.isConfigured()
    fun saveBaiduLlmConfig(appId: String, apiKey: String) {
        baiduLlmService.setAppId(appId)
        baiduLlmService.setApiKey(apiKey)
    }

    // --- LLM 引擎 ---
    fun getLlmApiKey(engineId: String): String = apiKeyManager.getLlmApiKey(engineId) ?: ""
    fun getLlmModel(engineId: String): String = apiKeyManager.getLlmModel(engineId) ?: ""
    fun getLlmBaseUrl(engineId: String): String = apiKeyManager.getLlmBaseUrl(engineId) ?: ""
    fun saveLlmConfig(engineId: String, apiKey: String, model: String, baseUrl: String) {
        apiKeyManager.setLlmApiKey(engineId, apiKey)
        if (model.isNotBlank()) {
            apiKeyManager.setLlmModel(engineId, model)
        }
        if (baseUrl.isNotBlank()) {
            apiKeyManager.setLlmBaseUrl(engineId, baseUrl)
        }
    }
    fun isLlmConfigured(engineId: String): Boolean = apiKeyManager.isLlmConfigured(engineId)

    // --- 显示设置 ---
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
    val enabledLlmIds by viewModel.enabledLlmIds.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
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

            // === 阅读设置 ===
            Text(text = "阅读设置", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(12.dp))

            SettingSlider("字号", displaySettings.fontSize.toFloat(), 14f..32f, 17, "${displaySettings.fontSize}sp") {
                viewModel.updateFontSize(it.toInt())
            }
            Spacer(modifier = Modifier.height(12.dp))
            SettingSlider("行距", displaySettings.lineSpacing, 1.2f..2.5f, 12, String.format("%.1f", displaySettings.lineSpacing)) {
                viewModel.updateLineSpacing(it)
            }
            Spacer(modifier = Modifier.height(12.dp))

            Text(text = "字体", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                AppFontFamily.values().forEach { family ->
                    val isSelected = displaySettings.fontFamily == family
                    val text = when (family) { AppFontFamily.SYSTEM -> "系统"; AppFontFamily.SERIF -> "衬线"; AppFontFamily.MONOSPACE -> "等宽" }
                    TextButton(onClick = { viewModel.updateFontFamily(family) }, modifier = Modifier.weight(1f)) {
                        Text(text = text, color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            Text(text = "主题", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                ThemeMode.values().forEach { mode ->
                    val isSelected = displaySettings.themeMode == mode
                    val text = when (mode) { ThemeMode.LIGHT -> "日间"; ThemeMode.DARK -> "夜间"; ThemeMode.SEPIA -> "护眼"; ThemeMode.SYSTEM -> "跟随系统" }
                    TextButton(onClick = { viewModel.updateThemeMode(mode) }, modifier = Modifier.weight(1f)) {
                        Text(text = text, color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(24.dp))

            // === 百度翻译 ===
            Text(text = "百度翻译 API", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            BaiduTranslateConfig(viewModel)

            Spacer(modifier = Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(24.dp))

            // === 百度大模型 ===
            Text(text = "百度大模型翻译", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "百度翻译开放平台「大模型文本翻译API」，与「百度翻译」共用同一套 APPID / API Key",
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray
            )
            Spacer(modifier = Modifier.height(8.dp))
            BaiduLlmConfig(viewModel)

            Spacer(modifier = Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(24.dp))

            // === AI 大模型翻译 ===
            Text(text = "AI 大模型翻译", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = "选择要使用的大模型引擎，配置 API Key 后即可在翻译卡片中使用", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            Spacer(modifier = Modifier.height(12.dp))

            for (preset in LlmPresets.ALL) {
                LlmEngineItem(
                    presetId = preset.id,
                    displayName = preset.displayName,
                    defaultModel = preset.defaultModel,
                    defaultBaseUrl = preset.apiUrl,
                    enabled = enabledLlmIds.contains(preset.id),
                    isConfigured = viewModel.isLlmConfigured(preset.id),
                    onToggle = { viewModel.toggleLlmEngine(preset.id) },
                    onSaveKey = { key, model, baseUrl -> viewModel.saveLlmConfig(preset.id, key, model, baseUrl) },
                    getApiKey = { viewModel.getLlmApiKey(preset.id) },
                    getModel = { viewModel.getLlmModel(preset.id) },
                    getBaseUrl = { viewModel.getLlmBaseUrl(preset.id) }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            Spacer(modifier = Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(24.dp))

            // === 关于 ===
            Text(text = "关于", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = "知阅 (DeepRead) v1.0", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
            Text(text = "语言学习阅读助手", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun BaiduTranslateConfig(viewModel: SettingsViewModel) {
    var appId by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }

    if (viewModel.isBaiduConfigured()) {
        Text(text = "已配置", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
    } else {
        Text(text = "未配置", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
    }
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(value = appId, onValueChange = { appId = it; saved = false }, label = { Text("App ID") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    Spacer(modifier = Modifier.height(8.dp))
    MaskedApiKeyField(value = apiKey, onValueChange = { apiKey = it; saved = false }, label = "API Key", modifier = Modifier.fillMaxWidth())
    Spacer(modifier = Modifier.height(8.dp))
    Button(
        onClick = { viewModel.saveBaiduConfig(appId, apiKey); saved = true },
        modifier = Modifier.fillMaxWidth(),
        enabled = appId.isNotBlank() && apiKey.isNotBlank()
    ) { Text("保存") }
    if (saved) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = "保存成功", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun BaiduLlmConfig(viewModel: SettingsViewModel) {
    var appId by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }

    if (viewModel.isBaiduLlmConfigured()) {
        Text(text = "已配置", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
    } else {
        Text(text = "未配置", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
    }
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(value = appId, onValueChange = { appId = it; saved = false }, label = { Text("App ID") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    Spacer(modifier = Modifier.height(8.dp))
    MaskedApiKeyField(value = apiKey, onValueChange = { apiKey = it; saved = false }, label = "API Key", modifier = Modifier.fillMaxWidth())
    Spacer(modifier = Modifier.height(8.dp))
    Button(
        onClick = { viewModel.saveBaiduLlmConfig(appId, apiKey); saved = true },
        modifier = Modifier.fillMaxWidth(),
        enabled = appId.isNotBlank() && apiKey.isNotBlank()
    ) { Text("保存") }
    if (saved) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = "保存成功", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun MaskedApiKeyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (visible) "隐藏 $label" else "显示 $label"
                )
            }
        }
    )
}

@Composable
private fun LlmEngineItem(
    presetId: String,
    displayName: String,
    defaultModel: String,
    defaultBaseUrl: String,
    enabled: Boolean,
    isConfigured: Boolean,
    onToggle: () -> Unit,
    onSaveKey: (String, String, String) -> Unit,
    getApiKey: () -> String,
    getModel: () -> String,
    getBaseUrl: () -> String
) {
    var expanded by remember { mutableStateOf(false) }
    var apiKey by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }

    // 展开时加载已有配置
    if (expanded && apiKey.isBlank()) {
        apiKey = getApiKey()
        model = getModel().ifBlank { defaultModel }
        baseUrl = getBaseUrl().ifBlank { defaultBaseUrl }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Checkbox(checked = enabled, onCheckedChange = { onToggle() })
        Text(text = displayName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (isConfigured) {
            Icon(Icons.Default.Check, contentDescription = "已配置", tint = MaterialTheme.colorScheme.primary)
        }
        if (enabled) {
            IconButton(onClick = { expanded = !expanded }) {
                Icon(
                    if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起" else "展开"
                )
            }
        }
    }

    AnimatedVisibility(visible = enabled && expanded) {
        Column(modifier = Modifier.padding(start = 48.dp, end = 8.dp, bottom = 8.dp)) {
            MaskedApiKeyField(
                value = apiKey,
                onValueChange = { apiKey = it; saved = false },
                label = "API Key",
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedTextField(
                value = model,
                onValueChange = { model = it; saved = false },
                label = { Text("Model（留空用默认）") },
                placeholder = { Text(defaultModel) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it; saved = false },
                label = { Text("Base URL（留空用默认）") },
                placeholder = { Text(defaultBaseUrl) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    onSaveKey(apiKey, model.ifBlank { defaultModel }, baseUrl.ifBlank { defaultBaseUrl })
                    saved = true
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = apiKey.isNotBlank()
            ) { Text("保存") }
            if (saved) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = "保存成功", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun IconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    TextButton(onClick = onClick) { content() }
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
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(text = valueText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = valueRange, steps = steps, modifier = Modifier.fillMaxWidth())
    }
}
