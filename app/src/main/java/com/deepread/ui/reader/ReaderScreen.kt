package com.deepread.ui.reader

import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.deepread.data.DisplaySettings
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    bookId: Long,
    onBack: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    // 应用亮度设置
    LaunchedEffect(uiState.displaySettings.brightness) {
        val brightness = uiState.displaySettings.brightness
        val window = (context as? android.app.Activity)?.window
        if (window != null) {
            val layoutParams = window.attributes
            layoutParams.screenBrightness = if (brightness < 0) {
                android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            } else {
                brightness.coerceIn(0.01f, 1f)
            }
            window.attributes = layoutParams
        }
    }

    LaunchedEffect(uiState.isDrawerOpen) {
        if (uiState.isDrawerOpen) drawerState.open() else drawerState.close()
    }
    LaunchedEffect(drawerState.isClosed) {
        if (drawerState.isClosed && uiState.isDrawerOpen) {
            viewModel.closeDrawer()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChapterDrawer(
                chapters = uiState.chapters,
                currentChapterIndex = uiState.currentChapterIndex,
                onChapterClick = { index ->
                    viewModel.loadChapter(index)
                    scope.launch { drawerState.close() }
                }
            )
        }
    ) {
        Scaffold(
            topBar = {
                ReaderTopBar(
                    title = uiState.currentChapter?.title ?: uiState.book?.title ?: "",
                    onBack = onBack,
                    onBookmark = { /* TODO */ },
                    onDrawer = { viewModel.openDrawer() }
                )
            },
            bottomBar = {
                ReaderBottomBar(
                    chapterInfo = "${uiState.currentChapterIndex + 1}/${uiState.chapters.size}",
                    onTts = { viewModel.toggleTts() },
                    isTtsPlaying = uiState.isTtsPlaying,
                    onDisplaySettings = { viewModel.toggleDisplaySettings() }
                )
            }
        ) { padding ->
            val chapters = uiState.chapters
            if (chapters.isNotEmpty()) {
                Box(modifier = Modifier.padding(padding)) {
                    ContinuousChapterContent(
                        chapters = chapters,
                        displaySettings = uiState.displaySettings,
                    restoreIndex = uiState.restoreParagraphIndex,
                    restoreScrollOffset = uiState.restoreScrollOffset,
                    restoreChapterIndex = uiState.restoreChapterIndex,
                    onChapterChanged = { chapterIndex ->
                        viewModel.updateCurrentChapter(chapterIndex)
                    },
                    onScrollProgress = { chapterIndex, paragraphIndex, offset ->
                        viewModel.saveProgress(chapterIndex, paragraphIndex, offset)
                    }
                    )

                    // 显示设置面板
                    if (uiState.showDisplaySettings) {
                        DisplaySettingsPanel(
                            settings = uiState.displaySettings,
                            onFontSizeChange = { viewModel.updateFontSize(it) },
                            onLineSpacingChange = { viewModel.updateLineSpacing(it) },
                            onFontFamilyChange = { viewModel.updateFontFamily(it) },
                            onThemeModeChange = { viewModel.updateThemeMode(it) },
                            onBrightnessChange = { viewModel.updateBrightness(it) },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            } else if (uiState.isLoading) {
                Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text("加载中...")
                }
            } else {
                Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text("无内容", color = Color.Gray)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderTopBar(
    title: String,
    onBack: () -> Unit,
    onBookmark: () -> Unit,
    onDrawer: () -> Unit
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
        },
        actions = {
            IconButton(onClick = onBookmark) {
                Icon(Icons.Default.Bookmark, contentDescription = "书签")
            }
            IconButton(onClick = onDrawer) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = "目录")
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    )
}

@Composable
fun ReaderBottomBar(
    chapterInfo: String,
    onTts: () -> Unit,
    isTtsPlaying: Boolean,
    onDisplaySettings: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = chapterInfo, style = MaterialTheme.typography.bodySmall, color = Color.Gray)

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            IconButton(onClick = onTts) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = if (isTtsPlaying) "暂停听书" else "开始听书",
                    tint = if (isTtsPlaying) MaterialTheme.colorScheme.primary else Color.Gray
                )
            }
            IconButton(onClick = onDisplaySettings) {
                Icon(Icons.Default.TextFields, contentDescription = "显示设置", tint = Color.Gray)
            }
        }
    }
}

// 连续滚动模式：所有章节拼成一个 LazyList，无缝衔接
@Composable
fun ContinuousChapterContent(
    chapters: List<com.deepread.data.db.entity.Chapter>,
    modifier: Modifier = Modifier,
    displaySettings: DisplaySettings = DisplaySettings(),
    restoreIndex: Int = 0,
    restoreScrollOffset: Int = 0,
    restoreChapterIndex: Int = 0,
    onChapterChanged: (Int) -> Unit = {},
    onScrollProgress: (Int, Int, Int) -> Unit = { _, _, _ -> }
) {
    val listState = rememberLazyListState()
    val hasRestored = remember { mutableStateOf(false) }

    // 构建所有章节的内容项
    val allItems = remember(chapters) {
        val items = mutableListOf<ChapterContentItem>()
        for ((i, chapter) in chapters.withIndex()) {
            items.add(ChapterContentItem.ChapterHeader(i, chapter.title ?: "第 ${i + 1} 章"))
            val contentItems = parseContentItems(chapter.content)
            for (item in contentItems) {
                items.add(ChapterContentItem.Content(i, item))
            }
        }
        items
    }

    // Bug5：恢复滚动位置（仅在首次加载和目录跳转时触发）
    LaunchedEffect(restoreChapterIndex, restoreIndex, restoreScrollOffset) {
        Log.d("ReaderScreen", "Restore: ch=$restoreChapterIndex, para=$restoreIndex, offset=$restoreScrollOffset, allItems=${allItems.size}")
        if (restoreChapterIndex == 0 && restoreIndex == 0 && restoreScrollOffset == 0) return@LaunchedEffect

        kotlinx.coroutines.delay(300)
        repeat(30) {
            if (listState.layoutInfo.totalItemsCount < allItems.size) {
                kotlinx.coroutines.delay(50)
            } else return@repeat
        }
        val chapterStart = allItems.indexOfFirst {
            it is ChapterContentItem.ChapterHeader && it.chapterIndex == restoreChapterIndex
        }
        if (chapterStart >= 0) {
            val globalIndex = chapterStart + 1 + restoreIndex
            if (globalIndex < allItems.size) {
                Log.d("ReaderScreen", "Restore: scrollToItem($globalIndex, $restoreScrollOffset)")
                listState.scrollToItem(globalIndex, restoreScrollOffset)
                Log.d("ReaderScreen", "Restore done: firstVisible=${listState.firstVisibleItemIndex}")
            }
        }
    }

    // 追踪当前可见章节（allItems 作为 key，数据加载后重启效果）
    LaunchedEffect(listState, allItems) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { index ->
            val item = allItems.getOrNull(index)
            if (item != null) {
                val chapterIndex = when (item) {
                    is ChapterContentItem.ChapterHeader -> item.chapterIndex
                    is ChapterContentItem.Content -> item.chapterIndex
                }
                onChapterChanged(chapterIndex)
                // 保存章节内段落索引
                val chapterStart = allItems.indexOfFirst {
                    it is ChapterContentItem.ChapterHeader && it.chapterIndex == chapterIndex
                }
                val localIndex = if (chapterStart >= 0 && item is ChapterContentItem.Content) {
                    index - chapterStart - 1
                } else 0
                onScrollProgress(chapterIndex, maxOf(0, localIndex), listState.firstVisibleItemScrollOffset)
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        itemsIndexed(allItems) { _, item ->
            when (item) {
                is ChapterContentItem.ChapterHeader -> {
                    if (item.chapterIndex > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 24.dp, horizontal = 32.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                    Text(
                        text = item.title,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                is ChapterContentItem.Content -> {
                    when (val contentItem = item.item) {
                        is ContentItem.Image -> {
                            val file = File(contentItem.path)
                            if (file.exists()) {
                                val bitmap = remember(file.path) {
                                    try { android.graphics.BitmapFactory.decodeFile(file.path) } catch (_: Exception) { null }
                                }
                                if (bitmap != null) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 8.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        contentScale = ContentScale.FillWidth
                                    )
                                }
                            }
                        }
                        is ContentItem.Table -> {
                            Text(
                                text = contentItem.text,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Gray
                            )
                        }
                        is ContentItem.Text -> {
                            if (contentItem.text.isNotBlank()) {
                                RichParagraph(
                                    text = contentItem.text,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                                    firstLineIndent = true,
                                    fontSize = displaySettings.fontSize,
                                    lineSpacing = displaySettings.lineSpacing,
                                    fontFamily = when (displaySettings.fontFamily) {
                                        com.deepread.data.FontFamily.SERIF -> androidx.compose.ui.text.font.FontFamily.Serif
                                        com.deepread.data.FontFamily.MONOSPACE -> androidx.compose.ui.text.font.FontFamily.Monospace
                                        else -> androidx.compose.ui.text.font.FontFamily.Default
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

sealed class ChapterContentItem {
    data class ChapterHeader(val chapterIndex: Int, val title: String) : ChapterContentItem()
    data class Content(val chapterIndex: Int, val item: ContentItem) : ChapterContentItem()
}

// 旧版单章节组件（保留用于其他场景）
@Composable
fun ChapterContent(
    content: String,
    modifier: Modifier = Modifier,
    restoreIndex: Int = 0,
    restoreScrollOffset: Int = 0,
    onVisibleRangeChanged: (first: Int, scrollOffset: Int) -> Unit = { _, _ -> },
    onReachBottom: () -> Unit = {},
    onReachTop: () -> Unit = {}
) {
    val listState = rememberLazyListState()
    val contentItems = remember(content) { parseContentItems(content) }
    val hasTriggeredBottom = remember { mutableStateOf(false) }
    val hasTriggeredTop = remember { mutableStateOf(false) }
    val hasRestored = remember { mutableStateOf(false) }
    val userHasScrolled = remember { mutableStateOf(false) }

    // Bug5：保存滚动位置（item index + offset）
    LaunchedEffect(listState) {
        snapshotFlow {
            Pair(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }.collect { (index, offset) ->
            onVisibleRangeChanged(index, offset)
        }
    }

    // Bug5+Bug7：章节内容变化时重置并恢复滚动位置
    LaunchedEffect(content) {
        hasTriggeredBottom.value = false
        hasTriggeredTop.value = false
        hasRestored.value = false
        userHasScrolled.value = false
        // 等待新内容布局完成
        kotlinx.coroutines.delay(200)
        repeat(30) {
            if (listState.layoutInfo.totalItemsCount < contentItems.size) {
                kotlinx.coroutines.delay(50)
            } else return@repeat
        }
        if (restoreIndex > 0 && restoreIndex < contentItems.size) {
            listState.scrollToItem(restoreIndex, restoreScrollOffset)
        } else {
            listState.scrollToItem(0)
        }
        hasRestored.value = true
    }

    // Bug7：滚动停止后检测底部/顶部
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { isScrolling ->
            if (!isScrolling && hasRestored.value && userHasScrolled.value) {
                checkAutoAdvance(listState, contentItems.size, hasTriggeredBottom, onReachBottom)
                checkAutoRetreat(listState, hasTriggeredTop, onReachTop)
            }
            if (isScrolling) {
                userHasScrolled.value = true
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        itemsIndexed(contentItems) { _, item ->
            when (item) {
                is ContentItem.Image -> {
                    val file = File(item.path)
                    val exists = file.exists()
                    if (exists) {
                        // Bug1 修复：用 BitmapFactory 直接解码，避免 Coil 加载内部存储文件问题
                        val bitmap = remember(file.path) {
                            try {
                                android.graphics.BitmapFactory.decodeFile(file.path)
                            } catch (_: Exception) { null }
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                contentScale = ContentScale.FillWidth
                            )
                        } else {
                            Log.e("ReaderScreen", "Bitmap decode failed: ${file.path}")
                            Text(
                                text = "[图片解码失败]",
                                modifier = Modifier.padding(vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Gray
                            )
                        }
                    } else {
                        Log.w("ReaderScreen", "Image file not found: ${item.path}")
                        Text(
                            text = "[图片加载失败]",
                            modifier = Modifier.padding(vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray
                        )
                    }
                }
                is ContentItem.Table -> {
                    Text(
                        text = item.text,
                        modifier = Modifier.padding(vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray
                    )
                }
                is ContentItem.Text -> {
                    if (item.text.isNotBlank()) {
                        RichParagraph(
                            text = item.text,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

// Bug7：自动翻章检测辅助函数
private fun checkAutoAdvance(
    listState: LazyListState,
    contentItemCount: Int,
    hasTriggered: MutableState<Boolean>,
    onReachBottom: () -> Unit
) {
    val layoutInfo = listState.layoutInfo
    val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
    val totalItems = layoutInfo.totalItemsCount
    if (totalItems > 0 && lastVisible >= totalItems - 1 && !hasTriggered.value) {
        Log.d("ReaderScreen", "Auto-advance: lastVisible=$lastVisible, total=$totalItems")
        hasTriggered.value = true
        onReachBottom()
    }
}

// Bug7：向上翻章检测
private fun checkAutoRetreat(
    listState: LazyListState,
    hasTriggered: MutableState<Boolean>,
    onReachTop: () -> Unit
) {
    val firstVisible = listState.firstVisibleItemIndex
    val firstOffset = listState.firstVisibleItemScrollOffset
    if (firstVisible == 0 && firstOffset == 0 && !hasTriggered.value) {
        Log.d("ReaderScreen", "Auto-retreat: at top")
        hasTriggered.value = true
        onReachTop()
    }
}

sealed class ContentItem {
    data class Image(val path: String) : ContentItem()
    data class Table(val text: String) : ContentItem()
    data class Text(val text: String) : ContentItem()
}

fun parseContentItems(content: String): List<ContentItem> {
    val items = mutableListOf<ContentItem>()
    // 按双换行分割段落（\n\n）
    val paragraphs = content.split(Regex("\n{2,}"))

    for (paragraph in paragraphs) {
        val trimmed = paragraph.trim()
        if (trimmed.isBlank()) continue

        // 检查段落内是否有图片/表格标记
        val lines = trimmed.split("\n")
        val textBuffer = StringBuilder()

        for (line in lines) {
            val lineTrimmed = line.trim()
            when {
                lineTrimmed.startsWith("[图片:") && lineTrimmed.endsWith("]") -> {
                    if (textBuffer.isNotBlank()) {
                        items.add(ContentItem.Text(textBuffer.toString().trim()))
                        textBuffer.clear()
                    }
                    val path = lineTrimmed.removePrefix("[图片:").removeSuffix("]")
                    items.add(ContentItem.Image(path))
                }
                lineTrimmed.startsWith("[表格]") -> {
                    if (textBuffer.isNotBlank()) {
                        items.add(ContentItem.Text(textBuffer.toString().trim()))
                        textBuffer.clear()
                    }
                    items.add(ContentItem.Table(lineTrimmed))
                }
                else -> {
                    if (textBuffer.isNotEmpty()) textBuffer.append("\n")
                    textBuffer.append(lineTrimmed)
                }
            }
        }

        if (textBuffer.isNotBlank()) {
            items.add(ContentItem.Text(textBuffer.toString().trim()))
        }
    }

    return items
}

@Composable
fun RichParagraph(
    text: String,
    modifier: Modifier = Modifier,
    firstLineIndent: Boolean = false,
    fontSize: Int = 18,
    lineSpacing: Float = 1.8f,
    fontFamily: androidx.compose.ui.text.font.FontFamily = androidx.compose.ui.text.font.FontFamily.Default
) {
    val annotatedString = buildAnnotatedString {
        // 首行缩进：加两个全角空格
        if (firstLineIndent) {
            append("\u3000\u3000")
        }
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > 0) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append(text[i])
                        i++
                    }
                }
                text.startsWith("*", i) && !text.startsWith("**", i) -> {
                    val end = text.indexOf("*", i + 1)
                    if (end > 0) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    } else {
                        append(text[i])
                        i++
                    }
                }
                else -> {
                    append(text[i])
                    i++
                }
            }
        }
    }

    Text(
        text = annotatedString,
        modifier = modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = fontSize.sp,
            lineHeight = (fontSize * lineSpacing).sp,
            fontFamily = fontFamily
        )
    )
}

@Composable
fun ChapterDrawer(
    chapters: List<com.deepread.data.db.entity.Chapter>,
    currentChapterIndex: Int,
    onChapterClick: (Int) -> Unit
) {
    ModalDrawerSheet(modifier = Modifier.width(280.dp)) {
        Text(
            text = "目录",
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        HorizontalDivider()
        LazyColumn {
            itemsIndexed(chapters) { index, chapter ->
                val isSelected = index == currentChapterIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onChapterClick(index) }
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                            else Color.Transparent
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(4.dp, 16.dp)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else Color.Transparent
                            )
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = chapter.title ?: "第 ${index + 1} 章",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isSelected) MaterialTheme.colorScheme.primary
                               else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
