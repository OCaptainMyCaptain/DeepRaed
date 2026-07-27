package com.deepread.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepread.data.DisplaySettings
import com.deepread.data.FontFamily as AppFontFamily
import com.deepread.data.ThemeMode

@Composable
fun DisplaySettingsPanel(
    settings: DisplaySettings,
    onFontSizeChange: (Int) -> Unit,
    onLineSpacingChange: (Float) -> Unit,
    onFontFamilyChange: (AppFontFamily) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // 顶部：标题 + 关闭按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "显示设置",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, "关闭", modifier = Modifier.size(16.dp), tint = Color.Gray)
                }
            }

            // 字号调节
            SettingSection(title = "字号") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("A", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Slider(
                        value = settings.fontSize.toFloat(),
                        onValueChange = { onFontSizeChange(it.toInt()) },
                        valueRange = 14f..32f,
                        steps = 17,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                    Text("A", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${settings.fontSize}",
                        modifier = Modifier.width(32.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 行距调节
            SettingSection(title = "行距") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Slider(
                        value = settings.lineSpacing,
                        onValueChange = { onLineSpacingChange(it) },
                        valueRange = 1.2f..2.5f,
                        steps = 12,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                    Text(
                        text = String.format("%.1f", settings.lineSpacing),
                        modifier = Modifier.width(32.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 字体族选择
            SettingSection(title = "字体") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FontFamilyChip(
                        label = "默认",
                        selected = settings.fontFamily == AppFontFamily.SYSTEM,
                        onClick = { onFontFamilyChange(AppFontFamily.SYSTEM) },
                        fontFamily = FontFamily.Default
                    )
                    FontFamilyChip(
                        label = "衬线",
                        selected = settings.fontFamily == AppFontFamily.SERIF,
                        onClick = { onFontFamilyChange(AppFontFamily.SERIF) },
                        fontFamily = FontFamily.Serif
                    )
                    FontFamilyChip(
                        label = "等宽",
                        selected = settings.fontFamily == AppFontFamily.MONOSPACE,
                        onClick = { onFontFamilyChange(AppFontFamily.MONOSPACE) },
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 主题切换
            SettingSection(title = "主题") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ThemeChip("日间", ThemeMode.LIGHT, settings.themeMode, onThemeModeChange, Color(0xFFFFFFFF), Color(0xFF1A1A1A))
                    ThemeChip("夜间", ThemeMode.DARK, settings.themeMode, onThemeModeChange, Color(0xFF1A1A1A), Color(0xFFE0E0E0))
                    ThemeChip("护眼", ThemeMode.SEPIA, settings.themeMode, onThemeModeChange, Color(0xFFF5E6D3), Color(0xFF3D2B1F))
                    ThemeChip("跟随系统", ThemeMode.SYSTEM, settings.themeMode, onThemeModeChange, Color(0xFFEEEEEE), Color(0xFF333333))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 亮度调节
            SettingSection(title = "亮度") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Brightness6,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = if (settings.brightness < 0) 0.5f else settings.brightness,
                        onValueChange = { onBrightnessChange(it) },
                        valueRange = 0.1f..1f,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                    Text(
                        text = if (settings.brightness < 0) "自动" else "${(settings.brightness * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        content()
    }
}

@Composable
private fun FontFamilyChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    fontFamily: FontFamily
) {
    val bgColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val textColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant

    Text(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        color = textColor,
        fontFamily = fontFamily,
        fontSize = 14.sp
    )
}

@Composable
private fun ThemeChip(
    label: String,
    mode: ThemeMode,
    currentMode: ThemeMode,
    onModeChange: (ThemeMode) -> Unit,
    previewBg: Color,
    previewText: Color
) {
    val isSelected = mode == currentMode
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onModeChange(mode) }
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(previewBg)
                .then(
                    if (isSelected) Modifier.background(Color.Transparent).padding(2.dp)
                    else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "A",
                color = previewText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
