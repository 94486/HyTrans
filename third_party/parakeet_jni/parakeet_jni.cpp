#include <jni.h>

#include <mutex>
#include <string>

extern "C" {
#include "transcribe.h"
}

namespace {

std::mutex g_mutex;
transcribe_session * g_session = nullptr;
std::string g_last_error;

std::string jstring_to_std(JNIEnv * env, jstring value) {
    if (value == nullptr) return std::string();
    const char * chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return std::string();
    std::string out(chars);
    env->ReleaseStringUTFChars(value, chars);
    return out;
}

jstring std_to_jstring(JNIEnv * env, const std::string & value) {
    return env->NewStringUTF(value.c_str());
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_hytrans_app_ParakeetEngine_nativeOpen(JNIEnv * env, jobject /*thiz*/, jstring jpath, jint threads) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_session != nullptr) {
        transcribe_close(g_session);
        g_session = nullptr;
    }
    std::string path = jstring_to_std(env, jpath);
    if (path.empty()) {
        g_last_error = "Parakeet 模型路径为空";
        return std_to_jstring(env, g_last_error);
    }

    transcribe_model_load_params load_params;
    transcribe_model_load_params_init(&load_params);
    load_params.backend = TRANSCRIBE_BACKEND_CPU;

    transcribe_session_params session_params;
    transcribe_session_params_init(&session_params);
    session_params.n_threads = threads > 0 ? static_cast<int>(threads) : 4;

    transcribe_session * session = nullptr;
    transcribe_status st = transcribe_open(path.c_str(), &load_params, &session_params, &session);
    if (st != TRANSCRIBE_OK || session == nullptr) {
        g_last_error = transcribe_status_string(st);
        if (g_last_error.empty()) g_last_error = "加载 Parakeet 模型失败";
        return std_to_jstring(env, g_last_error);
    }
    g_session = session;
    g_last_error.clear();
    return std_to_jstring(env, g_last_error);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_hytrans_app_ParakeetEngine_nativeRun(JNIEnv * env, jobject /*thiz*/, jfloatArray jpcm, jint nsamples, jstring jlanguage) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_session == nullptr) {
        g_last_error = "Parakeet 模型尚未加载";
        return std_to_jstring(env, std::string());
    }
    if (jpcm == nullptr || nsamples <= 0) {
        g_last_error = "音频数据为空";
        return std_to_jstring(env, std::string());
    }

    jfloat * pcm = env->GetFloatArrayElements(jpcm, nullptr);
    if (pcm == nullptr) {
        g_last_error = "读取音频数据失败";
        return std_to_jstring(env, std::string());
    }

    std::string language = jstring_to_std(env, jlanguage);
    transcribe_run_params run_params;
    const transcribe_run_params * run_params_ptr = nullptr;
    if (!language.empty()) {
        transcribe_run_params_init(&run_params);
        run_params.language = language.c_str();
        run_params_ptr = &run_params;
    }

    transcribe_status st = transcribe_run(g_session, pcm, static_cast<int>(nsamples), run_params_ptr);
    env->ReleaseFloatArrayElements(jpcm, pcm, JNI_ABORT);
    if (st != TRANSCRIBE_OK) {
        g_last_error = transcribe_status_string(st);
        if (g_last_error.empty()) g_last_error = "Parakeet 识别失败";
        return std_to_jstring(env, std::string());
    }
    const char * text = transcribe_full_text(g_session);
    g_last_error.clear();
    return std_to_jstring(env, text != nullptr ? std::string(text) : std::string());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_hytrans_app_ParakeetEngine_nativeLastError(JNIEnv * env, jobject /*thiz*/) {
    return std_to_jstring(env, g_last_error);
}

extern "C" JNIEXPORT void JNICALL
Java_com_hytrans_app_ParakeetEngine_nativeClose(JNIEnv * /*env*/, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_session != nullptr) {
        transcribe_close(g_session);
        g_session = nullptr;
    }
}
