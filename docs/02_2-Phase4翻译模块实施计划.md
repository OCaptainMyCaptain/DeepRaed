# Phase 4 翻译模块实施计划

> **目标**：完成 Phase 4 翻译模块，实现文本选择手势、集成翻译卡片到阅读器、修复英美发音

**架构**：使用可点击词 spans（AnnotatedString + annotation + onClick）实现单词选择 — 这是 Android 阅读 App 的标准做法（微信读书、多看）。Compose Selection API 未公开。长按触发词典查询，TranslationCard 以 ModalBottomSheet 形式显示。TranslationViewModel 通过 hiltViewModel 注入 ReaderScreen。

**技术栈**：Kotlin, Jetpack Compose, Hilt, AnnotatedString, TextToSpeech, Room

## 全局约束

- Kotlin 2.0.21 + AGP 8.5.2（不要升级 Kotlin 到 2.1.x）
- Hilt 2.51.1
- 目标平台：Android 10 (API 29) ~ 15
- Compose 选词使用 clickable spans，不用 SelectionContainer（未公开 API）
- TTS：翻译发音仅支持英文

---

## 任务 1：为 RichParagraph 添加单词点击检测

**覆盖**：T4.3（文本选择手势 — 单词级）

**修改文件**：
- `app/src/main/java/com/deepread/ui/reader/ReaderScreen.kt:615-673`（RichParagraph 组件）

**接口**：
- 输入：`text: String`（段落内容）
- 输出：`onWordClick: (String) -> Unit` 回调 — 传入被点击的单词

### 步骤

**步骤 1：为 RichParagraph 添加 `onWordClick` 参数**

在 `ReaderScreen.kt` 中修改 `RichParagraph` 组件签名，添加回调：

```kotlin
@Composable
fun RichParagraph(
    text: String,
    modifier: Modifier = Modifier,
    firstLineIndent: Boolean = false,
    fontSize: Int = 18,
    lineSpacing: Float = 1.8f,
    fontFamily: androidx.compose.ui.text.font.FontFamily = androidx.compose.ui.text.font.FontFamily.Default,
    onWordClick: ((String) -> Unit)? = null
) {
```

**步骤 2：在 buildAnnotatedString 中添加单词边界分割和可点击注解**

替换 `RichParagraph` 中的 `buildAnnotatedString` 块。方法：将文本分割为单词 + 非单词字符，每个单词用 `annotation("WORD", word)` 标记。

```kotlin
val annotatedString = buildAnnotatedString {
    if (firstLineIndent) {
        append("\u3000\u3000")
    }
    val tokenRegex = Regex("[a-zA-Z']+")
    var lastEnd = 0
    for (match in tokenRegex.findAll(text)) {
        if (match.range.first > lastEnd) {
            appendRichText(text.substring(lastEnd, match.range.first))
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
    if (lastEnd < text.length) {
        appendRichText(text.substring(lastEnd))
    }
}
```

**步骤 3：验证编译**

运行：`./gradlew assembleDebug`
预期：BUILD SUCCESSFUL

**步骤 4：提交**

```bash
git add app/src/main/java/com/deepread/ui/reader/ReaderScreen.kt
git commit -m "feat(reader): 为 RichParagraph 添加单词点击检测"
```

---

## 任务 2：集成 TranslationViewModel 到 ReaderScreen

**覆盖**：T4.4（翻译卡片 UI 集成）、T4.5（选词翻译流程）、T4.6（选句翻译流程）、T4.7（引擎切换）

**修改文件**：
- `app/src/main/java/com/deepread/ui/reader/ReaderScreen.kt`（ReaderScreen 组件）

**接口**：
- 输入：`TranslationViewModel`（通过 hiltViewModel 注入）、任务 1 的 `onWordClick`
- 输出：当 `translationUiState.showCard` 为 true 时显示 TranslationCard

### 步骤

**步骤 1：在 ReaderScreen 中注入 TranslationViewModel**

```kotlin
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
    ...
```

**步骤 2：添加 import**

```kotlin
import com.deepread.ui.translation.TranslationViewModel
import com.deepread.ui.translation.TranslationCard
```

**步骤 3：传递 onWordClick 到 ContinuousChapterContent 并添加 TranslationCard**

```kotlin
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
        },
        onWordClick = { word ->
            translationViewModel.showTranslation(word)
        }
    )

    // 翻译卡片
    if (translationUiState.showCard) {
        TranslationCard(
            word = translationUiState.selectedText,
            dictResult = translationUiState.dictResult,
            translationResult = translationUiState.translationResult,
            selectedEngine = translationUiState.selectedEngine,
            onEngineSwitch = { translationViewModel.switchEngine(it) },
            onSpeak = { translationViewModel.speak(it) },
            onDismiss = { translationViewModel.dismiss() }
        )
    }
}
```

**步骤 4：为 ContinuousChapterContent 添加 `onWordClick` 参数**

```kotlin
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
    onWordClick: ((String) -> Unit)? = null
) {
```

**步骤 5：在 itemsIndexed 中传递 onWordClick 到 RichParagraph**

```kotlin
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
            },
            onWordClick = onWordClick
        )
    }
}
```

**步骤 6：验证编译**

运行：`./gradlew assembleDebug`
预期：BUILD SUCCESSFUL

**步骤 7：提交**

```bash
git add app/src/main/java/com/deepread/ui/reader/ReaderScreen.kt
git commit -m "feat(reader): 集成 TranslationCard 和 TranslationViewModel 到阅读器"
```

---

## 任务 3：修复英美发音

**覆盖**：T4.9（单词发音 — 英音/美音区分）

**修改文件**：
- `app/src/main/java/com/deepread/ui/translation/TranslationViewModel.kt`（speak 方法）

### 步骤

**步骤 1：修改 speak 方法，添加 Locale 切换**

```kotlin
fun speak(text: String) {
    if (!ttsReady) return
    val isBritish = text.contains("_en")
    val speakText = text.substringBefore("_")
    val locale = if (isBritish) Locale.UK else Locale.US
    tts?.language = locale
    tts?.speak(speakText, TextToSpeech.QUEUE_FLUSH, null, null)
}
```

**步骤 2：验证编译**

运行：`./gradlew assembleDebug`
预期：BUILD SUCCESSFUL

**步骤 3：提交**

```bash
git add app/src/main/java/com/deepread/ui/translation/TranslationViewModel.kt
git commit -m "fix(translation): 实现英美发音 Locale 切换"
```

---

## 任务 4：端到端验证

**覆盖**：T4.3, T4.4, T4.5, T4.6, T4.7, T4.9

### 步骤

**步骤 1：完整构建**

运行：`./gradlew assembleDebug`
预期：BUILD SUCCESSFUL

**步骤 2：检查编译警告**

检查构建输出中 `com.deepread.ui.translation` 或 `com.deepread.ui.reader` 包是否有警告。

**步骤 3：提交最终状态（如有变更）**

```bash
git status
# 如果有变更：
git add -A
git commit -m "feat(translation): 完成 Phase 4 翻译模块集成"
```
