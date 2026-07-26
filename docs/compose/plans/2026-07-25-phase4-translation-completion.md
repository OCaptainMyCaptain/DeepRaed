# Phase 4 翻译模块完成 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use compose:subagent (recommended) or compose:execute to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Complete Phase 4 translation by implementing text selection gestures, integrating TranslationCard into the reader, and fixing British/American pronunciation.

**Architecture:** Use clickable word spans (AnnotatedString + annotation + onClick) for word selection — the standard approach for Android reading apps (WeChat Read, Duokan). Compose Selection API is not public. Long-press triggers word lookup, TranslationCard shows as ModalBottomSheet. TranslationViewModel is injected into ReaderScreen via hiltViewModel.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, AnnotatedString, TextToSpeech, Room

## Global Constraints

- Kotlin 2.0.21 + AGP 8.5.2 (do NOT upgrade Kotlin to 2.1.x)
- Hilt 2.51.1
- Target: Android 10 (API 29) ~ 15
- Compose word selection uses clickable spans, NOT SelectionContainer (not public API)
- TTS: English only for translation pronunciation

---

## Task 1: Add Word Click Detection to RichParagraph

**Covers:** T4.3 (text selection gestures — word-level)

**Files:**
- Modify: `app/src/main/java/com/deepread/ui/reader/ReaderScreen.kt:615-673` (RichParagraph composable)

**Interfaces:**
- Consumes: `text: String` (paragraph content)
- Produces: `onWordClick: (String) -> Unit` callback — called with the clicked word

- [ ] **Step 1: Add `onWordClick` parameter to RichParagraph**

In `ReaderScreen.kt`, modify the `RichParagraph` composable signature to add the callback:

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

- [ ] **Step 2: Add word boundary splitting and clickable annotation in buildAnnotatedString**

Replace the `buildAnnotatedString` block inside `RichParagraph` with word-aware building. The approach: split text into words + whitespace, wrap each word in an `annotation("word", word)` span with a `StringAnnotation` tag, and append a `SpanStyle` + clickable.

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
    val annotatedString = buildAnnotatedString {
        if (firstLineIndent) {
            append("\u3000\u3000")
        }

        // Split text into tokens: words and non-word characters
        val tokens = Regex("([a-zA-Z']+|[^a-zA-Z']+ )").findAll(text).map { it.value }.toList()
        // Fallback: if regex doesn't split well, use character-by-character
        val effectiveTokens = if (tokens.isEmpty()) text.map { it.toString() } else tokens

        for (token in effectiveTokens) {
            val isWord = token.isNotBlank() && token.all { it.isLetter() || it == '\'' }
            if (isWord && onWordClick != null) {
                pushStringAnnotation(tag = "WORD", annotation = token)
                pushStyle(SpanStyle(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)))
                append(token)
                pop()
                pop()
            } else {
                // Handle bold/italic within non-word or mixed segments
                var j = 0
                while (j < token.length) {
                    when {
                        token.startsWith("**", j) -> {
                            val end = token.indexOf("**", j + 2)
                            if (end > 0) {
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                    append(token.substring(j + 2, end))
                                }
                                j = end + 2
                            } else {
                                append(token[j]); j++
                            }
                        }
                        token.startsWith("*", j) && !token.startsWith("**", j) -> {
                            val end = token.indexOf("*", j + 1)
                            if (end > 0) {
                                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                                    append(token.substring(j + 1, end))
                                }
                                j = end + 1
                            } else {
                                append(token[j]); j++
                            }
                        }
                        else -> {
                            append(token[j]); j++
                        }
                    }
                }
            }
        }
    }

    val clickAwareModifier = if (onWordClick != null) {
        modifier.fillMaxWidth().clickable {
            // The Text composable handles annotation clicks via TextLinkScope
        }
    } else {
        modifier.fillMaxWidth()
    }

    Text(
        text = annotatedString,
        modifier = clickAwareModifier,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = fontSize.sp,
            lineHeight = (fontSize * lineSpacing).sp,
            fontFamily = fontFamily
        ),
        onClick = { offset ->
            annotatedString.getStringAnnotations("WORD", offset, offset).firstOrNull()?.let {
                onWordClick?.invoke(it.item)
            }
        }
    )
}
```

- [ ] **Step 3: Verify compilation**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/deepread/ui/reader/ReaderScreen.kt
git commit -m "feat(reader): add word click detection to RichParagraph for translation"
```

---

## Task 2: Integrate TranslationViewModel into ReaderScreen

**Covers:** T4.4 (TranslationCard UI integration), T4.5 (word translation flow), T4.6 (sentence translation flow), T4.7 (engine switch)

**Files:**
- Modify: `app/src/main/java/com/deepread/ui/reader/ReaderScreen.kt:71-179` (ReaderScreen composable)
- Modify: `app/src/main/java/com/deepread/ui/reader/ReaderScreen.kt:141-153` (ContinuousChapterContent call)

**Interfaces:**
- Consumes: `TranslationViewModel` (injected via hiltViewModel), `onWordClick` from Task 1
- Produces: TranslationCard displayed as ModalBottomSheet when `translationUiState.showCard` is true

- [ ] **Step 1: Inject TranslationViewModel in ReaderScreen**

In `ReaderScreen.kt`, add the TranslationViewModel injection at the top of the `ReaderScreen` composable, after the existing viewModel:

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
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
```

- [ ] **Step 2: Add import for TranslationViewModel**

Add at the top of `ReaderScreen.kt`:

```kotlin
import com.deepread.ui.translation.TranslationViewModel
import com.deepread.ui.translation.TranslationCard
```

- [ ] **Step 3: Pass onWordClick to ContinuousChapterContent and add TranslationCard**

Modify the `ContinuousChapterContent` call to pass `onWordClick`, and add the `TranslationCard` below it inside the `Box`:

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

- [ ] **Step 4: Add `onWordClick` parameter to ContinuousChapterContent**

Modify the `ContinuousChapterContent` signature and pass it through to `RichParagraph`:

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

- [ ] **Step 5: Pass onWordClick to RichParagraph in the itemsIndexed block**

In the `ContinuousChapterContent` composable, find the `ContentItem.Text` branch (around line 374-388) and add `onWordClick`:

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

- [ ] **Step 6: Verify compilation**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/com/deepread/ui/reader/ReaderScreen.kt
git commit -m "feat(reader): integrate TranslationCard and TranslationViewModel into reader"
```

---

## Task 3: Fix British/American Pronunciation

**Covers:** T4.9 (word pronunciation — British/American distinction)

**Files:**
- Modify: `app/src/main/java/com/deepread/ui/translation/TranslationViewModel.kt:41-51` (TTS init)
- Modify: `app/src/main/java/com/deepread/ui/translation/TranslationViewModel.kt:120-125` (speak method)

**Interfaces:**
- Consumes: TTS engine initialization
- Produces: `speak(text)` with proper Locale.UK / Locale.US switching

- [ ] **Step 1: Add separate TTS instances or locale switching for British/American**

Modify `TranslationViewModel.kt` to use locale switching in the `speak` method:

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

- [ ] **Step 2: Verify compilation**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add app/src/main/java/com/deepread/ui/translation/TranslationViewModel.kt
git commit -m "fix(translation): implement British/American pronunciation locale switching"
```

---

## Task 4: End-to-End Verification

**Covers:** T4.3, T4.4, T4.5, T4.6, T4.7, T4.9

**Files:** (no new files, verification only)

- [ ] **Step 1: Full build**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL

- [ ] **Step 2: Verify no compilation warnings related to translation**

Check build output for any warnings in `com.deepread.ui.translation` or `com.deepread.ui.reader` packages.

- [ ] **Step 3: Commit final state if needed**

```bash
git status
# If changes exist:
git add -A
git commit -m "feat(translation): complete Phase 4 translation integration"
```
