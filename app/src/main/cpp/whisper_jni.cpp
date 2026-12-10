// JNI-мост между Kotlin (WhisperNative) и whisper.cpp.
// Всё, что делает этот файл: держит контекст модели и превращает PCM 16 кГц в текст.

#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>

#include "whisper.h"

#define LOG_TAG "GenZWhisper"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

struct Engine {
    whisper_context *ctx = nullptr;
    int threads = 4;
    // ставится из Java при отмене: whisper_full проверяет его между кусками аудио
    volatile bool abort = false;
};

bool abort_callback(void *user_data) {
    auto *engine = static_cast<Engine *>(user_data);
    return engine != nullptr && engine->abort;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_genz_keyboard_voiceflow_WhisperNative_init(JNIEnv *env, jobject /*thiz*/, jstring path, jint threads) {
    if (path == nullptr) return 0;
    const char *cpath = env->GetStringUTFChars(path, nullptr);
    if (cpath == nullptr) return 0;

    whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;  // на телефоне CPU надёжнее и предсказуемее по памяти

    whisper_context *ctx = whisper_init_from_file_with_params(cpath, cparams);
    env->ReleaseStringUTFChars(path, cpath);
    if (ctx == nullptr) {
        LOGE("не удалось загрузить модель");
        return 0;
    }

    auto *engine = new Engine();
    engine->ctx = ctx;
    engine->threads = threads > 0 ? threads : 4;
    return reinterpret_cast<jlong>(engine);
}

JNIEXPORT jstring JNICALL
Java_com_genz_keyboard_voiceflow_WhisperNative_transcribe(
        JNIEnv *env, jobject /*thiz*/, jlong handle, jfloatArray pcm, jstring language) {
    auto *engine = reinterpret_cast<Engine *>(handle);
    if (engine == nullptr || engine->ctx == nullptr || pcm == nullptr) {
        return env->NewStringUTF("");
    }

    const jsize n = env->GetArrayLength(pcm);
    if (n <= 0) return env->NewStringUTF("");

    std::vector<float> samples(static_cast<size_t>(n));
    env->GetFloatArrayRegion(pcm, 0, n, samples.data());

    std::string lang = "auto";
    if (language != nullptr) {
        const char *c = env->GetStringUTFChars(language, nullptr);
        if (c != nullptr) {
            if (c[0] != '\0') lang = c;
            env->ReleaseStringUTFChars(language, c);
        }
    }

    engine->abort = false;

    whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_progress = false;
    params.print_realtime = false;
    params.print_special = false;
    params.print_timestamps = false;
    params.translate = false;
    params.n_threads = engine->threads;
    params.language = lang.c_str();
    params.no_context = true;
    params.single_segment = false;
    // отмена: пользователь нажал «Отмена» — распознавание останавливается на ближайшей проверке
    params.abort_callback = abort_callback;
    params.abort_callback_user_data = engine;

    if (whisper_full(engine->ctx, params, samples.data(), static_cast<int>(n)) != 0) {
        LOGE("whisper_full вернул ошибку");
        return env->NewStringUTF("");
    }

    std::string out;
    const int segments = whisper_full_n_segments(engine->ctx);
    for (int i = 0; i < segments; ++i) {
        const char *text = whisper_full_get_segment_text(engine->ctx, i);
        if (text == nullptr) continue;
        if (!out.empty()) out += " ";
        out += text;
    }
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT void JNICALL
Java_com_genz_keyboard_voiceflow_WhisperNative_cancel(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto *engine = reinterpret_cast<Engine *>(handle);
    if (engine == nullptr) return;
    engine->abort = true;
}

JNIEXPORT void JNICALL
Java_com_genz_keyboard_voiceflow_WhisperNative_free(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto *engine = reinterpret_cast<Engine *>(handle);
    if (engine == nullptr) return;
    if (engine->ctx != nullptr) whisper_free(engine->ctx);
    delete engine;
}

}  // extern "C"
