package com.deepread.ui.reader

import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Surface
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.deepread.data.DisplaySettings
import com.deepread.tts.TtsState
import com.deepread.ui.translation.TranslationCard
import com.deepread.ui.translation.TranslationViewModel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    bookId: Long,
    onBack: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel(),
    translationViewModel: TranslationViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val translationUiState by translationViewModel.uiState.collectAsState()
    val ttsState by viewModel.ttsState.collectAsState()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    // 角标（注/译）弹窗状态
    var annotationState by remember { mutableStateOf<Pair<String, String>?>(null) }

    // 生命周期监听：onResume 开始计时，onPause 暂停并保存时长
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> viewModel.onResume()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> viewModel.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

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
        // 显式启用系统滚动截图（ScrollCapture，Android 11+）
        // 确保即使某些 ROM 默认禁用，系统截屏后也能出现"长截图"并自动拼接
        LocalView.current.isScrollCaptureEnabled = true
        var showLongScreenshot by remember { mutableStateOf(false) }
        Scaffold(
            topBar = {
                ReaderTopBar(
                    title = uiState.currentChapter?.title ?: uiState.book?.title ?: "",
                    onBack = onBack,
                    onBookmark = { viewModel.toggleBookmarkList() },
                    onNote = { viewModel.toggleNoteList() },
                    onDrawer = { viewModel.openDrawer() },
                    onScreenshot = { showLongScreenshot = true }
                )
            },
            bottomBar = {
                Column {
                    // TTS 控制条（朗读时显示）
                    if (ttsState.isPlaying || ttsState.isPaused) {
                        var showTimerDialog by remember { mutableStateOf(false) }

                        TtsControlBar(
                            ttsState = ttsState,
                            onPlayPause = { viewModel.toggleTts() },
                            onStop = { viewModel.stopTts() },
                            onPrevious = { viewModel.ttsPrevious() },
                            onNext = { viewModel.ttsNext() },
                            onSpeedChange = { viewModel.setTtsSpeed(it) },
                            onTimerClick = { showTimerDialog = true },
                            onClose = { viewModel.stopTts() }
                        )

                        if (showTimerDialog) {
                            AlertDialog(
                                onDismissRequest = { showTimerDialog = false },
                                title = { Text("定时停止") },
                                text = {
                                    Column {
                                        listOf(15, 20, 30, 60).forEach { minutes ->
                                            TextButton(onClick = {
                                                viewModel.setTtsTimer(minutes)
                                                showTimerDialog = false
                                            }) {
                                                Text("${minutes} 分钟")
                                            }
                                        }
                                    }
                                },
                                confirmButton = {},
                                dismissButton = {
                                    TextButton(onClick = { showTimerDialog = false }) {
                                        Text("取消")
                                    }
                                }
                            )
                        }
                    }

                    // TTS错误提示对话框
                    if (uiState.ttsErrorMessage != null) {
                        AlertDialog(
                            onDismissRequest = { viewModel.clearTtsError() },
                            title = { Text("朗读功能不可用") },
                            text = { Text(uiState.ttsErrorMessage!!) },
                            confirmButton = {
                                TextButton(onClick = {
                                    viewModel.clearTtsError()
                                    // 跳转到TTS设置页面
                                    try {
                                        context.startActivity(android.content.Intent("com.android.settings.TTS_SETTINGS"))
                                    } catch (e: Exception) {
                                        android.util.Log.e("ReaderScreen", "Failed to open TTS settings", e)
                                    }
                                }) {
                                    Text("去设置")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { viewModel.clearTtsError() }) {
                                    Text("取消")
                                }
                            }
                        )
                    }

                    ReaderBottomBar(
                        chapterInfo = "${uiState.currentChapterIndex + 1}/${uiState.chapters.size}",
                        onTts = { viewModel.toggleTts() },
                        isTtsPlaying = ttsState.isPlaying,
                        onDisplaySettings = { viewModel.toggleDisplaySettings() }
                    )
                }
            }
        ) { padding ->
            val chapters = uiState.chapters
            if (chapters.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .padding(padding)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Final)
                                    event.changes.forEach { change ->
                                        viewModel.onTouchEvent(android.view.MotionEvent.obtain(
                                            change.uptimeMillis,
                                            change.uptimeMillis,
                                            if (change.pressed) android.view.MotionEvent.ACTION_DOWN else android.view.MotionEvent.ACTION_UP,
                                            change.position.x,
                                            change.position.y,
                                            0
                                        ))
                                    }
                                }
                            }
                        }
                ) {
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
                        },
                        onWordClick = { word ->
                            translationViewModel.showTranslation(word)
                        },
                        onNoteClick = { text ->
                            viewModel.showNoteDialog(text)
                        },
                        onHighlightClick = { text ->
                            viewModel.addHighlight(text, "red")
                        },
                        onHighlightEditClick = { highlightId ->
                            val highlight = uiState.highlights.find { it.id == highlightId }
                            if (highlight != null) {
                                if (highlight.noteId != null) {
                                    // 有关联笔记 → 编辑笔记
                                    val note = uiState.notes.find { it.id == highlight.noteId }
                                    if (note != null) viewModel.editNote(note)
                                } else {
                                    // 无关联笔记 → 打开添加笔记对话框
                                    viewModel.showNoteDialog(highlight.selectedText)
                                }
                            }
                        },
                        highlights = uiState.highlights,
                        scrollToParagraphIndex = viewModel.scrollToItem.collectAsState().value,
                        highlightParagraphIndex = ttsState.highlightParagraphIndex,
                        highlightStartOffset = ttsState.highlightStartOffset,
                        highlightEndOffset = ttsState.highlightEndOffset,
                        chapterContent = uiState.currentChapter?.content,
                        showTtsControlBar = ttsState.isPlaying || ttsState.isPaused,
                        isTtsPlaying = ttsState.isPlaying,
                        onAnnotationClick = { label, content ->
                            annotationState = label to content
                        },
                        showLongScreenshot = showLongScreenshot,
                        onCloseLongScreenshot = { showLongScreenshot = false }
                    )

                    // 角标（注/译）弹窗
                    annotationState?.let { (label, content) ->
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { annotationState = null },
                            title = { Text(text = "【$label】", fontWeight = FontWeight.Bold) },
                            text = {
                                Text(
                                    text = content.ifBlank { "这是「$label」标记的注释位置。" },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            confirmButton = {
                                androidx.compose.material3.TextButton(onClick = { annotationState = null }) {
                                    Text("知道了")
                                }
                            }
                        )
                    }

                    // 显示设置面板
                    if (uiState.showDisplaySettings) {
                        DisplaySettingsPanel(
                            settings = uiState.displaySettings,
                            onFontSizeChange = { viewModel.updateFontSize(it) },
                            onLineSpacingChange = { viewModel.updateLineSpacing(it) },
                            onFontFamilyChange = { viewModel.updateFontFamily(it) },
                            onThemeModeChange = { viewModel.updateThemeMode(it) },
                            onBrightnessChange = { viewModel.updateBrightness(it) },
                            onClose = { viewModel.toggleDisplaySettings() },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }

                    // 翻译卡片
                    if (translationUiState.showCard) {
                        TranslationCard(
                            word = translationUiState.selectedText,
                            dictResult = translationUiState.dictResult,
                            translationResult = translationUiState.translationResult,
                            selectedEngine = translationUiState.selectedEngine,
                            engineTabs = translationUiState.engineTabs,
                            onEngineSwitch = { translationViewModel.switchEngine(it) },
                            onSpeak = { translationViewModel.speak(it) },
                            onDismiss = { translationViewModel.dismiss() },
                            grammarResult = translationUiState.grammarResult,
                            isAnalyzing = translationUiState.isAnalyzing,
                            onAnalyzeGrammar = { translationViewModel.analyzeGrammar() }
                        )
                    }

                    // 书签列表
                    if (uiState.showBookmarkList) {
                        BookmarkListSheet(
                            bookmarks = uiState.bookmarks,
                            chapters = uiState.chapters,
                            onBookmarkClick = { bookmark -> viewModel.jumpToBookmark(bookmark) },
                            onDeleteBookmark = { bookmark -> viewModel.deleteBookmark(bookmark) },
                            onAddBookmark = { viewModel.addBookmark() },
                            onDismiss = { viewModel.closeBookmarkList() }
                        )
                    }

                    // 笔记对话框
                    if (uiState.showNoteDialog) {
                        val editingNote = uiState.editingNote
                        NoteDialog(
                            selectedText = uiState.noteSelectedText,
                            initialContent = editingNote?.noteContent ?: "",
                            isEditMode = editingNote != null,
                            onSave = { noteContent ->
                                if (editingNote != null) {
                                    viewModel.updateNote(noteContent)
                                } else {
                                    viewModel.saveNote(noteContent)
                                }
                            },
                            onDismiss = { viewModel.closeNoteDialog() }
                        )
                    }

                    // 笔记列表
                    if (uiState.showNoteList) {
                        NoteListSheet(
                            notes = uiState.notes,
                            highlights = uiState.highlights,
                            chapters = uiState.chapters,
                            onNoteClick = { note -> viewModel.jumpToNote(note) },
                            onNoteEdit = { note -> viewModel.editNote(note) },
                            onDeleteNote = { note -> viewModel.deleteNote(note) },
                            onHighlightClick = { highlight -> viewModel.jumpToHighlight(highlight) },
                            onDeleteHighlight = { highlight -> viewModel.deleteHighlight(highlight) },
                            onDismiss = { viewModel.closeNoteList() }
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
    onNote: () -> Unit,
    onDrawer: () -> Unit,
    onScreenshot: () -> Unit = {}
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
            IconButton(onClick = onNote) {
                Icon(Icons.Default.Edit, contentDescription = "笔记")
            }
            IconButton(onClick = onDrawer) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = "目录")
            }
            IconButton(onClick = onScreenshot) {
                Icon(
                    Icons.Default.CropFree,
                    contentDescription = "长截屏",
                    tint = MaterialTheme.colorScheme.primary
                )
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = if (isTtsPlaying) "暂停听书" else "开始听书",
                        tint = if (isTtsPlaying) MaterialTheme.colorScheme.primary else Color.Gray,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "朗读",
                        fontSize = 12.sp,
                        color = if (isTtsPlaying) MaterialTheme.colorScheme.primary else Color.Gray,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                }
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
    onScrollProgress: (Int, Int, Int) -> Unit = { _, _, _ -> },
    onWordClick: ((String) -> Unit)? = null,
    onNoteClick: ((String) -> Unit)? = null,
    onHighlightClick: ((String) -> Unit)? = null,
    onHighlightEditClick: ((Long) -> Unit)? = null,
    onAnnotationClick: ((label: String, content: String) -> Unit)? = null,
    highlights: List<com.deepread.data.db.entity.Highlight> = emptyList(),
    scrollToParagraphIndex: Int? = null,
    highlightParagraphIndex: Int = -1,
    highlightStartOffset: Int = -1,
    highlightEndOffset: Int = -1,
    chapterContent: String? = null,
    showTtsControlBar: Boolean = false,
    isTtsPlaying: Boolean = false,
    showLongScreenshot: Boolean = false,
    onCloseLongScreenshot: () -> Unit = {}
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

    // 将 paragraphIndex（段落在章节内的索引）转换为 allItemsIndex
    // 通过匹配段落文本来定位
    fun paragraphToAllItemsIndex(paragraphIndex: Int): Int {
        if (paragraphIndex < 0 || chapterContent == null) return -1
        val paragraphs = chapterContent.split(Regex("\n{2,}")).filter { it.isNotBlank() }
        val targetParagraph = paragraphs.getOrNull(paragraphIndex) ?: return -1
        val targetText = targetParagraph.trim().take(50)

        for ((idx, item) in allItems.withIndex()) {
            if (item is ChapterContentItem.Content && item.item is ContentItem.Text) {
                val itemText = (item.item as ContentItem.Text).text.trim().take(50)
                if (itemText == targetText) {
                    return idx
                }
            }
        }
        return -1
    }

    // 转换后的 allItemsIndex
    val scrollToAllItemsIndex = if (scrollToParagraphIndex != null) paragraphToAllItemsIndex(scrollToParagraphIndex) else null
    val highlightAllItemsIndex = paragraphToAllItemsIndex(highlightParagraphIndex)

    // TTS 自动滚动（只在播放时触发，只滚动到不可见的段落）
    LaunchedEffect(scrollToAllItemsIndex, isTtsPlaying) {
        if (isTtsPlaying && scrollToAllItemsIndex != null && scrollToAllItemsIndex >= 0 && scrollToAllItemsIndex < allItems.size) {
            val firstVisible = listState.firstVisibleItemIndex
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (scrollToAllItemsIndex < firstVisible || scrollToAllItemsIndex > lastVisible) {
                listState.animateScrollToItem(scrollToAllItemsIndex)
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        itemsIndexed(allItems) { index, item ->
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
                                    val isIcon = bitmap.width <= 150 && bitmap.height <= 150
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .then(
                                                if (isIcon)
                                                    Modifier.size(32.dp)
                                                else
                                                    Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 20.dp, vertical = 8.dp)
                                                        .clip(RoundedCornerShape(4.dp))
                                            ),
                                        contentScale = if (isIcon) ContentScale.Fit else ContentScale.FillWidth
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
                                val isHighlighted = index == highlightAllItemsIndex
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
                                    },
                                    onWordClick = onWordClick,
                                    onNoteClick = onNoteClick,
                                    onHighlightClick = onHighlightClick,
                                    onHighlightEditClick = onHighlightEditClick,
                                    onAnnotationClick = onAnnotationClick,
                                    highlights = highlights.filter { it.chapterIndex == item.chapterIndex && it.paragraphIndex == contentItem.paragraphIndex },
                                    highlightStart = if (isHighlighted) highlightStartOffset else -1,
                                    highlightEnd = if (isHighlighted) highlightEndOffset else -1
                                )
                            }
                        }
                    }
                }
            }
        }
        // 底部间距：基础80dp + TTS控制条高度（约120dp）
        val bottomPadding = if (showTtsControlBar) 200.dp else 80.dp
        item { Spacer(modifier = Modifier.height(bottomPadding)) }
    }

    if (showLongScreenshot) {
        LongScreenshotDialog(
            allItems = allItems,
            displaySettings = displaySettings,
            currentVisibleIndex = listState.firstVisibleItemIndex,
            onDismiss = onCloseLongScreenshot
        )
    }
}

// ===================== 长截屏（Long Screenshot）=====================

enum class ScreenshotScope(val label: String) {
    CHAPTER("本章"),
    FROM_HERE("从当前位置"),
    BOOK("全书")
}

/**
 * 计算长截屏截取范围 [start, end)。
 * - BOOK：整本
 * - CHAPTER：当前可见章节（含章节标题）到下一章标题之前
 * - FROM_HERE：从当前可见段落到本章末尾
 */
fun computeScreenshotRange(
    allItems: List<ChapterContentItem>,
    currentVisibleIndex: Int,
    mode: ScreenshotScope
): Pair<Int, Int> {
    if (allItems.isEmpty()) return 0 to 0
    val safeIndex = currentVisibleIndex.coerceIn(0, allItems.lastIndex)
    return when (mode) {
        ScreenshotScope.BOOK -> 0 to allItems.size
        ScreenshotScope.CHAPTER, ScreenshotScope.FROM_HERE -> {
            var headerIdx = safeIndex
            while (headerIdx >= 0 && allItems[headerIdx] !is ChapterContentItem.ChapterHeader) headerIdx--
            if (headerIdx < 0) headerIdx = 0
            var nextHeader = -1
            for (i in safeIndex + 1 until allItems.size) {
                if (allItems[i] is ChapterContentItem.ChapterHeader) { nextHeader = i; break }
            }
            val end = if (nextHeader >= 0) nextHeader else allItems.size
            val start = if (mode == ScreenshotScope.FROM_HERE) {
                if (allItems[safeIndex] is ChapterContentItem.ChapterHeader) headerIdx else safeIndex
            } else headerIdx
            start to end
        }
    }
}

/** 将 Bitmap 存入系统相册（Pictures/DeepRead），返回可分享的 MediaStore Uri；失败返回 null。 */
fun saveBitmapToGallery(context: android.content.Context, bitmap: Bitmap): Uri? {
    val filename = "DeepRead_${System.currentTimeMillis()}.png"
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, filename)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DeepRead")
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    return try {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        uri
    } catch (e: Exception) {
        try { context.contentResolver.delete(uri, null, null) } catch (_: Exception) {}
        null
    }
}

/** 通过系统分享面板分享图片 Uri。 */
fun shareImageUri(context: android.content.Context, uri: Uri) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "分享长图"))
}

// ─────────────────────────────────────────────────────
// 长截屏：经典 Android Canvas 渲染（不依赖 Compose 版本）
// ─────────────────────────────────────────────────────

/** 角标标记正则，与 RichParagraph 保持一致 */
private val ANNOTATION_REGEX = Regex("\\^([^|]+)\\|([^\\^]*)\\^")

/**
 * 将内容项列表渲染为一张完整 Bitmap（使用 TextPaint + StaticLayout + Canvas）。
 * - 文字：自动换行，首行缩进两格，角标转为 [注: content] 内联文本
 * - 图片：解码文件并按宽度缩放绘制
 * - 表格：灰色小字
 * - 章节标题：加粗大字 + 分隔线
 *
 * @param context   用于资源读取（density / 字体）
 * @param items     全部内容项列表
 * @param rangeStart 截取起始索引（含）
 * @param rangeEnd   截取结束索引（不含）
 * @param displaySettings 字号/行距/字体设置
 * @param widthPx   目标 Bitmap 宽度（通常 = 屏幕宽度 px）
 */
@Suppress("DEPRECATION")
private fun renderItemsToBitmap(
    context: android.content.Context,
    items: List<ChapterContentItem>,
    rangeStart: Int,
    rangeEnd: Int,
    displaySettings: DisplaySettings,
    widthPx: Int
): Bitmap {
    val density = context.resources.displayMetrics.density
    val paddingPx = (20f * density).toInt()
    val contentWidth = widthPx - 2 * paddingPx

    // ── Paint 初始化 ──
    val bodyTextSize = displaySettings.fontSize * density
    val lineSpacingMult = displaySettings.lineSpacing

    val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = bodyTextSize
        color = AndroidColor.BLACK
        // 字体映射
        typeface = when (displaySettings.fontFamily) {
            com.deepread.data.FontFamily.SERIF -> Typeface.SERIF
            com.deepread.data.FontFamily.MONOSPACE -> Typeface.MONOSPACE
            else -> Typeface.DEFAULT
        }
    }

    val titlePaint = TextPaint(bodyPaint).apply {
        textSize = bodyTextSize * 1.4f
        isFakeBoldText = true
    }

    val tablePaint = TextPaint(bodyPaint).apply {
        textSize = bodyTextSize * 0.85f
        color = AndroidColor.GRAY
    }

    // ── 第一遍：测量总高度 ──
    var totalHeight = paddingPx
    val measuredHeights = mutableListOf<Int>()

    for (i in rangeStart until rangeEnd) {
        val h = measureItemHeight(items[i], contentWidth, bodyPaint, titlePaint, tablePaint, density)
        measuredHeights.add(h)
        totalHeight += h
    }
    totalHeight += paddingPx + (40 * density).toInt() // 底部留白

    // ── 创建 Bitmap & Canvas ──
    val bitmap = Bitmap.createBitmap(widthPx, totalHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    // 背景：根据主题取色（SEPIA 用米白，其他用 surface 近似）
    val bgColor = when (displaySettings.themeMode) {
        com.deepread.data.ThemeMode.SEPIA -> AndroidColor.rgb(0xF5, 0xF0, 0xE1)  // 米白
        com.deepread.data.ThemeMode.DARK -> AndroidColor.rgb(0x2B, 0x2B, 0x2B)   // 深色
        else -> AndroidColor.rgb(0xFA, 0xFA, 0xFA)       // 近白
    }
    canvas.drawColor(bgColor)

    // 文字颜色也随主题
    val textColor = when (displaySettings.themeMode) {
        com.deepread.data.ThemeMode.SEPIA -> AndroidColor.rgb(0x5D, 0x4B, 0x32)   // 深棕
        com.deepread.data.ThemeMode.DARK -> AndroidColor.rgb(0xE0, 0xE0, 0xE0)    // 浅灰
        else -> AndroidColor.BLACK
    }
    bodyPaint.color = textColor
    titlePaint.color = textColor

    // ── 第二遍：逐项绘制 ──
    var y = paddingPx.toFloat()
    for ((idx, i) in (rangeStart until rangeEnd).withIndex()) {
        y = drawItem(canvas, items[i], y, contentWidth, paddingPx,
            bodyPaint, titlePaint, tablePaint, density, lineSpacingMult)
    }

    return bitmap
}

/** 测量单个内容项的像素高度。 */
@Suppress("DEPRECATION")
private fun measureItemHeight(
    item: ChapterContentItem,
    contentWidth: Int,
    bodyPaint: TextPaint,
    titlePaint: TextPaint,
    tablePaint: TextPaint,
    density: Float
): Int = when (item) {
    is ChapterContentItem.ChapterHeader -> {
        // 标题可能多行
        val layout = StaticLayout.Builder.obtain(item.title, 0, item.title.length,
            titlePaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.3f)
            .build()
        (12 * density).toInt() + layout.height + (12 * density).toInt() // padding + text + padding
    }
    is ChapterContentItem.Content -> when (val ci = item.item) {
        is ContentItem.Text -> {
            if (ci.text.isBlank()) 0
            else {
                val plainText = preparePlainText(ci.text)
                val layout = StaticLayout.Builder.obtain(plainText, 0, plainText.length,
                    bodyPaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0f, 1.8f)
                    .build()
                (6 * density).toInt() + layout.height + (6 * density).toInt() // vertical padding
            }
        }
        is ContentItem.Image -> {
            // 图片高度按 4:3 估算，实际 draw 时会按真实比例
            (8 * density).toInt() + (contentWidth * 3 / 4) + (8 * density).toInt()
        }
        is ContentItem.Table -> {
            val layout = StaticLayout.Builder.obtain(ci.text, 0, ci.text.length,
                tablePaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.4f)
                .build()
            (8 * density).toInt() + layout.height
        }
    }
}

/** 在 Canvas 的 y 位置绘制一个内容项，返回绘制后的新 y。 */
@Suppress("DEPRECATION")
private fun drawItem(
    canvas: Canvas,
    item: ChapterContentItem,
    y: Float,
    contentWidth: Int,
    paddingLeft: Int,
    bodyPaint: TextPaint,
    titlePaint: TextPaint,
    tablePaint: TextPaint,
    density: Float,
    lineSpacingMult: Float
): Float = when (item) {
    is ChapterContentItem.ChapterHeader -> {
        var cy = y + 12 * density
        if (item.chapterIndex > 0) {
            // 分隔线
            cy += 12 * density
            val lineY = cy
            canvas.drawLine(paddingLeft.toFloat(), lineY,
                (paddingLeft + contentWidth).toFloat(), lineY,
                Paint().apply { color = AndroidColor.LTGRAY; strokeWidth = density / 2f })
            cy += 12 * density
        }
        val layout = StaticLayout.Builder.obtain(item.title, 0, item.title.length,
            titlePaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.3f)
            .build()
        canvas.save()
        canvas.translate(paddingLeft.toFloat(), cy)
        layout.draw(canvas)
        canvas.restore()
        cy + layout.height + 12 * density
    }
    is ChapterContentItem.Content -> when (val ci = item.item) {
        is ContentItem.Text -> {
            if (ci.text.isBlank()) y
            else {
                val cy = y + 6 * density
                val plainText = preparePlainText(ci.text)
                val layout = StaticLayout.Builder.obtain(plainText, 0, plainText.length,
                    bodyPaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0f, lineSpacingMult)
                    .build()
                canvas.save()
                canvas.translate(paddingLeft.toFloat(), cy)
                layout.draw(canvas)
                canvas.restore()
                cy + layout.height + 6 * density
            }
        }
        is ContentItem.Image -> {
            val cy = y + 8 * density
            val file = java.io.File(ci.path)
            if (file.exists()) {
                val srcBmp = android.graphics.BitmapFactory.decodeFile(file.path)
                if (srcBmp != null && srcBmp.width > 0) {
                    val scaled = Bitmap.createScaledBitmap(srcBmp, contentWidth,
                        (contentWidth * srcBmp.height / srcBmp.width.toFloat()).toInt(), true)
                    srcBmp.recycle()
                    canvas.drawBitmap(scaled, paddingLeft.toFloat(), cy, null)
                    scaled.recycle()
                    cy + scaled.height + 8 * density
                } else {
                    srcBmp?.recycle()
                    cy + (contentWidth * 3 / 4) // fallback
                }
            } else cy + (contentWidth * 3 / 4)
        }
        is ContentItem.Table -> {
            val cy = y + 8 * density
            val layout = StaticLayout.Builder.obtain(ci.text, 0, ci.text.length,
                tablePaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.4f)
                .build()
            canvas.save()
            canvas.translate(paddingLeft.toFloat(), cy)
            layout.draw(canvas)
            canvas.restore()
            cy + layout.height + 4 * density
        }
    }
}

/**
 * 将含角标标记的纯文本转换为截图用的普通文本：
 * ^label|content^ → [label: content]
 * 首行添加两格全角空格缩进（与 RichParagraph.firstLineIndent 一致）。
 */
private fun preparePlainText(text: String): String {
    val replaced = ANNOTATION_REGEX.replace(text) { match ->
        val label = match.groupValues[1]
        val content = match.groupValues[2]
        if (content.isNotBlank()) "[$label: $content]" else "[$label]"
    }
    return "\u3000\u3000$replaced" // 首行缩进
}

@Composable
fun LongScreenshotDialog(
    allItems: List<ChapterContentItem>,
    displaySettings: DisplaySettings,
    currentVisibleIndex: Int,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var scopeMode by remember { mutableStateOf(ScreenshotScope.CHAPTER) }
    val (rangeStart, rangeEnd) = remember(allItems, currentVisibleIndex, scopeMode) {
        computeScreenshotRange(allItems, currentVisibleIndex, scopeMode)
    }

    var isBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    fun captureAndConsume(share: Boolean) {
        if (rangeStart >= rangeEnd) {
            statusMessage = "当前范围没有可截取的内容"
            return
        }
        isBusy = true
        statusMessage = null
        scope.launch {
            try {
                // 使用经典 Android Canvas API 渲染（不依赖 Compose 版本）
                val screenWidthPx = context.resources.displayMetrics.widthPixels
                val bitmap = renderItemsToBitmap(context, allItems, rangeStart, rangeEnd, displaySettings, screenWidthPx)
                val uri = saveBitmapToGallery(context, bitmap)
                bitmap.recycle()
                if (uri != null) {
                    statusMessage = "已保存到相册 Pictures/DeepRead"
                    if (share) shareImageUri(context, uri)
                } else {
                    statusMessage = "保存失败（存储不可用）"
                }
            } catch (e: Exception) {
                statusMessage = "截取失败：${e.message}"
            } finally {
                isBusy = false
            }
        }
    }

    val background = MaterialTheme.colorScheme.surface

    Dialog(onDismissRequest = onDismiss) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "关闭")
                        }
                        Text("长截屏", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                    ScreenshotScope.values().forEach { mode ->
                        FilterChip(
                            selected = scopeMode == mode,
                            onClick = { scopeMode = mode },
                            label = { Text(mode.label) }
                        )
                    }
                    Button(onClick = { captureAndConsume(false) }, enabled = !isBusy) {
                        Text(if (isBusy) "生成中…" else "保存")
                    }
                    IconButton(onClick = { captureAndConsume(true) }) {
                        Icon(Icons.Default.Share, contentDescription = "分享")
                    }
                    } // end right-side Row
                } // end toolbar Row

                if (statusMessage != null) {
                    Text(
                        text = statusMessage!!,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // 预览区：只做范围确认，不做实际捕获
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .background(background)
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.background(background)) {
                        val previewCount = minOf(rangeEnd - rangeStart, 50) // 预览最多50条
                        for (i in rangeStart until minOf(rangeStart + previewCount, rangeEnd)) {
                            when (val item = allItems[i]) {
                                is ChapterContentItem.ChapterHeader -> {
                                    if (item.chapterIndex > 0) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 24.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant
                                        )
                                    }
                                    Text(
                                        text = item.title,
                                        modifier = Modifier.padding(vertical = 12.dp),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                is ChapterContentItem.Content -> {
                                    when (val ci = item.item) {
                                        is ContentItem.Image -> Text("[图片]", color = Color.Gray)
                                        is ContentItem.Table -> Text(ci.text, color = Color.Gray)
                                        is ContentItem.Text -> {
                                            if (ci.text.isNotBlank()) {
                                                RichParagraph(
                                                    text = ci.text,
                                                    modifier = Modifier.padding(vertical = 6.dp),
                                                    firstLineIndent = true,
                                                    fontSize = displaySettings.fontSize,
                                                    lineSpacing = displaySettings.lineSpacing
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (rangeEnd - rangeStart > 50) {
                            Text(
                                text = "... 共 ${rangeEnd - rangeStart} 条内容",
                                color = Color.Gray,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(40.dp))
                    }
                }
            }
        }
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
                            val isIcon = bitmap.width <= 150 && bitmap.height <= 150
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier
                                    .then(
                                        if (isIcon)
                                            Modifier.size(32.dp)
                                        else
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                    ),
                                contentScale = if (isIcon) ContentScale.Fit else ContentScale.FillWidth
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
    data class Text(val text: String, val paragraphIndex: Int = 0) : ContentItem()
}

fun parseContentItems(content: String): List<ContentItem> {
    val items = mutableListOf<ContentItem>()
    // 按双换行分割段落（\n\n）
    val paragraphs = content.split(Regex("\n{2,}"))

    for ((paraIdx, paragraph) in paragraphs.withIndex()) {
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
                        items.add(ContentItem.Text(textBuffer.toString().trim(), paraIdx))
                        textBuffer.clear()
                    }
                    val path = lineTrimmed.removePrefix("[图片:").removeSuffix("]")
                    items.add(ContentItem.Image(path))
                }
                lineTrimmed.startsWith("[表格]") -> {
                    if (textBuffer.isNotBlank()) {
                        items.add(ContentItem.Text(textBuffer.toString().trim(), paraIdx))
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
            items.add(ContentItem.Text(textBuffer.toString().trim(), paraIdx))
        }
    }

    return items
}

data class TextSelection(
    val start: Int = 0,
    val end: Int = 0,
    val selectedText: String = ""
)

@Composable
fun RichParagraph(
    text: String,
    modifier: Modifier = Modifier,
    firstLineIndent: Boolean = false,
    fontSize: Int = 18,
    lineSpacing: Float = 1.8f,
    fontFamily: androidx.compose.ui.text.font.FontFamily = androidx.compose.ui.text.font.FontFamily.Default,
    onWordClick: ((String) -> Unit)? = null,
    onNoteClick: ((String) -> Unit)? = null,
    onHighlightClick: ((String) -> Unit)? = null,
    onHighlightEditClick: ((Long) -> Unit)? = null,
    onAnnotationClick: ((label: String, content: String) -> Unit)? = null,
    highlights: List<com.deepread.data.db.entity.Highlight> = emptyList(),
    highlightStart: Int = -1,
    highlightEnd: Int = -1
) {
    // Selection state
    val selectionState = remember { mutableStateOf<TextSelection?>(value = null) }
    val textLayoutResultState = remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(value = null) }
    val selection = selectionState.value
    val textLayoutResult = textLayoutResultState.value

    val annotatedString = buildAnnotatedString {
        if (firstLineIndent) {
            append("\u3000\u3000")
        }
        val indentOffset = if (firstLineIndent) 2 else 0

        // ---- 角标标记处理（^label|content^）----
        // 在切词之前，先把角标标记从文本中抽取出来，替换为上标可点击文本，
        // 并记录其在"干净文本"中的插入位置，使角标内联、不独占一行。
        val annotationRegex = Regex("\\^([^|]+)\\|([^\\^]*)\\^")
        val annMatches = annotationRegex.findAll(text).toList()
        val cleanText = text.replace(annotationRegex, "")
        // 记录每个标记在 cleanText 中的插入位置（按左到右累积移除的字符数换算）
        data class AnnInfo(val pos: Int, val label: String, val content: String)
        val annPositions = mutableListOf<AnnInfo>()
        var removedBefore = 0
        for (m in annMatches) {
            annPositions.add(AnnInfo(m.range.first - removedBefore, m.groupValues[1], m.groupValues[2]))
            removedBefore += m.value.length
        }

        val b = this // AnnotatedString.Builder 引用，供内联 lambda 使用
        val emitAnnotation: (AnnInfo) -> Unit = { ann ->
            if (onAnnotationClick != null) {
                b.pushStringAnnotation(tag = "ANNOTATION", annotation = "${ann.label}|${ann.content}")
            }
            b.withStyle(
                style = SpanStyle(
                    fontSize = (fontSize * 0.62f).sp,
                    color = Color(0xFF1976D2),   // 蓝色，与正文区分
                    baselineShift = BaselineShift.Superscript,
                    fontWeight = FontWeight.Bold
                )
            ) { b.append(ann.label) }
            if (onAnnotationClick != null) {
                b.pop()
            }
        }

        // 切词：英文/数字单词作为一个整体；CJK（中日韩）按单字切分，
        // 否则纯中文段落没有 WORD 标注，长按选择无法启动（MOBI 中文书尤其明显）。
        val tokenRegex = Regex("[A-Za-z0-9']+|[\\u4e00-\\u9fff\\u3040-\\u30ff\\uac00-\\ud7af]")
        var lastEnd = 0
        var annIdx = 0
        for (match in tokenRegex.findAll(cleanText)) {
            // 在 token 之前插入落在本位置之前的角标
            while (annIdx < annPositions.size && annPositions[annIdx].pos <= match.range.first) {
                emitAnnotation(annPositions[annIdx])
                annIdx++
            }
            if (match.range.first > lastEnd) {
                appendRichText(cleanText.substring(lastEnd, match.range.first))
            }
            val word = match.value
            if (onWordClick != null) {
                pushStringAnnotation(tag = "WORD", annotation = word)
            }
            append(word)
            if (onWordClick != null) {
                pop()
            }
            lastEnd = match.range.last + 1
        }
        // 插入剩余的角标
        while (annIdx < annPositions.size) {
            emitAnnotation(annPositions[annIdx])
            annIdx++
        }
        if (lastEnd < cleanText.length) {
            appendRichText(cleanText.substring(lastEnd))
        }

        // TTS 高亮：对高亮范围添加背景色
        if (highlightStart >= 0 && highlightEnd > highlightStart) {
            addStyle(
                SpanStyle(background = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                highlightStart + indentOffset,
                highlightEnd + indentOffset
            )
        }

        // 划线渲染：对每个 highlight 添加下划线和注解
        for (highlight in highlights) {
            val color = when (highlight.color) {
                "green" -> Color(0xFF4CAF50)  // 绿色
                else -> Color(0xFFE53935)     // 红色
            }
            val start = highlight.startOffset + indentOffset
            val end = highlight.endOffset + indentOffset
            android.util.Log.d("RichParagraph", "Highlight: id=${highlight.id}, text='${highlight.selectedText.take(20)}', start=$start, end=$end, textLen=${this.length}")
            if (start >= 0 && end <= this.length && start < end) {
                addStyle(
                    SpanStyle(textDecoration = TextDecoration.Underline, color = color),
                    start, end
                )
                addStringAnnotation(
                    tag = "HIGHLIGHT",
                    annotation = highlight.id.toString(),
                    start = start,
                    end = end
                )
            }
        }
    }

    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = fontSize.sp,
        lineHeight = (fontSize * lineSpacing).sp,
        fontFamily = fontFamily
    )

    if (onWordClick != null) {
        val textMeasurer = rememberTextMeasurer()
        val sel = selection
        val currentLayout = textLayoutResult

        Box(
            modifier = modifier
                .fillMaxWidth()
                .pointerInput(annotatedString, highlights) {
                    detectTapGestures(
                        onTap = { offset ->
                            val lr = textMeasurer.measure(
                                text = annotatedString,
                                style = textStyle,
                                constraints = androidx.compose.ui.unit.Constraints.fixed(
                                    width = this@pointerInput.size.width,
                                    height = this@pointerInput.size.height
                                )
                            )
                            val tapOffset = lr.getOffsetForPosition(offset)
                            // 检测点击角标（优先级高于划线）
                            if (onAnnotationClick != null) {
                                val annAnn = annotatedString.getStringAnnotations(
                                    tag = "ANNOTATION", start = tapOffset, end = tapOffset
                                ).firstOrNull()
                                if (annAnn != null) {
                                    val parts = annAnn.item.split("|", limit = 2)
                                    val label = parts.getOrElse(0) { "注" }
                                    val content = parts.getOrElse(1) { "" }
                                    onAnnotationClick(label, content)
                                    return@detectTapGestures
                                }
                            }
                            // 检测点击划线
                            if (onHighlightEditClick != null && highlights.isNotEmpty()) {
                                val highlightAnn = annotatedString.getStringAnnotations(
                                    tag = "HIGHLIGHT", start = tapOffset, end = tapOffset
                                ).firstOrNull()
                                if (highlightAnn != null) {
                                    onHighlightEditClick(highlightAnn.item.toLongOrNull() ?: 0L)
                                }
                            }
                        },
                        onLongPress = { offset ->
                            val lr = textMeasurer.measure(
                                text = annotatedString,
                                style = textStyle,
                                constraints = androidx.compose.ui.unit.Constraints.fixed(
                                    width = this@pointerInput.size.width,
                                    height = this@pointerInput.size.height
                                )
                            )
                            textLayoutResultState.value = lr
                            val wordOffset = lr.getOffsetForPosition(offset)
                            // Find word boundaries
                            val annotations = annotatedString.getStringAnnotations(
                                tag = "WORD", start = 0, end = annotatedString.length
                            )
                            val wordAnn = annotations.find {
                                wordOffset >= it.start && wordOffset <= it.end
                            }
                            if (wordAnn != null) {
                                selectionState.value = TextSelection(
                                    start = wordAnn.start,
                                    end = wordAnn.end,
                                    selectedText = wordAnn.item
                                )
                            } else if (wordOffset in 0 until annotatedString.length) {
                                // 兜底：无任何词标注时，选中落点处的单字，保证工具条可用
                                val end = (wordOffset + 1).coerceAtMost(annotatedString.length)
                                selectionState.value = TextSelection(
                                    start = wordOffset,
                                    end = end,
                                    selectedText = annotatedString.substring(wordOffset, end)
                                )
                            }
                        }
                    )
                }
        ) {
            // Render text with selection highlight
            if (sel != null && currentLayout != null) {
                val highlightedString = buildAnnotatedString {
                    append(annotatedString)
                    addStyle(
                        SpanStyle(background = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                        sel.start, sel.end
                    )
                }

                val density = androidx.compose.ui.platform.LocalDensity.current
                val selLine = currentLayout.getLineForOffset(sel.start)
                val selLineTop = currentLayout.getLineTop(selLine)
                val selLineBottom = currentLayout.getLineBottom(selLine)

                // End selection line (may be different line for cross-line selection)
                val endLine = currentLayout.getLineForOffset(sel.end)
                val endLineTop = currentLayout.getLineTop(endLine)
                val endLineBottom = currentLayout.getLineBottom(endLine)

                // Selection boundary positions (in px)
                val startPx = currentLayout.getHorizontalPosition(sel.start, true)
                val endPx = currentLayout.getHorizontalPosition(sel.end, true)

                Box(modifier = Modifier.fillMaxWidth()) {
                    // Text with highlight
                    Text(text = highlightedString, style = textStyle)

                    // Left drag handle — controls selection START
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(x = (startPx - 7).toInt(), y = (selLineTop - 12).toInt())
                            }
                            .size(width = 14.dp, height = 28.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 14.dp, bottomEnd = 14.dp))
                            .pointerInput(Unit) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    val curSel = selectionState.value ?: return@detectDragGestures
                                    val lr = textLayoutResultState.value ?: return@detectDragGestures
                                    // Read LATEST positions from current layout
                                    val curStartPx = lr.getHorizontalPosition(curSel.start, true)
                                    val curLineTop = lr.getLineTop(lr.getLineForOffset(curSel.start))
                                    val textPos = Offset(
                                        change.position.x + curStartPx - 7,
                                        change.position.y + curLineTop - 12
                                    )
                                    val newOffset = lr.getOffsetForPosition(textPos)
                                    val annotations = annotatedString.getStringAnnotations(tag = "WORD", start = 0, end = annotatedString.length)
                                    // Left handle: find nearest word start to the LEFT of finger (expand left)
                                    // or to the RIGHT of current start but before sel.end (shrink from left)
                                    val candidates = annotations.filter {
                                        it.start < curSel.end && it.start != curSel.start
                                    }
                                    val nearest = candidates.minByOrNull { kotlin.math.abs(it.start - newOffset) }
                                    if (nearest != null) {
                                        selectionState.value = curSel.copy(
                                            start = nearest.start,
                                            selectedText = annotatedString.substring(nearest.start, curSel.end)
                                        )
                                    }
                                }
                            }
                    )

                    // Right drag handle — controls selection END
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(x = (endPx - 7).toInt(), y = (endLineTop - 12).toInt())
                            }
                            .size(width = 14.dp, height = 28.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 5.dp, bottomEnd = 5.dp))
                            .pointerInput(Unit) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    val curSel = selectionState.value ?: return@detectDragGestures
                                    val lr = textLayoutResultState.value ?: return@detectDragGestures
                                    val curEndPx = lr.getHorizontalPosition(curSel.end, true)
                                    val curLineTop = lr.getLineTop(lr.getLineForOffset(curSel.end))
                                    val textPos = Offset(
                                        change.position.x + curEndPx - 7,
                                        change.position.y + curLineTop - 12
                                    )
                                    val newOffset = lr.getOffsetForPosition(textPos)
                                    val annotations = annotatedString.getStringAnnotations(tag = "WORD", start = 0, end = annotatedString.length)
                                    // Right handle: find nearest word end to the RIGHT of finger (expand right)
                                    // or to the LEFT of current end but after sel.start (shrink from right)
                                    val candidates = annotations.filter {
                                        it.end > curSel.start && it.end != curSel.end
                                    }
                                    val nearest = candidates.minByOrNull { kotlin.math.abs(it.end - newOffset) }
                                    if (nearest != null) {
                                        selectionState.value = curSel.copy(
                                            end = nearest.end,
                                            selectedText = annotatedString.substring(curSel.start, nearest.end)
                                        )
                                    }
                                }
                            }
                    )

                    // Selection boundary lines
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(x = startPx.toInt(), y = selLineTop.toInt()) }
                            .width(2.dp)
                            .height(with(density) { (selLineBottom - selLineTop).toDp() })
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(x = (endPx - 2).toInt(), y = endLineTop.toInt()) }
                            .width(2.dp)
                            .height(with(density) { (endLineBottom - endLineTop).toDp() })
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    // Floating toolbar — Popup floats above all layers
                    val barCenterX = ((startPx + endPx) / 2).toInt()
                    val fullSelTop = minOf(selLineTop, endLineTop)
                    val fullSelBottom = maxOf(selLineBottom, endLineBottom)
                    val toolbarHeightPx = with(density) { 44.dp.toPx() }
                    val gapPx = with(density) { 8.dp.toPx() }

                    val barY = if (fullSelTop > toolbarHeightPx + gapPx * 2) {
                        (fullSelTop - toolbarHeightPx - gapPx).toInt()
                    } else {
                        (fullSelBottom + gapPx).toInt()
                    }

                    Popup(
                        alignment = Alignment.TopStart,
                        offset = IntOffset(barCenterX, barY),
                        onDismissRequest = null,
                        properties = PopupProperties(focusable = false)
                    ) {
                        Row(
                            modifier = Modifier
                                .shadow(4.dp, RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(20.dp))
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            // 翻译
                            Button(
                                onClick = {
                                    onWordClick(sel.selectedText)
                                    selectionState.value = null
                                },
                                modifier = Modifier.height(36.dp),
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                contentPadding = ButtonDefaults.TextButtonContentPadding
                            ) {
                                Text("翻译", fontSize = 13.sp, color = Color.White)
                            }
                            // 划线
                            if (onHighlightClick != null) {
                                Button(
                                    onClick = {
                                        onHighlightClick(sel.selectedText)
                                        selectionState.value = null
                                    },
                                    modifier = Modifier.height(36.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                    contentPadding = ButtonDefaults.TextButtonContentPadding
                                ) {
                                    Text("划线", fontSize = 13.sp, color = Color(0xFFE53935))
                                }
                            }
                            // 笔记
                            if (onNoteClick != null) {
                                Button(
                                    onClick = {
                                        onNoteClick(sel.selectedText)
                                        selectionState.value = null
                                    },
                                    modifier = Modifier.height(36.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                    contentPadding = ButtonDefaults.TextButtonContentPadding
                                ) {
                                    Text("笔记", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            // 选句
                            Button(
                                onClick = {
                                    val lineStart = currentLayout.getLineStart(selLine)
                                    val lineEnd = currentLayout.getLineEnd(selLine, visibleEnd = true)
                                    val sentence = annotatedString.substring(lineStart, lineEnd).trim()
                                    onWordClick(sentence)
                                    selectionState.value = null
                                },
                                modifier = Modifier.height(36.dp),
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                contentPadding = ButtonDefaults.TextButtonContentPadding
                            ) {
                                Text("选句", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            // 取消
                            Button(
                                onClick = { selectionState.value = null },
                                modifier = Modifier.height(36.dp),
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                contentPadding = ButtonDefaults.TextButtonContentPadding
                            ) {
                                Text("取消", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = annotatedString,
                    style = textStyle
                )
            }
        }
    } else {
        Text(
            text = annotatedString,
            modifier = modifier.fillMaxWidth(),
            style = textStyle
        )
    }
}

// Helper: append text with bold/italic support (no word annotation)
private fun AnnotatedString.Builder.appendRichText(text: String) {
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
                    append(text[i]); i++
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
                    append(text[i]); i++
                }
            }
            else -> {
                append(text[i]); i++
            }
        }
    }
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
                    .padding(
                        start = (16 + chapter.level * 12).dp,
                        top = 12.dp,
                        end = 16.dp,
                        bottom = 12.dp
                    ),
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
