package com.deepread.ui.translation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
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
    engineTabs: List<EngineTab>,
    onEngineSwitch: (String) -> Unit,
    onSpeak: (String) -> Unit,
    onDismiss: () -> Unit,
    // AI 分析
    grammarResult: String? = null,
    isAnalyzing: Boolean = false,
    onAnalyzeGrammar: () -> Unit = {}
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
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
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "英音", modifier = Modifier.size(18.dp))
                        Text("英", fontSize = 12.sp, modifier = Modifier.padding(start = 2.dp))
                    }
                }
                IconButton(onClick = { onSpeak("${word}_us") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "美音", modifier = Modifier.size(18.dp))
                        Text("美", fontSize = 12.sp, modifier = Modifier.padding(start = 2.dp))
                    }
                }
            }

            // 音标
            if (dictResult?.phonetic?.isNotBlank() == true) {
                Text(text = "/${dictResult.phonetic}/", fontSize = 14.sp, color = Color.Gray)
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            // 引擎 Tab 切换（动态列表）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (tab in engineTabs) {
                    EngineTab(
                        text = tab.displayName,
                        selected = selectedEngine == tab.id,
                        onClick = { onEngineSwitch(tab.id) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 翻译结果
            when (selectedEngine) {
                "dict" -> {
                    if (dictResult != null) {
                        Text(text = dictResult.translation, fontSize = 15.sp, lineHeight = 22.sp)
                    } else {
                        Text(text = "词典无该词，请切换在线翻译", fontSize = 14.sp, color = Color.Gray)
                    }
                }
                else -> {
                    if (translationResult != null) {
                        Text(text = translationResult, fontSize = 15.sp, lineHeight = 22.sp)
                    } else {
                        Text(text = "加载中...", fontSize = 14.sp, color = Color.Gray)
                    }
                }
            }

            // AI 语法分析结果
            if (grammarResult != null || isAnalyzing) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = "AI 分析", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(4.dp))
                if (isAnalyzing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(" 分析中...", fontSize = 13.sp, color = Color.Gray, modifier = Modifier.padding(start = 8.dp))
                    }
                } else if (grammarResult != null) {
                    Text(
                        text = grammarResult,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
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
                // AI 分析按钮：仅在选中支持分析的引擎时可用（词典/经典百度翻译不支持）
                val analysisEnabled = selectedEngine != "dict" && selectedEngine != "baidu"
                TextButton(
                    onClick = onAnalyzeGrammar,
                    modifier = Modifier.weight(1f),
                    enabled = analysisEnabled
                ) {
                    Text("AI分析", color = if (analysisEnabled) Color.Unspecified else Color.Gray)
                }
            }
        }
    }
}

@Composable
private fun EngineTab(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.height(32.dp)
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}
