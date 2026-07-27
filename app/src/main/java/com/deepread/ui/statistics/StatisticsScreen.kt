package com.deepread.ui.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.deepread.data.repository.DailyStat
import com.deepread.data.repository.MonthlyStat
import com.deepread.data.repository.YearlyStat
import com.deepread.ui.theme.StatisticsColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(
    viewModel: StatisticsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    // 生命周期监听：onResume 时刷新数据
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.loadStatistics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("统计") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (uiState.error != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "加载失败: ${uiState.error}",
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item { Spacer(modifier = Modifier.height(8.dp)) }

                // 时间范围选择
                item {
                    TimeRangeSelector(
                        selectedRange = uiState.selectedTimeRange,
                        onRangeSelected = { viewModel.selectTimeRange(it) }
                    )
                }

                // 统计信息卡片
                item {
                    StatsInfoCard(uiState = uiState)
                }

                // 图表
                item {
                    when (uiState.selectedTimeRange) {
                        TimeRange.WEEK -> WeeklyChart(stats = uiState.weeklyStats)
                        TimeRange.MONTH -> MonthlyChart(stats = uiState.monthlyStats)
                        TimeRange.YEAR -> YearlyChart(
                            stats = uiState.yearlyStats,
                            onBarClick = { stat ->
                                viewModel.selectMonth(stat.month)
                            }
                        )
                        TimeRange.TOTAL -> TotalChart(
                            stats = uiState.totalYearlyStats,
                            onBarClick = { stat ->
                                viewModel.selectYear(stat.year)
                            }
                        )
                    }
                }

                // 书籍时长列表
                if (uiState.bookStats.isNotEmpty()) {
                    item {
                        Text(
                            text = "书籍阅读时长",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    items(uiState.bookStats) { bookStat ->
                        BookDurationItem(
                            bookTitle = bookStat.bookTitle,
                            durationSeconds = bookStat.durationSeconds
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
fun StatsInfoCard(uiState: StatisticsUiState) {
    val duration = when (uiState.selectedTimeRange) {
        TimeRange.WEEK -> uiState.weeklyStats.sumOf { it.durationSeconds }
        TimeRange.MONTH -> uiState.monthlyStats.sumOf { it.durationSeconds }
        TimeRange.YEAR -> uiState.yearlyStats.sumOf { it.durationSeconds }
        TimeRange.TOTAL -> uiState.totalDurationSeconds
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = StatisticsColor.primary)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            // 阅读时长
            Text(
                text = formatDuration(duration),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 统计信息网格
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatsItem(
                    label = "读过",
                    value = "${uiState.readBookCount}本",
                    color = Color.White
                )
                StatsItem(
                    label = "阅读",
                    value = "${uiState.readDayCount}天",
                    color = Color.White
                )
                StatsItem(
                    label = "笔记",
                    value = "${uiState.noteCount}条",
                    color = Color.White
                )
            }
        }
    }
}

@Composable
fun StatsItem(
    label: String,
    value: String,
    color: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = color.copy(alpha = 0.8f)
        )
    }
}

@Composable
fun TimeRangeSelector(
    selectedRange: TimeRange,
    onRangeSelected: (TimeRange) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        TimeRange.values().forEach { range ->
            val isSelected = range == selectedRange
            val text = when (range) {
                TimeRange.WEEK -> "周"
                TimeRange.MONTH -> "月"
                TimeRange.YEAR -> "年"
                TimeRange.TOTAL -> "总"
            }

            Text(
                text = text,
                modifier = Modifier
                    .clickable { onRangeSelected(range) }
                    .background(
                        color = if (isSelected) StatisticsColor.primary else Color.Transparent,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}

@Composable
fun WeeklyChart(stats: List<DailyStat>) {
    if (stats.isEmpty()) return

    val maxDuration = stats.maxOf { it.durationSeconds }.coerceAtLeast(1)
    val dayNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    ChartCard(title = "本周阅读时长") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom
        ) {
            stats.forEachIndexed { index, stat ->
                BarItem(
                    value = stat.durationSeconds,
                    maxValue = maxDuration,
                    label = dayNames.getOrElse(index) { "" }
                )
            }
        }
    }
}

@Composable
fun MonthlyChart(stats: List<DailyStat>) {
    if (stats.isEmpty()) return

    // 调试：打印前5个stat的date
    android.util.Log.d("MonthlyChart", "stats size=${stats.size}, first5=${stats.take(5).map { it.date }}")

    val maxDuration = stats.maxOf { it.durationSeconds }.coerceAtLeast(1)
    val calendar = java.util.Calendar.getInstance()
    val daysInMonth = calendar.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)

    ChartCard(title = "本月阅读时长") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
        ) {
            // 柱状图区域
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalAlignment = Alignment.Bottom
            ) {
                stats.forEach { stat ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .width(6.dp)
                                .fillMaxHeight(fraction = (stat.durationSeconds.toFloat() / maxDuration).coerceAtLeast(0.01f))
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(StatisticsColor.primary)
                        )
                    }
                }
            }

            // 横轴标签
            Row(
                modifier = Modifier.fillMaxWidth()
            ) {
                stats.forEach { stat ->
                    // 从日期字符串提取日，格式 "2026-07-01"
                    val dayStr = stat.date.split("-").lastOrNull() ?: "0"
                    val day = dayStr.toIntOrNull() ?: 0
                    val showLabel = day == 1 || day % 5 == 0 || day == daysInMonth

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        if (showLabel) {
                            Text(
                                text = "$day",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun YearlyChart(
    stats: List<MonthlyStat>,
    onBarClick: (MonthlyStat) -> Unit = {}
) {
    if (stats.isEmpty()) return

    val maxDuration = stats.maxOf { it.durationSeconds }.coerceAtLeast(1)
    var selectedStat by remember { mutableStateOf<MonthlyStat?>(null) }

    ChartCard(title = "本年阅读时长") {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom
            ) {
                stats.forEach { stat ->
                    val month = stat.month.takeLast(2).toIntOrNull() ?: 0
                    BarItem(
                        value = stat.durationSeconds,
                        maxValue = maxDuration,
                        label = "$month",
                        onClick = {
                            selectedStat = if (selectedStat == stat) null else stat
                        }
                    )
                }
            }

            // 显示详情弹窗
            selectedStat?.let { stat ->
                val month = stat.month.takeLast(2).toIntOrNull() ?: 0
                TooltipPopup(
                    text = "${month}月\n${formatDuration(stat.durationSeconds)}",
                    onClick = {
                        onBarClick(stat)
                        selectedStat = null
                    },
                    onDismiss = { selectedStat = null }
                )
            }
        }
    }
}

@Composable
fun TotalChart(
    stats: List<YearlyStat>,
    onBarClick: (YearlyStat) -> Unit = {}
) {
    if (stats.isEmpty()) return

    val maxDuration = stats.maxOf { it.durationSeconds }.coerceAtLeast(1)
    var selectedStat by remember { mutableStateOf<YearlyStat?>(null) }

    ChartCard(title = "总阅读时长") {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom
            ) {
                stats.forEach { stat ->
                    BarItem(
                        value = stat.durationSeconds,
                        maxValue = maxDuration,
                        label = stat.year,
                        onClick = {
                            selectedStat = if (selectedStat == stat) null else stat
                        }
                    )
                }
            }

            // 显示详情弹窗
            selectedStat?.let { stat ->
                TooltipPopup(
                    text = "${stat.year}年\n${formatDuration(stat.durationSeconds)}",
                    onClick = {
                        onBarClick(stat)
                        selectedStat = null
                    },
                    onDismiss = { selectedStat = null }
                )
            }
        }
    }
}

@Composable
fun ChartCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
fun BarItem(
    value: Int,
    maxValue: Int,
    label: String,
    onClick: (() -> Unit)? = null
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = if (onClick != null) Modifier.clickable { onClick() } else Modifier
    ) {
        Box(
            modifier = Modifier
                .width(24.dp)
                .height((value.toFloat() / maxValue * 120).dp)
                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                .background(StatisticsColor.primary)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun TooltipPopup(
    text: String,
    onClick: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .clickable { onClick() }
                .padding(horizontal = 32.dp),
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(
                containerColor = Color.Black.copy(alpha = 0.8f)
            )
        ) {
            Text(
                text = text,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun BookDurationItem(
    bookTitle: String,
    durationSeconds: Int
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = bookTitle,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = formatDuration(durationSeconds),
                style = MaterialTheme.typography.bodyMedium,
                color = StatisticsColor.primary,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

fun formatDuration(seconds: Int): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60

    return when {
        hours > 0 -> "${hours}小时${minutes}分钟"
        minutes > 0 -> "${minutes}分钟"
        else -> "0分钟"
    }
}
