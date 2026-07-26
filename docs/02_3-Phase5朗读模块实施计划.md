# Phase 5 朗读模块实施计划

> **目标**：实现系统 TTS 朗读功能，支持播放控制、后台播放、定时停止

**架构**：TtsManager 封装 Android TextToSpeech，SentenceSplitter 用 ICU BreakIterator 分句。播放状态由 TtsManager 管理，UI 通过 StateFlow 观察。后台播放用 ForegroundService + 通知栏 MediaStyle。

**技术栈**：Kotlin, Android TextToSpeech, ICU BreakIterator, ForegroundService, MediaStyle Notification

## 全局约束

- Kotlin 2.0.21 + AGP 8.5.2
- Hilt 2.51.1
- 目标平台：Android 10 (API 29) ~ 15，优先适配小米 HyperOS 3
- TTS：仅使用系统 TTS，第三方引擎放 P2
- 语速范围：0.5x ~ 3.0x

---

## 任务 1：TtsManager + 分句

**产出**：`tts/TtsManager.kt`, `util/SentenceSplitter.kt`

### 步骤

**步骤 1：创建 SentenceSplitter**

```kotlin
// util/SentenceSplitter.kt
package com.deepread.util

import java.text.BreakIterator
import java.util.Locale

object SentenceSplitter {
    fun split(text: String, locale: Locale = Locale.getDefault()): List<String> {
        val iterator = BreakIterator.getSentenceInstance(locale)
        iterator.setText(text)
        val sentences = mutableListOf<String>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val sentence = text.substring(start, end).trim()
            if (sentence.isNotBlank()) {
                sentences.add(sentence)
            }
            start = end
            end = iterator.next()
        }
        return sentences
    }
}
```

**步骤 2：创建 TtsManager**

```kotlin
// tts/TtsManager.kt
package com.deepread.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class TtsState(
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val currentSentenceIndex: Int = 0,
    val totalSentences: Int = 0,
    val speed: Float = 1.0f,
    val currentSentence: String = ""
)

class TtsManager(context: Context) {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var sentences: List<String> = emptyList()
    private var currentIndex = 0

    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    var onSentenceChanged: ((Int) -> Unit)? = null
    var onChapterFinished: (() -> Unit)? = null

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onDone(utteranceId: String?) {
                        playNext()
                    }
                    override fun onError(utteranceId: String?) {
                        // skip and try next
                        playNext()
                    }
                    override fun onStart(utteranceId: String?) {}
                })
            }
        }
    }

    fun loadSentences(newSentences: List<String>) {
        sentences = newSentences
        currentIndex = 0
        _state.value = TtsState(totalSentences = sentences.size)
    }

    fun play() {
        if (!ttsReady || sentences.isEmpty()) return
        if (_state.value.isPaused) {
            tts?.stop()
            // Resume from current position
        }
        _state.value = _state.value.copy(isPlaying = true, isPaused = false)
        speakCurrent()
    }

    fun pause() {
        tts?.stop()
        _state.value = _state.value.copy(isPlaying = false, isPaused = true)
    }

    fun stop() {
        tts?.stop()
        currentIndex = 0
        _state.value = TtsState(totalSentences = sentences.size)
    }

    fun nextSentence() {
        if (currentIndex < sentences.size - 1) {
            tts?.stop()
            currentIndex++
            onSentenceChanged?.invoke(currentIndex)
            if (_state.value.isPlaying) speakCurrent()
            else updateState()
        }
    }

    fun previousSentence() {
        if (currentIndex > 0) {
            tts?.stop()
            currentIndex--
            onSentenceChanged?.invoke(currentIndex)
            if (_state.value.isPlaying) speakCurrent()
            else updateState()
        }
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 3.0f)
        tts?.setSpeechRate(clamped)
        _state.value = _state.value.copy(speed = clamped)
    }

    private fun speakCurrent() {
        if (currentIndex >= sentences.size) {
            onChapterFinished?.invoke()
            return
        }
        val sentence = sentences[currentIndex]
        val params = android.os.Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_SPEED, _state.value.speed)
        }
        tts?.speak(sentence, TextToSpeech.QUEUE_FLUSH, params, "sentence_$currentIndex")
        updateState()
    }

    private fun playNext() {
        if (!_state.value.isPlaying) return
        currentIndex++
        if (currentIndex < sentences.size) {
            onSentenceChanged?.invoke(currentIndex)
            speakCurrent()
        } else {
            onChapterFinished?.invoke()
            _state.value = _state.value.copy(isPlaying = false)
        }
    }

    private fun updateState() {
        _state.value = _state.value.copy(
            currentSentenceIndex = currentIndex,
            totalSentences = sentences.size,
            currentSentence = sentences.getOrElse(currentIndex) { "" }
        )
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
```

**步骤 3：Hilt 提供 TtsManager**

在 `di/TtsModule.kt` 中添加：

```kotlin
@Module
@InstallIn(SingletonComponent::class)
object TtsModule {
    @Provides
    @Singleton
    fun provideTtsManager(@ApplicationContext context: Context): TtsManager {
        return TtsManager(context)
    }
}
```

**步骤 4：验证编译**

运行：`./gradlew assembleDebug`
预期：BUILD SUCCESSFUL

---

## 任务 2：播放控制 + TtsControlBar UI

**产出**：`ui/reader/TtsControlBar.kt`

### 步骤

**步骤 1：创建 TtsControlBar 组件**

```kotlin
// ui/reader/TtsControlBar.kt
@Composable
fun TtsControlBar(
    ttsState: TtsState,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onTimerClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .padding(12.dp)
    ) {
        // 当前朗读句子
        if (ttsState.currentSentence.isNotBlank()) {
            Text(
                text = ttsState.currentSentence,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        // 进度
        Text(
            text = "${ttsState.currentSentenceIndex + 1} / ${ttsState.totalSentences}",
            style = MaterialTheme.typography.labelSmall,
            color = Color.Gray
        )
        Spacer(modifier = Modifier.height(8.dp))

        // 控制按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 语速
            TextButton(onClick = {
                val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f)
                val nextIndex = (speeds.indexOf(ttsState.speed) + 1) % speeds.size
                onSpeedChange(speeds[nextIndex])
            }) {
                Text("${ttsState.speed}x", fontSize = 12.sp)
            }

            IconButton(onClick = onPrevious) {
                Icon(Icons.Default.SkipPrevious, "上一句")
            }

            IconButton(
                onClick = onPlayPause,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    if (ttsState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (ttsState.isPlaying) "暂停" else "播放",
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            IconButton(onClick = onNext) {
                Icon(Icons.Default.SkipNext, "下一句")
            }

            IconButton(onClick = onTimerClick) {
                Icon(Icons.Default.Timer, "定时")
            }
        }
    }
}
```

**步骤 2：在 ReaderScreen 中集成 TtsControlBar**

修改 `ReaderScreen.kt`，在底部工具栏上方显示 TtsControlBar：

```kotlin
// 在 Scaffold 的 bottomBar 区域
if (ttsState.isPlaying || ttsState.isPaused) {
    TtsControlBar(
        ttsState = ttsState,
        onPlayPause = { viewModel.toggleTtsPlayPause() },
        onStop = { viewModel.stopTts() },
        onPrevious = { viewModel.ttsPrevious() },
        onNext = { viewModel.ttsNext() },
        onSpeedChange = { viewModel.setTtsSpeed(it) },
        onTimerClick = { /* TODO: 定时 */ }
    )
}
```

**步骤 3：更新 ReaderViewModel**

添加 TTS 控制方法：

```kotlin
// ReaderViewModel.kt
fun toggleTtsPlayPause() {
    val ttsState = ttsManager.state.value
    if (ttsState.isPlaying) ttsManager.pause() else ttsManager.play()
}

fun stopTts() { ttsManager.stop() }
fun ttsNext() { ttsManager.nextSentence() }
fun ttsPrevious() { ttsManager.previousSentence() }
fun setTtsSpeed(speed: Float) { ttsManager.setSpeed(speed) }
```

**步骤 4：验证编译**

运行：`./gradlew assembleDebug`
预期：BUILD SUCCESSFUL

---

## 任务 3：后台播放 (ForegroundService)

**产出**：`tts/TtsForegroundService.kt`, AndroidManifest 配置

### 步骤

**步骤 1：创建 ForegroundService**

```kotlin
// tts/TtsForegroundService.kt
@AndroidEntryPoint
class TtsForegroundService : Service() {

    @Inject lateinit var ttsManager: TtsManager

    private val binder = LocalBinder()

    inner class LocalBinder : Binder() {
        fun getService(): TtsForegroundService = this@TtsForegroundService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> startForeground(NOTIFICATION_ID, createNotification())
            ACTION_STOP -> {
                ttsManager.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun createNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseIntent = PendingIntent.getService(
            this, 1,
            Intent(this, TtsForegroundService::class.java).apply { action = ACTION_PLAY },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this, 2,
            Intent(this, TtsForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("知阅")
            .setContentText("正在朗读...")
            .setSmallIcon(R.drawable.ic_play) // 需要创建图标
            .setContentIntent(pendingIntent)
            .setStyle(NotificationCompat.DecoratedMediaCustomViewStyle())
            .addAction(R.drawable.ic_pause, "暂停", playPauseIntent)
            .addAction(R.drawable.ic_stop, "停止", stopIntent)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "tts_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_PLAY = "com.deepread.tts.PLAY"
        const val ACTION_STOP = "com.deepread.tts.STOP"
    }
}
```

**步骤 2：配置 AndroidManifest**

```xml
<service
    android:name=".tts.TtsForegroundService"
    android:foregroundServiceType="mediaPlayback"
    android:exported="false" />
```

**步骤 3：创建通知渠道（在 Application 或 MainActivity 中）**

```kotlin
val channel = NotificationChannel(
    TtsForegroundService.CHANNEL_ID,
    "朗读服务",
    NotificationManager.IMPORTANCE_LOW
)
notificationManager.createNotificationChannel(channel)
```

**步骤 4：验证编译**

运行：`./gradlew assembleDebug`
预期：BUILD SUCCESSFUL

---

## 任务 4：自动翻章

**修改文件**：`tts/TtsManager.kt`, `ui/reader/ReaderViewModel.kt`

### 步骤

**步骤 1：TtsManager 章节结束回调**

在 TtsManager 中，当 `currentIndex >= sentences.size` 时触发 `onChapterFinished` 回调。

**步骤 2：ReaderViewModel 处理翻章**

```kotlin
// ReaderViewModel.kt
init {
    ttsManager.onChapterFinished = {
        loadNextChapterForTts()
    }
}

private fun loadNextChapterForTts() {
    val nextIndex = uiState.value.currentChapterIndex + 1
    if (nextIndex < uiState.value.chapters.size) {
        loadChapter(nextIndex)
        // 加载新章节后自动开始朗读
        viewModelScope.launch {
            delay(500) // 等待内容加载
            val chapter = uiState.value.currentChapter
            if (chapter?.content != null) {
                val sentences = SentenceSplitter.split(chapter.content)
                ttsManager.loadSentences(sentences)
                ttsManager.play()
            }
        }
    }
}
```

**步骤 3：验证编译**

运行：`./gradlew assembleDebug`
预期：BUILD SUCCESSFUL

---

## 任务 5：定时停止

**修改文件**：`ui/reader/TtsControlBar.kt`, `tts/TtsManager.kt`

### 步骤

**步骤 1：添加定时功能到 TtsManager**

```kotlin
// tts/TtsManager.kt
private var timerHandler: Handler? = null
private var timerRunnable: Runnable? = null

fun startTimer(minutes: Int) {
    stopTimer()
    timerHandler = Handler(Looper.getMainLooper())
    timerRunnable = Runnable {
        // 播完当前句后停止
        pause()
    }
    timerHandler?.postDelayed(timerRunnable!!, minutes * 60 * 1000L)
}

fun stopTimer() {
    timerRunnable?.let { timerHandler?.removeCallbacks(it) }
    timerHandler = null
    timerRunnable = null
}
```

**步骤 2：在 TtsControlBar 中添加定时选择弹窗**

```kotlin
// 定时按钮点击后弹出选择对话框
var showTimerDialog by remember { mutableStateOf(false) }

if (showTimerDialog) {
    AlertDialog(
        onDismissRequest = { showTimerDialog = false },
        title = { Text("定时停止") },
        text = {
            Column {
                listOf(15, 20, 30, 60).forEach { minutes ->
                    TextButton(onClick = {
                        onTimerSelect(minutes)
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
```

**步骤 3：验证编译**

运行：`./gradlew assembleDebug`
预期：BUILD SUCCESSFUL

---

## 任务 6：电池优化引导

**修改文件**：`ui/reader/ReaderScreen.kt` 或 `ui/settings/SettingsScreen.kt`

### 步骤

**步骤 1：创建电池优化引导工具**

```kotlin
// util/BatteryOptimizationHelper.kt
object BatteryOptimizationHelper {
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun requestIgnoreBatteryOptimizations(activity: Activity) {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${activity.packageName}")
        }
        activity.startActivity(intent)
    }
}
```

**步骤 2：首次朗读时提示**

在 ReaderViewModel 中，首次点击朗读时检查电池优化状态：

```kotlin
fun onFirstTtsPlay(activity: Activity) {
    if (!BatteryOptimizationHelper.isIgnoringBatteryOptimizations(activity)) {
        // 显示提示对话框
        showBatteryOptimizationDialog.value = true
    } else {
        toggleTtsPlayPause()
    }
}
```

**步骤 3：验证编译**

运行：`./gradlew assembleDebug`
预期：BUILD SUCCESSFUL
