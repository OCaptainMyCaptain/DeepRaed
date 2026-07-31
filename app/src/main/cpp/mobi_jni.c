#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <mobi.h>
#include <android/log.h>

#define LOG_TAG "MobiJNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

/*
 * 解析 MOBI 文件，返回 Object[4]:
 *   [0] title    : String
 *   [1] author   : String | null
 *   [2] rawml    : byte[]  (UTF-8 HTML，由 Kotlin 端按 UTF-8 解码)
 *   [3] imageDir : String | null  (提取出的图片目录；无图则为 null)
 * 失败（加密/DRM/不支持/损坏）返回 null。
 */
/*
 * 拼接 MOBIPart 链表：markup / flow 都是链表，只取头节点的 data/size
 * 会漏掉后续片段（表现为"只有一页"）。这里把所有节点顺序拼成完整缓冲区。
 */
static unsigned char *concat_parts(MOBIPart *head, size_t *out_len) {
    size_t total = 0;
    for (MOBIPart *p = head; p != NULL; p = p->next) {
        if (p->data != NULL) total += p->size;
    }
    if (total == 0) { *out_len = 0; return NULL; }
    unsigned char *buf = (unsigned char *)malloc(total);
    if (buf == NULL) { *out_len = 0; return NULL; }
    size_t off = 0;
    for (MOBIPart *p = head; p != NULL; p = p->next) {
        if (p->data != NULL && p->size > 0) {
            memcpy(buf + off, p->data, p->size);
            off += p->size;
        }
    }
    *out_len = total;
    return buf;
}

JNIEXPORT jobjectArray JNICALL
Java_com_deepread_parser_MobiNative_parseFromFile(JNIEnv *env, jclass clazz, jstring jpath) {
    const char *path = (*env)->GetStringUTFChars(env, jpath, NULL);
    if (path == NULL) return NULL;

    MOBIData *m = mobi_init();
    if (m == NULL) {
        LOGE("mobi_init failed");
        (*env)->ReleaseStringUTFChars(env, jpath, path);
        return NULL;
    }

    FILE *file = fopen(path, "rb");
    if (file == NULL) {
        LOGE("fopen failed: %s", path);
        mobi_free(m);
        (*env)->ReleaseStringUTFChars(env, jpath, path);
        return NULL;
    }

    MOBI_RET ret = mobi_load_file(m, file);
    fclose(file);
    if (ret != MOBI_SUCCESS) {
        LOGE("mobi_load_file failed, ret=%d", ret);
        mobi_free(m);
        (*env)->ReleaseStringUTFChars(env, jpath, path);
        return NULL;
    }

    MOBIRawml *rawml = mobi_init_rawml(m);
    if (rawml == NULL) {
        mobi_free(m);
        (*env)->ReleaseStringUTFChars(env, jpath, path);
        return NULL;
    }

    ret = mobi_parse_rawml_opt(rawml, m, true, false, true);
    if (ret != MOBI_SUCCESS) {
        LOGE("mobi_parse_rawml failed, ret=%d", ret);
        mobi_free_rawml(rawml);
        mobi_free(m);
        (*env)->ReleaseStringUTFChars(env, jpath, path);
        return NULL;
    }

    /* 元数据 */
    char *title_c = mobi_meta_get_title(m);
    if (title_c == NULL) {
        char fullname[1024];
        mobi_get_fullname(m, fullname, sizeof(fullname));
        title_c = strdup(fullname);
    }
    char *author_c = mobi_meta_get_author(m); /* 可能为 NULL */

    /* 图片提取到 <path>_mobi_images/ */
    char imgDir[2048];
    snprintf(imgDir, sizeof(imgDir), "%s_mobi_images", path);
    int hasImg = 0;
    mkdir(imgDir, 0700);
    if (rawml->resources != NULL) {
        MOBIPart *part = rawml->resources;
        while (part != NULL) {
            if (part->type == T_JPG || part->type == T_PNG ||
                part->type == T_GIF || part->type == T_BMP) {
                if (part->data != NULL && part->size > 0) {
                    const char *ext = "jpg";
                    if (part->type == T_PNG) ext = "png";
                    else if (part->type == T_GIF) ext = "gif";
                    else if (part->type == T_BMP) ext = "bmp";
                    char fname[2048];
                    snprintf(fname, sizeof(fname), "%s/%zu.%s", imgDir, part->uid, ext);
                    FILE *out = fopen(fname, "wb");
                    if (out != NULL) {
                        fwrite(part->data, 1, part->size, out);
                        fclose(out);
                        hasImg = 1;
                    }
                }
            }
            part = part->next;
        }
    }

    /* 正文：markup 是链表，必须拼接所有节点；KF8 若 markup 为空则退回 flow 链表 */
    size_t markup_len = 0;
    unsigned char *markup_data = concat_parts(rawml->markup, &markup_len);
    if (markup_data == NULL) {
        markup_data = concat_parts(rawml->flow, &markup_len);
    }

    /* NCX 导航抽取（KF8 / 旧式 TOC）：rawml->ncx 为 MOBIIndx*，
       entries[i].label 是条目文本，entries[i].tags 中 tagid==1 的 tagvalues[0] 为字节偏移。
       以 "label\tpos" 形式返回 String[]（结果的第 5 个元素）。
       无 NCX 则 jnav 保持 NULL，Kotlin 端回退到标题/分页符切章。 */
    jobjectArray jnav = NULL;
    if (rawml->ncx != NULL && rawml->ncx->entries_count > 0) {
        jclass strClass = (*env)->FindClass(env, "java/lang/String");
        jobjectArray nav = (*env)->NewObjectArray(env, (jsize)rawml->ncx->entries_count, strClass, NULL);
        size_t cnt = 0;
        for (size_t i = 0; i < rawml->ncx->entries_count; i++) {
            MOBIIndexEntry *e = &rawml->ncx->entries[i];
            if (e->label == NULL) continue;
            size_t pos = 0;
            for (size_t t = 0; t < e->tags_count; t++) {
                if (e->tags[t].tagid == 1 && e->tags[t].tagvalues_count > 0) {
                    pos = e->tags[t].tagvalues[0];
                    break;
                }
            }
            char buf[4096];
            snprintf(buf, sizeof(buf), "%s\t%zu", e->label, pos);
            jstring js = (*env)->NewStringUTF(env, buf);
            (*env)->SetObjectArrayElement(env, nav, (jsize)cnt++, js);
            (*env)->DeleteLocalRef(env, js);
        }
        jnav = nav;
    }

    /* 组装返回数组（5 个元素：title, author, rawml, imageDir, nav[]） */
    jclass objClass = (*env)->FindClass(env, "java/lang/Object");
    jobjectArray result = (*env)->NewObjectArray(env, 5, objClass, NULL);

    jstring jtitle = (*env)->NewStringUTF(env, title_c ? title_c : "");
    (*env)->SetObjectArrayElement(env, result, 0, jtitle);

    if (author_c != NULL) {
        jstring jauthor = (*env)->NewStringUTF(env, author_c);
        (*env)->SetObjectArrayElement(env, result, 1, jauthor);
    }

    if (markup_data != NULL && markup_len > 0) {
        jbyteArray jrawml = (*env)->NewByteArray(env, (jsize)markup_len);
        (*env)->SetByteArrayRegion(env, jrawml, 0, (jsize)markup_len, (jbyte *)markup_data);
        (*env)->SetObjectArrayElement(env, result, 2, jrawml);
    }
    if (markup_data != NULL) free(markup_data);

    if (hasImg) {
        jstring jimg = (*env)->NewStringUTF(env, imgDir);
        (*env)->SetObjectArrayElement(env, result, 3, jimg);
    }

    if (jnav != NULL) {
        (*env)->SetObjectArrayElement(env, result, 4, jnav);
    }

    if (title_c) free(title_c);
    if (author_c) free(author_c);
    mobi_free_rawml(rawml);
    mobi_free(m);
    (*env)->ReleaseStringUTFChars(env, jpath, path);

    return result;
}
