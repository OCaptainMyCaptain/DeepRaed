# MOBI 格式导入解析技术方案调研

> 调研日期：2026-07-30
> 目标：为知阅（DeepRead）Android 阅读器增加 MOBI/AZW/AZW3 导入解析能力
> 项目现状：Kotlin + Jetpack Compose + Hilt + Room，已有 EPUB 渲染管线

---

## 一、MOBI 格式边界（先划清能力范围，避免踩坑）

MOBI 本质 = **PalmDB(PDB) 容器** + **PalmDOC 压缩** + **MOBI 头/EXTH 元数据** + **HTML 正文**（切成 4096 字节 record 存储）。

变体谱系：

| 格式 | 年份 | 基础 | 说明 |
|------|------|------|------|
| MOBI7 | 2000 | PalmDOC | 老格式，HTML 3.2 子集 |
| AZW | 2007 | MOBI + Amazon DRM | 本质带版权的 MOBI |
| AZW3/KF8 | 2011 | HTML5/CSS3 子集 | 现代 Kindle 格式，**双格式封装**（同时含 MOBI7 回退） |
| KFX | 2015 | Amazon Ion 二进制 | **无开源解析器**，仅 Amazon 官方工具 |

关键约束：
- **KFX 无法用开源方案解析** → 需引导用户使用 AZW3/MOBI（Send-to-Kindle 现已接受 EPUB）。
- **带 DRM 的 AZW 无法解析**（Mobipocket DRM 绑定设备），仅支持无版权文件。
- Amazon 2021 年停止接受 MOBI 投稿、2022 年停止投递 MOBI，但存量文件仍广泛流通。
- 压缩算法分两种：PalmDOC(LZ77 变体) 与 Huffman/HUFF-CDIC，后者需 Huffman 表解析。

---

## 二、方案总览（按优先级）

| 优先级 | 方案 | 适合度 | 核心依赖 |
|--------|------|--------|----------|
| ① 开源完整项目 | libmobi（C库）+ JNI/转换封装 | ⭐⭐⭐⭐⭐ | 业界事实标准 |
| ① 开源完整项目 | gregko/EbookConverter（AAR，MOBI→EPUB） | ⭐⭐⭐⭐ | 最快集成 |
| ① 开源项目参考 | episteme（同技术栈 Compose 阅读器） | ⭐⭐⭐⭐ | JNI 绑定范式 |
| ② 开源库 | libmobi（直接集成 C 库） | ⭐⭐⭐⭐⭐ | 最底层能力 |
| ② 开源库 | mobi-api4java / marcelmay/lib-mobi（Java） | ⭐ | 仅元数据，不能取正文 |
| ③ 组件 | 自写 JNI 封装 libmobi | ⭐⭐⭐⭐ | 控制力最强 |
| ③ 组件 | Chaquopy 跑 Calibre ebook-convert | ⭐⭐ | 重、慢 |
| ④ 自研 | 从零解析 PDB/PalmDOC/KF8 | ⭐ | 极不推荐 |

---

## 三、① 开源完整项目 / 方案

### 3.1 libmobi（**C 库，LGPL-3.0**）— 事实标准
- 仓库：`bfabiszewski/libmobi`（stars 449，持续维护，2023 仍有 release）
- 能力：解析 PDB/MOBI/AZW/AZW3/AZW4、KF8、旧 PalmDOC；提取 HTML/CSS/字体/图片为 "rawml"；重建目录链接与索引；支持加密文档读写。
- **已验证可在 Android 编译**（arm/arm64/x86，NDK 交叉编译），被以下产品使用：Calibre、KyBook 2、@Voice Aloud Reader、QLMobi、Librera Reader、KOReader。
- 许可证：LGPL-3.0（动态链接 .so + 提供源码/修改即合规，**不要求你的 App 开源**）。

### 3.2 gregko/EbookConverter — 现成的 Android AAR
- 仓库：`gregko/EbookConverter`（LGPL）
- 实质：把 libmobi 封装成 `libEbookConv.so` + 提供 **MOBI/AZW/PRC → EPUB** 转换，以 `.aar` 形式发布（含 debug/release）。
- 已在 `@Voice Aloud Reader`（千万级下载应用）生产使用。
- **最快集成路径**：引入 AAR → 调原生方法把 .mobi 转成 .epub → 复用你已有的 EPUB 渲染管线。
- 注意：内置 libmobi 是 2020 年快照，支持 AZW3，不支持 KFX。

### 3.3 faltiska/EbookConverter
- 上述项目的构建增强版，专门产出 `.aar`（`mobi2epub`），加了错误码便于调试。可直接用其产出物。

### 3.4 episteme（**最贴近本项目技术栈的参考实现**）
- 仓库：`Aryan-Raj3112/episteme`（Kotlin + Jetpack Compose + Room，AGPL-3.0）
- 关键做法：**MOBI/AZW3 用 libmobi 自定义 JNI 绑定解析**，EPUB 用 Jsoup 解析，PDF 用 pdfium-android。
- 价值：它证明"Compose + libmobi JNI + 现有阅读引擎"这条路完全可行，**可直接参考其 JNI 桥接写法**（但 AGPL 代码不要直接复制，仅借鉴思路）。

### 3.5 KOReader / FBReader（引擎级参考）
- KOReader 用 CREngine，**内部把 MOBI/AZW 转换后渲染**；FBReader 用 ZL Toolkit + `MobipocketHtmlBookReader`（C++ 纯原生解析 PDB/EXTH/HTML）。
- 代码量大（C/C++/Lua），适合作为**处理边缘情况（KF8 双格式、索引、图片）的参考**，不适合整体引入。

---

## 四、② 开源库（纯库，非完整项目）

- **libmobi**（见上）— 真正能取正文的库。其余 Java 库基本只能读元数据：
- `marcelmay/lib-mobi`（Java）：**只读取 MOBI/AZW3 头部元数据**（书名/作者/ISBN），不能提取正文。
- `mobi-api4java`（Java，0.0.1-SNAPSHOT）：能读/改元数据与封面，**正文提取不可靠、年久失修**。
- `nl.siegmann.epublib`：仅 EPUB，**不能解析 MOBI**（网上误用它读 mobi 的示例是错的）。
- Aspose / GroupDocs 云服务：商业、需联网、**非离线方案**，不符合本地阅读器定位 → 排除。

> 结论：Android 上没有可靠的"纯 Java/Kotlin MOBI 正文解析库"。**所有可行方案最终都回到 libmobi（C）**。

---

## 五、③ 组件方案

### 5.1 自写 JNI 封装 libmobi（推荐的控制力方案）
流程：`libmobi.so`（NDK 编译）→ JNI 桥 → Kotlin 调用 `mobi_load_file` / `mobi_parse_rawml` → 得到 HTML + 图片 + CSS + TOC → 用 Jsoup 解析进你现有的章节/段落模型。
- 已有成熟参考：episteme 的 JNI 绑定、CSDN 上 `sky_pjf` 的 `openFile` JNI 示例、longluo 的 Android.mk/Application.mk（arm64-v8a + armeabi-v7a）。
- 优点：无中间 EPUB 文件、可增量解析大书、紧跟 libmobi 更新。
- 成本：需维护 NDK 构建（CMake 或 ndk-build）、处理 ABI 分包。

### 5.2 Chaquopy 内嵌 Python 跑 Calibre
- `com.econverter.app`（F-Droid，GPL-3.0）即此思路：Chaquopy 把 Calibre fork（`ebook-converter`）搬上 Android，支持 20+ 格式互转。
- 缺点：APK 体积大（含 Python 运行时）、首次转换慢、调试难。**仅当还需要 PDF/DOCX 等多格式转换时才值得**。

---

## 六、④ 自研（不推荐）

从零实现需逆向解析：PDB 头 → PalmDOC 头 → MOBI 头 → EXTH → 解压 PalmDOC(LZ77)/HUFF-CDIC(Huffman 表) → 还原 HTML。
- FBReader、KindleUnpack 当年都是这么硬啃出来的。
- 现实成本：KF8 双格式、Huffman 表、索引重建、图片资源引用等坑极多，**数月工作量且易出隐蔽 bug**。除非有特殊合规要求，否则不应自研。

---

## 七、针对本项目（已支持 EPUB）的推荐落地路径

你已有 EPUB 渲染与 TTS 内容模型，MOBI 的最佳归宿是**融入该管线**，两条路线：

**路线 A（最快，1~2 天）：用 EbookConverter AAR 转 EPUB**
```
用户导入 .mobi
  → 调 libEbookConv.so → 生成 .epub
  → 进入现有 EPUB 导入/渲染/TTS 流程
```
优点：几乎不碰 NDK，直接复用全部已有能力。缺点：依赖 2020 版 libmobi 快照、产出临时 EPUB 文件需管理。

**路线 B（最优，长期）：JNI 封装最新 libmobi，直出内部模型**
```
用户导入 .mobi
  → JNI 调 libmobi → 解析 rawml (HTML + 图片 + CSS + TOC)
  → Jsoup 解析 → 映射进现有 Chapter/Paragraph 模型
  → 复用渲染与 TTS
```
优点：无中间文件、可控、可持续更新 libmobi。参考 episteme 的 JNI 写法，技术栈完全契合。

> **决策（2026-07-30）**：采用 **路线 B（libmobi + NDK/JNI）** 直接实现，不再走路线 A。
> 理由：路线 A 依赖外部 AAR 二进制（体积大、GPLv3 许可证传染风险），而本项目的目标环境可正常配置 NDK，
> 路线 B 覆盖最广（MOBI7 / KF8 / 图片 / 封面 / Huffman）、体积可控、LGPL-3.0 动态链接可合规。

### 实施状态
- `app/src/main/cpp/CMakeLists.txt`：FetchContent 引入 libmobi `v0.12`，编译为动态库 `libmobi.so` + JNI 胶水 `libmobi_jni.so`。
- `app/src/main/cpp/mobi_jni.c`：JNI 封装——打开/解析/提取元数据（标题、作者）与图片资源，返回 `Object[4]`。
- `app/src/main/java/com/deepread/parser/MobiNative.kt` + `MobiParser.kt`：Kotlin 门面，复用 `HtmlToChapterConverter` 与现有 `Chapter` 模型，对 `BookRepository` 接口无变更。
- `app/build.gradle.kts`：已加 `ndkVersion` / `abiFilters` / `externalNativeBuild.cmake`。
- **LGPL-3.0 合规**：libmobi 以动态库形式链接，用户可替换 `libmobi.so`；遵守 LGPL 义务（保留版权声明、提供源码/构建脚本）。
- **待验证（用户真机/IDEA）**：本沙箱无 NDK 且无网络拉取 libmobi，未做编译验证；需在本地 Sync 一次以触发 libmobi 下载与 NDK 构建。已知待真机确认点：图片 `<img recindex="N">` → 本地路径 的映射（若 libmobi 输出改用 `src="imageN.jpg"` 形式，需微调 `MobiParser.rewriteImageRefs`）。

---

## 八、关键风险与约束清单

1. **KFX 不支持**：引导用户用 AZW3/MOBI；可在导入时检测 magic bytes，KFX 直接提示不支持。
2. **DRM 文件不支持**：带版权的 AZW 无法解析，需提示"仅支持无版权文件"。
3. **LGPL 合规**：libmobi 以动态 .so 形式集成 + 公开你对 libmobi 的修改源码即可，**不会强制你的 App 开源**。若选 episteme 思路请勿直接复制其 AGPL 代码。
4. **NDK 构建复杂度**：需 CMake/ndk-build + 多 ABI 分包（arm64-v8a 必选，armeabi-v7a 兼容老机）。
5. **大文件性能**：MOBI 可能含 MOBI7+KF8 双份正文，解析建议放在后台协程 + 进度提示。
6. **图片/字体资源**：KF8 可能含 PNG/SVG/嵌入字体，需把资源落到缓存目录并按 HTML 中路径重写。

---

## 九、参考项目清单

| 项目 | 地址 | 许可 | 用途 |
|------|------|------|------|
| libmobi | github.com/bfabiszewski/libmobi | LGPL-3.0 | 核心解析库 |
| gregko/EbookConverter | github.com/gregko/EbookConverter | LGPL | MOBI→EPUB AAR |
| faltiska/EbookConverter | github.com/faltiska/EbookConverter | LGPL | 构建增强 AAR |
| episteme | github.com/Aryan-Raj3112/episteme | AGPL-3.0 | JNI 绑定参考（思路） |
| KOReader | koreader.com | GPL | 引擎级参考 |
| FBReader | github.com/geometer/FBReader | GPL | PDB/MOBI 解析参考 |
| EbookConverter(F-Droid) | com.econverter.app | GPL-3.0 | Chaquopy+Calibre 参考 |
