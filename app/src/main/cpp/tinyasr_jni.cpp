// JNI-мост к TinyASR (Rust, C API). Собирается только когда в дереве есть libtinyasr.a:
// см. CMakeLists.txt. Все функции принимают 0/NULL и в этом случае ничего не делают —
// поэтому ошибка загрузки модели не роняет клавиатуру.
#include <jni.h>
#include <cstring>
#include <string>
#include <vector>

#include "tinyasr.h"

namespace {

void setErr(JNIEnv *env, jobjectArray out, const char *msg) {
    if (out == nullptr) return;
    jstring s = env->NewStringUTF(msg != nullptr ? msg : "unknown error");
    env->SetObjectArrayElement(out, 0, s);
    env->DeleteLocalRef(s);
}

std::string fromJava(JNIEnv *env, jstring s) {
    if (s == nullptr) return std::string();
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out = c != nullptr ? c : "";
    if (c != nullptr) env->ReleaseStringUTFChars(s, c);
    return out;
}

}  // namespace

extern "C" {

JNIEXPORT jint JNICALL
Java_com_genz_keyboard_voiceflow_tinyasr_TinyAsrNative_nativeVersion(JNIEnv *, jobject) {
    return static_cast<jint>(tinyasr_version());
}

// Загружает модель и VAD. Возвращает указатель или 0; причина — в errOut[0].
JNIEXPORT jlong JNICALL
Java_com_genz_keyboard_voiceflow_tinyasr_TinyAsrNative_nativeLoad(
    JNIEnv *env, jobject, jstring asrPath, jstring vadPath, jint threads, jobjectArray errOut) {
    const std::string asr = fromJava(env, asrPath);
    const std::string vad = fromJava(env, vadPath);
    char err[512] = {0};
    tinyasr_models *m = tinyasr_load_file(asr.c_str(), vad.c_str(), err, sizeof err);
    if (m == nullptr) {
        setErr(env, errOut, err);
        return 0;
    }
    tinyasr_set_threads(m, threads > 0 ? static_cast<uint32_t>(threads) : 1u);
    return reinterpret_cast<jlong>(m);
}

JNIEXPORT void JNICALL
Java_com_genz_keyboard_voiceflow_tinyasr_TinyAsrNative_nativeFree(JNIEnv *, jobject, jlong models) {
    if (models == 0) return;
    tinyasr_free(reinterpret_cast<tinyasr_models *>(models));
}

// Языки, которые называет сам файл модели ("en", "hi", "uz-Cyrl", ...).
JNIEXPORT jobjectArray JNICALL
Java_com_genz_keyboard_voiceflow_tinyasr_TinyAsrNative_nativeLanguages(JNIEnv *env, jobject, jlong models) {
    auto *m = reinterpret_cast<tinyasr_models *>(models);
    const uint32_t n = tinyasr_lang_count(m);
    jclass strClass = env->FindClass("java/lang/String");
    jobjectArray out = env->NewObjectArray(static_cast<jsize>(n), strClass, nullptr);
    for (uint32_t i = 0; i < n; i++) {
        const char *code = tinyasr_lang(m, i);
        if (code == nullptr) continue;
        jstring s = env->NewStringUTF(code);
        env->SetObjectArrayElement(out, static_cast<jsize>(i), s);
        env->DeleteLocalRef(s);
    }
    return out;
}

JNIEXPORT jlong JNICALL
Java_com_genz_keyboard_voiceflow_tinyasr_TinyAsrNative_nativeSessionNew(
    JNIEnv *env, jobject, jlong models, jstring lang, jint beam, jobjectArray errOut) {
    auto *m = reinterpret_cast<tinyasr_models *>(models);
    const std::string code = fromJava(env, lang);
    char err[512] = {0};
    tinyasr_session *s = tinyasr_session_new(
        m, code.c_str(), nullptr, beam > 0 ? static_cast<uint32_t>(beam) : 0u, 0, err, sizeof err);
    if (s == nullptr) {
        setErr(env, errOut, err);
        return 0;
    }
    return reinterpret_cast<jlong>(s);
}

// Куски аудио (16 кГц моно float) — возвращает JSON-массив событий или NULL.
JNIEXPORT jstring JNICALL
Java_com_genz_keyboard_voiceflow_tinyasr_TinyAsrNative_nativeSessionPush(
    JNIEnv *env, jobject, jlong session, jfloatArray pcm, jint count) {
    auto *s = reinterpret_cast<tinyasr_session *>(session);
    if (s == nullptr || pcm == nullptr || count <= 0) return nullptr;
    jfloat *data = env->GetFloatArrayElements(pcm, nullptr);
    if (data == nullptr) return nullptr;
    const char *events = tinyasr_session_push(s, data, static_cast<size_t>(count));
    jstring out = events != nullptr ? env->NewStringUTF(events) : nullptr;
    env->ReleaseFloatArrayElements(pcm, data, JNI_ABORT);
    return out;
}

JNIEXPORT jstring JNICALL
Java_com_genz_keyboard_voiceflow_tinyasr_TinyAsrNative_nativeSessionFinish(JNIEnv *env, jobject, jlong session) {
    auto *s = reinterpret_cast<tinyasr_session *>(session);
    if (s == nullptr) return nullptr;
    const char *events = tinyasr_session_finish(s);
    return events != nullptr ? env->NewStringUTF(events) : nullptr;
}

JNIEXPORT void JNICALL
Java_com_genz_keyboard_voiceflow_tinyasr_TinyAsrNative_nativeSessionFree(JNIEnv *, jobject, jlong session) {
    if (session == 0) return;
    tinyasr_session_free(reinterpret_cast<tinyasr_session *>(session));
}

}  // extern "C"
