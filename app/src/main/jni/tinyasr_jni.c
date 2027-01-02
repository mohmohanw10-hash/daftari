/* JNI bridge for tinyasr (https://github.com/dkaraush/tinyasr, Apache-2.0).
 * Built in the GitHub Actions workflow together with the Rust static library
 * (cargo build --release --features c-api --target aarch64-linux-android)
 * into libtinyasr.so for arm64-v8a.
 */
#include <jni.h>
#include <stdint.h>
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "tinyasr.h"
#include "tinylid.h"

static char g_err[512];

static void set_err(const char *e) {
    if (!e) e = "";
    strncpy(g_err, e, sizeof(g_err) - 1);
    g_err[sizeof(g_err) - 1] = 0;
}

static uint8_t *read_all(const char *path, size_t *out_len) {
    *out_len = 0;
    if (!path) return NULL;
    FILE *f = fopen(path, "rb");
    if (!f) return NULL;
    if (fseek(f, 0, SEEK_END) != 0) { fclose(f); return NULL; }
    long sz = ftell(f);
    if (sz <= 0) { fclose(f); return NULL; }
    if (fseek(f, 0, SEEK_SET) != 0) { fclose(f); return NULL; }
    uint8_t *buf = (uint8_t *) malloc((size_t) sz);
    if (!buf) { fclose(f); return NULL; }
    size_t rd = fread(buf, 1, (size_t) sz, f);
    fclose(f);
    if (rd != (size_t) sz) { free(buf); return NULL; }
    *out_len = (size_t) sz;
    return buf;
}

JNIEXPORT jint JNICALL
Java_com_daftari_app_TinyAsrNative_version(JNIEnv *env, jobject thiz) {
    (void) env;
    (void) thiz;
    return (jint) tinyasr_version();
}

JNIEXPORT jstring JNICALL
Java_com_daftari_app_TinyAsrNative_lastError(JNIEnv *env, jobject thiz) {
    (void) thiz;
    return (*env)->NewStringUTF(env, g_err);
}

JNIEXPORT jlong JNICALL
Java_com_daftari_app_TinyAsrNative_load(JNIEnv *env, jobject thiz, jstring asr, jstring vad) {
    (void) thiz;
    if (!asr || !vad) {
        set_err("missing model path");
        return 0;
    }
    const char *a = (*env)->GetStringUTFChars(env, asr, NULL);
    const char *v = (*env)->GetStringUTFChars(env, vad, NULL);
    tinyasr_models *m = NULL;
    set_err("");
    if (a && v) {
        m = tinyasr_load_file(a, v, g_err, sizeof(g_err));
        if (m) tinyasr_set_threads(m, 2);
    } else {
        set_err("bad model path");
    }
    if (a) (*env)->ReleaseStringUTFChars(env, asr, a);
    if (v) (*env)->ReleaseStringUTFChars(env, vad, v);
    return (jlong) (intptr_t) m;
}

JNIEXPORT void JNICALL
Java_com_daftari_app_TinyAsrNative_setThreads(JNIEnv *env, jobject thiz, jlong m, jint n) {
    (void) env;
    (void) thiz;
    if (m == 0) return;
    tinyasr_set_threads((tinyasr_models *) (intptr_t) m, n > 0 ? (uint32_t) n : 0);
}

JNIEXPORT jint JNICALL
Java_com_daftari_app_TinyAsrNative_setParaFile(JNIEnv *env, jobject thiz, jlong m, jstring path) {
    (void) thiz;
    if (m == 0 || !path) return 0;
    const char *p = (*env)->GetStringUTFChars(env, path, NULL);
    int ok = 0;
    if (p) {
        set_err("");
        ok = tinyasr_set_para_file((tinyasr_models *) (intptr_t) m, p, g_err, sizeof(g_err));
    }
    if (p) (*env)->ReleaseStringUTFChars(env, path, p);
    return (jint) ok;
}

JNIEXPORT void JNICALL
Java_com_daftari_app_TinyAsrNative_free(JNIEnv *env, jobject thiz, jlong m) {
    (void) env;
    (void) thiz;
    if (m == 0) return;
    tinyasr_free((tinyasr_models *) (intptr_t) m);
}

JNIEXPORT jint JNICALL
Java_com_daftari_app_TinyAsrNative_langCount(JNIEnv *env, jobject thiz, jlong m) {
    (void) env;
    (void) thiz;
    if (m == 0) return 0;
    return (jint) tinyasr_lang_count((const tinyasr_models *) (intptr_t) m);
}

JNIEXPORT jstring JNICALL
Java_com_daftari_app_TinyAsrNative_lang(JNIEnv *env, jobject thiz, jlong m, jint i) {
    (void) thiz;
    if (m == 0) return NULL;
    const char *l = tinyasr_lang((const tinyasr_models *) (intptr_t) m, (uint32_t) i);
    if (!l) return NULL;
    return (*env)->NewStringUTF(env, l);
}

JNIEXPORT jlong JNICALL
Java_com_daftari_app_TinyAsrNative_sessionNew(JNIEnv *env, jobject thiz, jlong m, jstring lang) {
    (void) thiz;
    if (m == 0 || !lang) {
        set_err("missing model or language");
        return 0;
    }
    const char *l = (*env)->GetStringUTFChars(env, lang, NULL);
    tinyasr_session *s = NULL;
    set_err("");
    if (l) {
        s = tinyasr_session_new((const tinyasr_models *) (intptr_t) m, l, NULL, 0, 0,
                                g_err, sizeof(g_err));
        if (l) (*env)->ReleaseStringUTFChars(env, lang, l);
    }
    return (jlong) (intptr_t) s;
}

JNIEXPORT jstring JNICALL
Java_com_daftari_app_TinyAsrNative_sessionPush(JNIEnv *env, jobject thiz, jlong s, jfloatArray pcm) {
    (void) thiz;
    if (s == 0 || !pcm) return NULL;
    jsize n = (*env)->GetArrayLength(env, pcm);
    if (n <= 0) return NULL;
    jfloat *buf = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!buf) return NULL;
    const char *res = tinyasr_session_push((tinyasr_session *) (intptr_t) s,
                                           (const float *) buf, (size_t) n);
    jstring out = res ? (*env)->NewStringUTF(env, res) : NULL;
    (*env)->ReleaseFloatArrayElements(env, pcm, buf, JNI_ABORT);
    return out;
}

JNIEXPORT jstring JNICALL
Java_com_daftari_app_TinyAsrNative_sessionFinish(JNIEnv *env, jobject thiz, jlong s) {
    (void) thiz;
    if (s == 0) return NULL;
    const char *res = tinyasr_session_finish((tinyasr_session *) (intptr_t) s);
    if (!res) return NULL;
    return (*env)->NewStringUTF(env, res);
}

JNIEXPORT void JNICALL
Java_com_daftari_app_TinyAsrNative_sessionFree(JNIEnv *env, jobject thiz, jlong s) {
    (void) env;
    (void) thiz;
    if (s == 0) return;
    tinyasr_session_free((tinyasr_session *) (intptr_t) s);
}

JNIEXPORT jlong JNICALL
Java_com_daftari_app_TinyAsrNative_fileNew(JNIEnv *env, jobject thiz, jlong m, jstring lang, jint beam) {
    (void) thiz;
    if (m == 0 || !lang) {
        set_err("missing model or language");
        return 0;
    }
    const char *l = (*env)->GetStringUTFChars(env, lang, NULL);
    tinyasr_file *f = NULL;
    set_err("");
    if (l) {
        f = tinyasr_file_new((const tinyasr_models *) (intptr_t) m, l,
                             beam > 0 ? (uint32_t) beam : 0, g_err, sizeof(g_err));
        (*env)->ReleaseStringUTFChars(env, lang, l);
    }
    return (jlong) (intptr_t) f;
}

JNIEXPORT void JNICALL
Java_com_daftari_app_TinyAsrNative_filePush(JNIEnv *env, jobject thiz, jlong f, jfloatArray pcm) {
    (void) thiz;
    if (f == 0 || !pcm) return;
    jsize n = (*env)->GetArrayLength(env, pcm);
    if (n <= 0) return;
    jfloat *buf = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!buf) return;
    tinyasr_file_push((tinyasr_file *) (intptr_t) f, (const float *) buf, (size_t) n);
    (*env)->ReleaseFloatArrayElements(env, pcm, buf, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_com_daftari_app_TinyAsrNative_fileFinish(JNIEnv *env, jobject thiz, jlong f) {
    (void) env;
    (void) thiz;
    if (f == 0) return;
    tinyasr_file_finish((tinyasr_file *) (intptr_t) f);
}

JNIEXPORT jstring JNICALL
Java_com_daftari_app_TinyAsrNative_fileNext(JNIEnv *env, jobject thiz, jlong f) {
    (void) thiz;
    if (f == 0) return NULL;
    const char *w = tinyasr_file_next((tinyasr_file *) (intptr_t) f);
    if (!w) return NULL;
    return (*env)->NewStringUTF(env, w);
}

JNIEXPORT jfloat JNICALL
Java_com_daftari_app_TinyAsrNative_fileProgress(JNIEnv *env, jobject thiz, jlong f) {
    (void) env;
    (void) thiz;
    if (f == 0) return -1.0f;
    return (jfloat) tinyasr_file_progress((const tinyasr_file *) (intptr_t) f);
}

JNIEXPORT void JNICALL
Java_com_daftari_app_TinyAsrNative_fileFree(JNIEnv *env, jobject thiz, jlong f) {
    (void) env;
    (void) thiz;
    if (f == 0) return;
    tinyasr_file_free((tinyasr_file *) (intptr_t) f);
}

JNIEXPORT jlong JNICALL
Java_com_daftari_app_TinyAsrNative_lidLoad(JNIEnv *env, jobject thiz, jstring path) {
    (void) thiz;
    if (!path) return 0;
    const char *p = (*env)->GetStringUTFChars(env, path, NULL);
    if (!p) return 0;
    size_t len = 0;
    uint8_t *buf = read_all(p, &len);
    (*env)->ReleaseStringUTFChars(env, path, p);
    if (!buf || len == 0) {
        if (buf) free(buf);
        return 0;
    }
    TinylidModel *m = tinylid_load(buf, len);
    free(buf);
    return (jlong) (intptr_t) m;
}

JNIEXPORT jint JNICALL
Java_com_daftari_app_TinyAsrNative_lidSetVad(JNIEnv *env, jobject thiz, jlong lid, jstring path) {
    (void) thiz;
    if (lid == 0 || !path) return 0;
    const char *p = (*env)->GetStringUTFChars(env, path, NULL);
    if (!p) return 0;
    size_t len = 0;
    uint8_t *buf = read_all(p, &len);
    (*env)->ReleaseStringUTFChars(env, path, p);
    if (!buf || len == 0) {
        if (buf) free(buf);
        return 0;
    }
    int ok = tinylid_set_vad((TinylidModel *) (intptr_t) lid, buf, len) == 0 ? 1 : 0;
    free(buf);
    return (jint) ok;
}

JNIEXPORT jstring JNICALL
Java_com_daftari_app_TinyAsrNative_lidDetect(JNIEnv *env, jobject thiz, jlong lid,
                                             jfloatArray pcm, jstring candidates) {
    (void) thiz;
    if (lid == 0 || !pcm || !candidates) return NULL;
    jsize n = (*env)->GetArrayLength(env, pcm);
    if (n <= 0) return NULL;
    const char *c = (*env)->GetStringUTFChars(env, candidates, NULL);
    jfloat *buf = (*env)->GetFloatArrayElements(env, pcm, NULL);
    jstring out = NULL;
    if (c && buf) {
        char lang[32];
        char res[64];
        float p = 0.0f;
        lang[0] = 0;
        int32_t ok = tinylid_detect((const TinylidModel *) (intptr_t) lid,
                                    (const float *) buf, (size_t) n, c,
                                    lang, sizeof(lang), &p);
        if (ok == 1 && lang[0] != 0) {
            snprintf(res, sizeof(res), "%s\t%.3f", lang, (double) p);
            out = (*env)->NewStringUTF(env, res);
        }
    }
    if (buf) (*env)->ReleaseFloatArrayElements(env, pcm, buf, JNI_ABORT);
    if (c) (*env)->ReleaseStringUTFChars(env, candidates, c);
    return out;
}

JNIEXPORT void JNICALL
Java_com_daftari_app_TinyAsrNative_lidFree(JNIEnv *env, jobject thiz, jlong lid) {
    (void) env;
    (void) thiz;
    if (lid == 0) return;
    tinylid_free((TinylidModel *) (intptr_t) lid);
}
