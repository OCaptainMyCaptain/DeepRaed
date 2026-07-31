cmake_minimum_required(VERSION 3.22.1)
project(mobi_jni C)

# ---------- 拉取 libmobi 源码 ----------
# 构建期需要网络（仅本地首次 Sync 时下载一次，之后有缓存）。
# 若 GitHub 不可达，可改为本地路径：把 libmobi 源码放到 app/src/main/cpp/libmobi/ 后
# 用 file(GLOB ...) 直接编，或改为 GIT_TAG 指向你 fork 的提交。
include(FetchContent)
FetchContent_Declare(
        libmobi
        GIT_REPOSITORY https://github.com/bfabiszewski/libmobi
        GIT_TAG        v0.12
)
FetchContent_Populate(libmobi)

# ---------- 编译 libmobi 为动态库 ----------
# 采用动态链接（LGPL-3.0 合规更易满足：用户可替换 libmobi.so）。
# 仅编 src/*.c（tools/tests 在子目录，不参与）。
# 若链接报 zlib 符号冲突：移除下方 miniz 排除并删掉 "z"，改用 libmobi 自带 miniz；
# 反之若报 zlib 未定义：保留排除并保留 "z"（依赖 NDK 自带 zlib）。
file(GLOB LIBMOBI_SRCS "${libmobi_SOURCE_DIR}/src/*.c")
list(FILTER LIBMOBI_SRCS EXCLUDE REGEX ".*miniz\\.c$")

add_library(mobi SHARED ${LIBMOBI_SRCS})
target_include_directories(mobi PUBLIC ${libmobi_SOURCE_DIR}/src)
target_compile_definitions(mobi PRIVATE _GNU_SOURCE)
target_link_libraries(mobi PUBLIC log z m)

# ---------- 我们的 JNI 胶水层 ----------
add_library(mobi_jni SHARED mobi_jni.c)
target_include_directories(mobi_jni PRIVATE ${libmobi_SOURCE_DIR}/src)
target_link_libraries(mobi_jni PRIVATE mobi log)
