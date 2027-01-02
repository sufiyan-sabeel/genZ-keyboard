package com.genz.keyboard.voiceflow.tinyasr

/**
 * JNI-мост к TinyASR. Библиотека собирается из `src/main/cpp/tinyasr_jni.cpp` и грузится лениво:
 * если сборка без нативной части, движок честно считает себя недоступным.
 */
object TinyAsrNative {

    val loaded: Boolean by lazy {
        runCatching { System.loadLibrary("genztinyasr") }.isSuccess
    }

    /** Версия библиотеки (tinyasr_version) — по ней правило версий в TinyAsrModels. */
    external fun nativeVersion(): Int

    /** Загрузить модель и VAD. 0 — не удалось, причина в err[0]. */
    external fun nativeLoad(asrPath: String, vadPath: String, threads: Int, err: Array<String>): Long

    external fun nativeFree(models: Long)

    /** Языки, которые называет сам файл модели. */
    external fun nativeLanguages(models: Long): Array<String>

    external fun nativeSessionNew(models: Long, lang: String, beam: Int, err: Array<String>): Long

    external fun nativeSessionPush(session: Long, pcm: FloatArray, count: Int): String?

    external fun nativeSessionFinish(session: Long): String?

    external fun nativeSessionFree(session: Long)
}
