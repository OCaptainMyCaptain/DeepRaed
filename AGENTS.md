# DeepRead (知阅) — Agent Guide

## Project

Android reading app for language learners. Core: in-reader translation + AI grammar analysis + TTS audiobook. **Pure local** — no server, all data on-device.

**Source of truth**: `docs/01_2-需求文档-模块版.md` (Chinese). When requirements conflict with anything below, trust the doc.

## Platform

- **Target**: Android 10 (API 29) ~ 15, priority: Xiaomi HyperOS 3
- **Language**: Kotlin
- **Min SDK**: 29
- **APK budget**: < 30MB (includes built-in dictionary ~2-5MB)

## Tech Stack

| Category | Choice |
|----------|--------|
| UI | Jetpack Compose |
| Architecture | MVVM + Clean Architecture |
| Database | Room |
| DI | Hilt |
| Network | OkHttp + Retrofit |
| EPUB | Readium streamer + Jsoup |
| Image | Coil |
| Charts | MPAndroidChart |
| TTS | Android system TTS |
| Sentence split | ICU BreakIterator |
| Settings | DataStore Preferences |

## Version Notes

- Kotlin 2.0.21 + AGP 8.5.2（不要升级 Kotlin 到 2.1.x，与 AGP 8.5.x 的 R8 不兼容）
- Hilt 2.51.1（匹配 Kotlin 2.0.x）

## Priority Tiers

| Tier | Scope |
|------|-------|
| **P0 (MVP)** | TXT/EPUB import, reader, display settings, built-in dictionary + Baidu Translate, system TTS, reading stats, bookmarks/notes, basic settings |
| **P1** | MOBI import, PDF text import, vocabulary book, Baidu LLM translation, AI models (MiMo → DeepSeek → Doubao), note export, book grouping |
| **P2** | PDF OCR, third-party TTS, cloud sync, multi-language |

## Key Decisions

- **Dictionary**: Built-in 20k high-frequency words (CET-4/6 + IELTS + TOEFL), not ECDICT. No download on first launch.
- **EPUB parsing**: Readium streamer (parsing only, no navigator); use TOC for chapter structure; support image title pages merging with text content pages
- **Book storage**: Copy imported files to `filesDir/books/`; cascade-delete all related data on book removal
- **Translation cache**: Words overwrite (latest engine only), sentences cached per-engine, TTL 7 days
- **Engine switching**: Reading page = single-use; Settings page = global default; unavailable engines grayed out, no auto-fallback
- **Reading progress**: Paragraph index + intra-paragraph offset; continuous multi-chapter scrolling
- **TTS**: ICU BreakIterator for sentence splitting; highlight deferred to P2; idle detection delayed 30s after TTS pause
- **Notes**: Store both reference (for jumping) and copy (for display)
- **API keys**: RSA encrypted storage, private key in Android Keystore
- **Display settings**: Font size (14-32sp), line spacing (1.2-2.5), font family, theme (default: SEPIA), brightness (real device only)
- **Brightness**: Only works on real devices; emulator does not support hardware brightness control

## File Structure

```
docs/
  01-需求文档.md          — Original requirements (v1.6, by P0/P1/P2)
  01_1-待确认问题.md      — Q&A confirmation log
  01_2-需求文档-模块版.md — Requirements by module (current reference)
  02-任务计划.md          — P0 task plan
  03-技术方案.md          — P0 technical architecture
  03_1-设计规范.md        — Design spec (colors, typography, components)
  04-Bug记录.md           — Bug tracker
  prototype/index.html    — Interactive wireframes
```

## Working With This Repo

- Reference `01_2-需求文档-模块版.md` for requirements, `02-任务计划.md` for implementation plan, `03-技术方案.md` for tech architecture
- 8 modules: Data Layer, Book Management, Reader, Translation, TTS, Statistics, Notes, Settings
- P0 has 8 phases with dependencies: 1→2→3→4/5/6→7→8
- All dependencies use Apache 2.0, MIT, or BSD-3 licenses (commercially safe)
- EPUB parsing uses Readium streamer (parsing only, rendering is custom Compose)
- UI reference: WeChat Read + Duokan + ReadYou
- Bug tracker: `docs/04-Bug记录.md`
