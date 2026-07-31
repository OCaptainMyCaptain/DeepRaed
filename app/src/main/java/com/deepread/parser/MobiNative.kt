package com.deepread.parser

/**
 * libmobi (NDK/JNI) 的 Kotlin 门面。
 *
 * 底层由 [app/src/main/cpp/mobi_jni.c] 实现，链接动态库 libmobi (LGPL-3.0)。
 * 库以动态链接方式引入，便于 LGPL-3.0 合规（用户可替换 libmobi.so）。
 */
object MobiNative {
    init {
        System.loadLibrary("mobi_jni")
    }

    /**
     * 解析 MOBI 文件。
     *
     * @return `[title, author|null, rawmlBytes, imageDir|null]`，
     *         失败时（文件被加密/DRM 保护、KFX 等不支持格式、损坏）返回 null。
     */
    external fun parseFromFile(path: String): Array<Any?>?
}
