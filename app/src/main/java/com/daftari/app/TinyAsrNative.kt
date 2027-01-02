package com.daftari.app

/**
 * ٥٫٥٨: جسر JNI لمكتبة TinyASR (Rust + C API، رخصة Apache 2.0) — libtinyasr.so لـ arm64-v8a.
 * لو المكتبة مش موجودة في النسخة (فشل بناؤها وقت الـCI) available بتبقى false وكل حاجة تانية
 * بترجع بهدوء لمحرك Vosk الموجود.
 */
object TinyAsrNative {

    val available: Boolean = runCatching { System.loadLibrary("tinyasr") }.isSuccess

    external fun version(): Int
    external fun lastError(): String

    external fun load(asr: String, vad: String): Long
    external fun setThreads(m: Long, n: Int)
    external fun setParaFile(m: Long, path: String): Int
    external fun free(m: Long)
    external fun langCount(m: Long): Int
    external fun lang(m: Long, i: Int): String?

    external fun sessionNew(m: Long, lang: String): Long
    external fun sessionPush(s: Long, pcm: FloatArray): String?
    external fun sessionFinish(s: Long): String?
    external fun sessionFree(s: Long)

    external fun fileNew(m: Long, lang: String, beam: Int): Long
    external fun filePush(f: Long, pcm: FloatArray)
    external fun fileFinish(f: Long)
    external fun fileNext(f: Long): String?
    external fun fileProgress(f: Long): Float
    external fun fileFree(f: Long)

    external fun lidLoad(path: String): Long
    external fun lidSetVad(lid: Long, path: String): Int
    external fun lidDetect(lid: Long, pcm: FloatArray, candidates: String): String?
    external fun lidFree(lid: Long)
}
