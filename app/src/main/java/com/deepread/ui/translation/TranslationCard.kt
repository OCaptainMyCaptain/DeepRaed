package com.deepread.ui.translation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deepread.translation.DictResult

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslationCard(
    word: String,
    dictResult: DictResult?,
    translationResult: String?,
    selectedEngine: String,
    onEngineSwitch: (String) -> Unit,
    onSpeak: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            // 单词行
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = word,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onSpeak("${word}_en") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "英音",
                            modifier = Modifier.size(18.dp)
                        )
                        Text("英", fontSize = 12.sp, modifier = Modifier.padding(start = 2.dp))
                    }
                }
                IconButton(onClick = { onSpeak("${word}_us") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "美音",
                            modifier = Modifier.size(18.dp)
                        )
                        Text("美", fontSize = 12.sp, modifier = Modifier.padding(start = 2.dp))
                    }
                }
            }

            // 音标
            if (dictResult?.phonetic?.isNotBlank() == true) {
                Text(
                    text = "/${dictResult.phonetic}/",
                    fontSize = 14.sp,
                    color = Color.Gray
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            // 引擎 Tab 切换
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EngineTab("词典", selectedEngine == "dict") { onEngineSwitch("dict") }
                EngineTab("百度翻译", selectedEngine == "baidu") { onEngineSwitch("baidu") }
                EngineTab("百度大模型", selectedEngine == "baidu_llm", enabled = false) { }
                EngineTab("MiMo", selectedEngine == "mimo", enabled = false) { }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 翻译结果
            when (selectedEngine) {
                "dict" -> {
                    if (dictResult != null) {
                        Text(
                            text = dictResult.translation,
                            fontSize = 15.sp,
                            lineHeight = 22.sp
                        )
                    } else {
                        Text(
                            text = "词典无该词，请切换在线翻译",
                            fontSize = 14.sp,
                            color = Color.Gray
                        )
                    }
                }
                "baidu" -> {
                    if (translationResult != null) {
                        Text(
                            text = translationResult,
                            fontSize = 15.sp,
                            lineHeight = 22.sp
                        )
                    } else {
                        Text(
                            text = "加载中...",
                            fontSize = 14.sp,
                            color = Color.Gray
                        )
                    }
                }
                else -> {
                    Text(
                        text = "请在设置中配置 API Key",
                        fontSize = 14.sp,
                        color = Color.Gray
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            // 操作按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = { /* TODO: 生词本 */ },
                    modifier = Modifier.weight(1f),
                    enabled = false
                ) {
                    Text("生词本", color = Color.Gray)
                }
                TextButton(
                    onClick = { onSpeak(word) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("朗读")
                }
                TextButton(
                    onClick = { /* TODO: AI 分析 */ },
                    modifier = Modifier.weight(1f),
                    enabled = false
                ) {
                    Text("AI分析", color = Color.Gray)
                }
            }
        }
    }
}

@Composable
private fun EngineTab(
    text: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.height(32.dp)
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = when {
                !enabled -> Color.LightGray
                selected -> MaterialTheme.colorScheme.primary
                else -> Color.Gray
            },
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}
