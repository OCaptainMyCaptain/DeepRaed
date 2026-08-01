# 知阅 DeepRead

> 一款基于 Jetpack Compose 的 Android 深度阅读器，支持多格式电子书导入、舒适阅读、语音朗读、划词翻译与阅读统计。
>
> An Android deep-reading app built with Jetpack Compose — multi-format ebook import, comfortable reading, text-to-speech, inline translation, and reading statistics.

---

## 目录 / Table of Contents

- [项目简介 / Introduction](#项目简介-introduction)
- [功能特性 / Features](#功能特性-features)
- [技术栈 / Tech Stack](#技术栈-tech-stack)
- [构建与运行 / Build & Run](#构建与运行-build--run)
- [开源协议 / License](#开源协议-license)
- [第三方依赖许可 / Third-Party Licenses](#第三方依赖许可-third-party-licenses)
- [免责声明 / Disclaimer](#免责声明-disclaimer)
- [隐私 / Privacy](#隐私-privacy)

---

## 项目简介 / Introduction

**知阅（DeepRead）** 是一个面向深度阅读场景的 Android 应用。它把 EPUB / MOBI / TXT 等电子书统一管理到书架，提供可定制的阅读界面、系统 TTS 语音朗读、划词翻译与 AI 分析、以及阅读统计，帮助用户在移动端更高效地读书、做笔记和回顾。

**DeepRead** is an Android app for serious, deep reading. It centralizes EPUB / MOBI / TXT books into a bookshelf and offers a customizable reader, system text-to-speech playback, inline translation & AI analysis, and reading statistics — helping you read, annotate, and review more efficiently on mobile.

---

## 功能特性 / Features

- **多格式导入 / Multi-format import**
  支持 EPUB、MOBI / AZW / AZW3 / PRC（基于原生 libmobi 解析）、TXT；可通过系统文件选择器导入，也支持通过系统「分享」直接打开电子书。
  Supports EPUB, MOBI / AZW / AZW3 / PRC (parsed natively via libmobi), and TXT; import from the system file picker or open books through the system share sheet.

- **舒适阅读 / Comfortable reading**
  Jetpack Compose 阅读器，支持主题（亮色 / 暗色 / 护眼）、字号、行距、边距与排版自定义，自动记录阅读进度。
  A Jetpack Compose reader with theme (light / dark / sepia), font size, line spacing, margins, and layout customization, plus automatic progress tracking.

- **语音朗读（TTS）/ Text-to-speech**
  基于系统 Android TextToSpeech，配合前台播放服务实现后台朗读、自动滚动、播放 / 暂停、语速与音调调节。
  Built on the system Android TextToSpeech with a foreground playback service: background reading, auto-scroll, play / pause, and speed / pitch control.

- **划线与笔记 / Highlights & notes**
  对正文进行划线标注并添加笔记，数据本地持久化，便于回顾与导出。
  Highlight passages and attach notes; everything is stored locally for easy review.

- **划词翻译与 AI 分析 / Translation & AI analysis**
  选中文字即可调用百度翻译、百度 LLM、自定义 LLM 引擎或内置词典进行翻译 / 语法分析；带翻译缓存。需用户自备 API Key 与网络。
  Select text to translate or analyze it via Baidu Translate, Baidu LLM, a custom LLM engine, or the built-in dictionary, with a translation cache. Requires the user's own API key and network access.

- **自定义长截屏 / In-app long screenshot**
  不依赖系统能力，将「本章 / 从当前位置 / 全书」渲染为一张长图，保存到相册并支持系统分享（系统级长截图在部分定制 ROM 上不可用）。
  Independent of system capabilities: renders the current chapter / everything from the current position / the whole book into a single long image, saved to the gallery and shareable (useful where system long-screenshot is unavailable on some custom ROMs).

- **阅读统计 / Reading statistics**
  基于 MPAndroidChart 展示阅读时长、进度等可视化图表。
  Visual charts (via MPAndroidChart) of reading time, progress, and more.

- **设置与偏好 / Settings & preferences**
  主题、字体、TTS、翻译引擎等偏好均通过 DataStore 持久化。
  Theme, font, TTS, and translation-engine preferences are persisted via DataStore.

---

## 技术栈 / Tech Stack

- **语言与 UI / Language & UI**：Kotlin 2.0 + Jetpack Compose（BOM 2024.09.00，对应 Compose 1.7）
- **架构 / Architecture**：Hilt（依赖注入）、Room（本地数据库）、Navigation Compose、DataStore
- **电子书解析 / Parsing**：Readium（EPUB）、libmobi（MOBI/AZW，LGPL-3.0，经 JNI 原生动态链接）、Jsoup（HTML）
- **网络与序列化 / Network & Serialization**：Retrofit / OkHttp、kotlinx-serialization、Coil（图片）
- **图表 / Charts**：MPAndroidChart
- **原生组件 / Native**：`mobi_jni.c`（C + CMake，通过 FetchContent 拉取并动态链接 libmobi v0.12）
- **平台 / Platform**：`minSdk 29` / `targetSdk 34`，构建需 NDK 25.2.9519653 与 JDK 17

---

## 构建与运行 / Build & Run

### 前置条件 / Prerequisites

- Android SDK（compileSdk 34）与 NDK **25.2.9519653**
- JDK 17
- 首次 Sync 需要联网：CMake 会通过 FetchContent 拉取 libmobi v0.12 源码（仅一次，之后有缓存）
- Android Studio（推荐）或命令行 Gradle

### 步骤 / Steps

```bash
# 1. 克隆仓库 / Clone
git clone <your-repo-url> DeepRead
cd DeepRead

# 2. 用 Android Studio 打开，或命令行构建 / Open in Android Studio, or build via CLI
./gradlew assembleDebug        # 调试包 / debug APK
./gradlew assembleRelease     # 签名发布包（需自行配置 signingConfig）/ signed release (configure signingConfig yourself)
```

> 说明：MOBI / AZW 解析依赖动态链接的 `libmobi.so`，已通过 `SHARED` 方式链接以满足 LGPL-3.0 的「可替换」要求。
> Note: MOBI / AZW parsing depends on the dynamically linked `libmobi.so`, linked as `SHARED` to satisfy the LGPL-3.0 "replaceable" requirement.

---

## 开源协议 / License

### 本项目代码 / This project's code

**知阅 DeepRead 中除 `libmobi` 以外的所有源代码（Kotlin、资源、原生 `mobi_jni.c` 胶水层等）以 MIT 协议开源。**
**All source code in DeepRead except `libmobi` (the Kotlin code, resources, and the `mobi_jni.c` JNI glue, etc.) is licensed under the MIT License.**

```
Copyright (c) 2026 知阅 DeepRead contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

完整的 MIT 文本见仓库根目录的 [`LICENSE`](./LICENSE) 文件。
The full MIT text is in the [`LICENSE`](./LICENSE) file at the repository root.

### libmobi 的 LGPL-3.0 义务 / libmobi's LGPL-3.0 obligations

本项目在运行时通过**动态链接**的方式使用 **libmobi v0.12**（LGPL-3.0-or-later）。依据 LGPL-3.0 第 4 条，分发本应用须满足以下义务（本仓库已尽力满足）：

1. 显著声明使用了 libmobi 且受 LGPL 覆盖（即本说明）；
2. 随包附带 **GNU GPL v3 与 LGPL v3 全文**（见仓库 [`COPYING`](./COPYING)）；
3. 保留 libmobi 的版权声明；
4. 因采用共享库（`.so`）动态链接，用户可用修改版 libmobi 重新链接 / 替换 `libmobi.so`；
5. 提供 libmobi 对应源码：本项目构建所用为 [bfabiszewski/libmobi @ v0.12](https://github.com/bfabiszewski/libmobi/releases/tag/v0.12)。

This project uses **libmobi v0.12** (LGPL-3.0-or-later) **dynamically linked** at runtime. Under LGPL-3.0 §4, distributing the app requires (and this repo endeavors to satisfy): (1) prominent notice that libmobi is used and covered by the LGPL; (2) the full text of the GNU GPL v3 and LGPL v3 accompanying the work (see [`COPYING`](./COPYING)); (3) libmobi's copyright notice retained; (4) because linking is via a shared library (`.so`), users may relink / replace `libmobi.so` with a modified version; (5) corresponding libmobi source: this project builds [bfabiszewski/libmobi @ v0.12](https://github.com/bfabiszewski/libmobi/releases/tag/v0.12).

---

## 第三方依赖许可 / Third-Party Licenses

| 依赖 / Dependency | 用途 / Used for | 协议 / License |
| --- | --- | --- |
| **libmobi** (native, dynamic) | MOBI / AZW 解析 | **LGPL-3.0-or-later** |
| Readium Kotlin Toolkit | EPUB 解析 | Readium License（宽松 / permissive） |
| AndroidX（Compose / Navigation / Room / Hilt / DataStore 等） | 基础框架 | Apache-2.0 |
| Retrofit / OkHttp | 网络请求 | Apache-2.0 |
| Coil | 图片加载 | Apache-2.0 |
| Jsoup | HTML 解析 | MIT |
| MPAndroidChart | 图表 | Apache-2.0 |
| kotlinx（coroutines / serialization） | 协程 / 序列化 | Apache-2.0 |

其余依赖大多为 Apache-2.0 / MIT / BSD 等宽松协议。完整归属信息可在各依赖上游仓库查询。
Most other dependencies are permissive (Apache-2.0 / MIT / BSD). Full attribution is available in each upstream repository.

---

## 免责声明 / Disclaimer

1. **版权与内容 / Copyright & content**
   本应用仅作为电子书阅读工具，不对用户导入的任何书籍内容的版权负责。用户须确保对所导入的书籍拥有合法权利（如已购买、自有或获得授权）。严禁使用本应用传播任何侵权内容。
   This app is provided solely as an ebook reading tool and is not responsible for the copyright of any imported book content. Users must ensure they have the legal right (e.g., purchased, owned, or authorized) to the books they import. Do not use this app to distribute infringing content.

2. **第三方服务 / Third-party services**
   翻译、AI 分析等功能依赖第三方服务（如百度翻译、百度 LLM、自定义 LLM），需用户**自备 API Key** 并自行承担由此产生的费用与条款。开发者不保证第三方服务的可用性、准确性或安全性，亦不承担相关费用与数据责任。
   Translation and AI-analysis features rely on third-party services (e.g., Baidu Translate, Baidu LLM, custom LLM) and require the user's **own API key**; the user bears all resulting costs and terms. The developer makes no warranty as to the availability, accuracy, or safety of third-party services, nor any liability for related costs or data.

3. **语音朗读 / Text-to-speech**
   朗读质量取决于设备已安装的 TTS 引擎与语音包，开发者不保证特定语言或音色的可用性。
   TTS quality depends on the device's installed TTS engine and voice packs; the developer does not guarantee availability of any specific language or voice.

4. **加密 / DRM 限制 / Encryption & DRM**
   受 libmobi 能力限制，本应用**不支持**带有 DRM / 加密保护的 MOBI / AZW 文件。
   Due to libmobi's capabilities, this app **does not support** DRM-encrypted MOBI / AZW files.

5. **「按现状」提供 / As-is**
   本软件按「现状」提供，不提供任何明示或暗示的担保。作者与贡献者不对因使用本软件导致的任何直接或间接损失负责。
   The software is provided "as is", without any express or implied warranty. Authors and contributors are not liable for any direct or indirect damages arising from its use.

6. **开发背景与安全声明 / Development background & security**
   本应用由作者借助编程工具并搭配大模型辅助开发完成，作者并非专业 Android 开发从业者。受此限制，软件难以做到全方位安全防护，无法保证规避全部潜在漏洞与安全隐患。请使用者自行甄别风险，**所有使用风险由使用者自行承担**。
   This app was built by the author using coding tools together with large-language-model assistance; the author is not a professional Android developer. Consequently, the software cannot offer comprehensive security protection and cannot guarantee that all potential vulnerabilities or security weaknesses are avoided. Users should assess the risks on their own — **all usage risks are borne solely by the user**.

---

## 隐私 / Privacy

- 阅读数据（书架、进度、划线、笔记、设置）**仅存储在设备本地**（Room 数据库与 DataStore），不会上传到任何服务器。
- `INTERNET` 权限仅用于翻译 / AI 分析等需联网的功能，以及系统 TTS 引擎的包可见性查询；应用本身不收集、不上传任何个人数据。
- Reading data (bookshelf, progress, highlights, notes, settings) is stored **locally on the device only** (Room database and DataStore) and is never uploaded to any server.
- The `INTERNET` permission is used solely for online features such as translation / AI analysis, and for the system TTS engine's package-visibility query. The app does not collect or upload any personal data.

---

<p align="center">知阅 DeepRead · 用 Compose 打造的纯净阅读体验</p>
