#include <jni.h>
#include <android/log.h>
#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "needle.h"

#define LOG_TAG "AuraNeedleJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

struct MappedCact {
    void* data = nullptr;
    size_t size = 0;
    std::string path;

    void release() {
        if (data != nullptr && data != MAP_FAILED && size > 0) {
            munmap(data, size);
        }
        data = nullptr;
        size = 0;
        path.clear();
    }
};

std::mutex g_needle_mutex;
MappedCact g_text_model_map;
MappedCact g_speech_model_map;

constexpr int kDefaultOutCapacity = 262144; // 256 KB JSON output buffer

std::string safeLastError() {
    const char* err = needle_last_error();
    return err != nullptr ? std::string(err) : std::string("Unknown needle runtime error");
}

} // namespace

extern "C" {

JNIEXPORT jint JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeLoadModelFromFile(
        JNIEnv* env,
        jobject /* thiz */,
        jstring filePath,
        jboolean isSpeechSlot) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    if (filePath == nullptr) {
        return -1;
    }
    const char* pathChars = env->GetStringUTFChars(filePath, nullptr);
    std::string path(pathChars ? pathChars : "");
    env->ReleaseStringUTFChars(filePath, pathChars);

    int fd = open(path.c_str(), O_RDONLY);
    if (fd < 0) {
        LOGE("Failed to open .cact file: %s", path.c_str());
        return -2;
    }

    struct stat st {};
    if (fstat(fd, &st) < 0 || st.st_size <= 0) {
        close(fd);
        LOGE("Invalid .cact file size: %s", path.c_str());
        return -3;
    }

    size_t fileSize = static_cast<size_t>(st.st_size);
    void* mapped = mmap(nullptr, fileSize, PROT_READ, MAP_PRIVATE, fd, 0);
    close(fd);

    if (mapped == MAP_FAILED || mapped == nullptr) {
        LOGE("mmap failed for .cact file: %s", path.c_str());
        return -4;
    }

    int rc = needle_load(
            reinterpret_cast<const unsigned char*>(mapped),
            static_cast<unsigned long long>(fileSize));
    if (rc < 0) {
        LOGE("needle_load failed (%d): %s", rc, safeLastError().c_str());
        munmap(mapped, fileSize);
        return rc;
    }

    MappedCact& slot = isSpeechSlot ? g_speech_model_map : g_text_model_map;
    slot.release();
    slot.data = mapped;
    slot.size = fileSize;
    slot.path = path;

    LOGI("Loaded .cact (%s, %zu bytes). Active mask=%d",
         path.c_str(), fileSize, needle_models());
    return needle_models();
}

JNIEXPORT jint JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeLoadedModelsMask(
        JNIEnv* /* env */,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    return needle_models();
}

JNIEXPORT jstring JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeLastError(
        JNIEnv* env,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    std::string err = safeLastError();
    return env->NewStringUTF(err.c_str());
}

JNIEXPORT jint JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeInit(
        JNIEnv* env,
        jobject /* thiz */,
        jstring systemPrompt,
        jstring toolsJson,
        jstring toolIndexPath) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);

    const char* sysChars = systemPrompt != nullptr ? env->GetStringUTFChars(systemPrompt, nullptr) : "";
    const char* toolsChars = toolsJson != nullptr ? env->GetStringUTFChars(toolsJson, nullptr) : "[]";
    const char* indexChars = toolIndexPath != nullptr ? env->GetStringUTFChars(toolIndexPath, nullptr) : nullptr;

    int prefixTokens = needle_init(sysChars, toolsChars, indexChars);
    if (prefixTokens < 0) {
        LOGE("needle_init failed (%d): %s", prefixTokens, safeLastError().c_str());
    }

    if (systemPrompt != nullptr) env->ReleaseStringUTFChars(systemPrompt, sysChars);
    if (toolsJson != nullptr) env->ReleaseStringUTFChars(toolsJson, toolsChars);
    if (toolIndexPath != nullptr && indexChars != nullptr) {
        env->ReleaseStringUTFChars(toolIndexPath, indexChars);
    }
    return prefixTokens;
}

JNIEXPORT void JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeSetAudio(
        JNIEnv* env,
        jobject /* thiz */,
        jstring language,
        jstring keywords,
        jboolean wordTimestamps) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    const char* langChars = language != nullptr ? env->GetStringUTFChars(language, nullptr) : nullptr;
    const char* kwChars = keywords != nullptr ? env->GetStringUTFChars(keywords, nullptr) : nullptr;

    needle_set_audio(langChars, kwChars, wordTimestamps ? 1 : 0);

    if (language != nullptr && langChars != nullptr) env->ReleaseStringUTFChars(language, langChars);
    if (keywords != nullptr && kwChars != nullptr) env->ReleaseStringUTFChars(keywords, kwChars);
}

JNIEXPORT void JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeReset(
        JNIEnv* /* env */,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    needle_reset();
}

JNIEXPORT jstring JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeCompleteText(
        JNIEnv* env,
        jobject /* thiz */,
        jstring inputText,
        jint maxNewTokens) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    if (inputText == nullptr) {
        return env->NewStringUTF("{\"type\":\"error\",\"success\":false,\"error\":\"null input\"}");
    }

    const char* inputChars = env->GetStringUTFChars(inputText, nullptr);
    std::vector<char> outBuf(kDefaultOutCapacity, 0);

    int rc = needle_complete(
            inputChars,
            nullptr,
            0,
            static_cast<int>(maxNewTokens),
            outBuf.data(),
            static_cast<int>(outBuf.size()));

    env->ReleaseStringUTFChars(inputText, inputChars);

    if (rc < 0) {
        std::string err = safeLastError();
        LOGE("needle_complete(text) failed (%d): %s", rc, err.c_str());
        std::string errJson = "{\"type\":\"error\",\"success\":false,\"error_code\":" +
                              std::to_string(rc) + ",\"error\":\"" + err + "\"}";
        return env->NewStringUTF(errJson.c_str());
    }

    return env->NewStringUTF(outBuf.data());
}

JNIEXPORT jstring JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeCompleteAudio(
        JNIEnv* env,
        jobject /* thiz */,
        jfloatArray pcmSamples,
        jint maxNewTokens) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    if (pcmSamples == nullptr) {
        return env->NewStringUTF("{\"type\":\"error\",\"success\":false,\"error\":\"null pcm\"}");
    }

    jsize numSamples = env->GetArrayLength(pcmSamples);
    jfloat* pcmPtr = env->GetFloatArrayElements(pcmSamples, nullptr);
    std::vector<char> outBuf(kDefaultOutCapacity, 0);

    int rc = needle_complete(
            nullptr,
            pcmPtr,
            static_cast<int>(numSamples),
            static_cast<int>(maxNewTokens),
            outBuf.data(),
            static_cast<int>(outBuf.size()));

    env->ReleaseFloatArrayElements(pcmSamples, pcmPtr, JNI_ABORT);

    if (rc < 0) {
        std::string err = safeLastError();
        LOGE("needle_complete(audio) failed (%d): %s", rc, err.c_str());
        std::string errJson = "{\"type\":\"error\",\"success\":false,\"error_code\":" +
                              std::to_string(rc) + ",\"error\":\"" + err + "\"}";
        return env->NewStringUTF(errJson.c_str());
    }

    return env->NewStringUTF(outBuf.data());
}

JNIEXPORT jstring JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeTranscribe(
        JNIEnv* env,
        jobject /* thiz */,
        jfloatArray pcmSamples,
        jstring language,
        jstring keywords,
        jboolean wordTimestamps) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    if (pcmSamples == nullptr) {
        return env->NewStringUTF("{\"text\":\"\",\"error\":\"null pcm\"}");
    }

    jsize numSamples = env->GetArrayLength(pcmSamples);
    jfloat* pcmPtr = env->GetFloatArrayElements(pcmSamples, nullptr);
    const char* langChars = language != nullptr ? env->GetStringUTFChars(language, nullptr) : nullptr;
    const char* kwChars = keywords != nullptr ? env->GetStringUTFChars(keywords, nullptr) : nullptr;

    std::vector<char> outBuf(kDefaultOutCapacity, 0);
    int rc = needle_transcribe(
            pcmPtr,
            static_cast<int>(numSamples),
            langChars,
            kwChars,
            wordTimestamps ? 1 : 0,
            outBuf.data(),
            static_cast<int>(outBuf.size()));

    if (language != nullptr && langChars != nullptr) env->ReleaseStringUTFChars(language, langChars);
    if (keywords != nullptr && kwChars != nullptr) env->ReleaseStringUTFChars(keywords, kwChars);
    env->ReleaseFloatArrayElements(pcmSamples, pcmPtr, JNI_ABORT);

    if (rc < 0) {
        std::string err = safeLastError();
        LOGE("needle_transcribe failed (%d): %s", rc, err.c_str());
        std::string errJson = "{\"text\":\"\",\"error\":\"" + err + "\"}";
        return env->NewStringUTF(errJson.c_str());
    }

    return env->NewStringUTF(outBuf.data());
}

JNIEXPORT jstring JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeStreamTranscribeProcess(
        JNIEnv* env,
        jobject /* thiz */,
        jfloatArray pcmSamples,
        jstring language,
        jstring keywords) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    if (pcmSamples == nullptr) {
        return env->NewStringUTF("{\"text\":\"\",\"pending\":\"\"}");
    }

    jsize numSamples = env->GetArrayLength(pcmSamples);
    jfloat* pcmPtr = env->GetFloatArrayElements(pcmSamples, nullptr);
    const char* langChars = language != nullptr ? env->GetStringUTFChars(language, nullptr) : nullptr;
    const char* kwChars = keywords != nullptr ? env->GetStringUTFChars(keywords, nullptr) : nullptr;

    std::vector<char> outBuf(kDefaultOutCapacity, 0);
    int rc = needle_stream_transcribe_process(
            pcmPtr,
            static_cast<int>(numSamples),
            langChars,
            kwChars,
            outBuf.data(),
            static_cast<int>(outBuf.size()));

    if (language != nullptr && langChars != nullptr) env->ReleaseStringUTFChars(language, langChars);
    if (keywords != nullptr && kwChars != nullptr) env->ReleaseStringUTFChars(keywords, kwChars);
    env->ReleaseFloatArrayElements(pcmSamples, pcmPtr, JNI_ABORT);

    if (rc < 0) {
        std::string err = safeLastError();
        std::string errJson = "{\"text\":\"\",\"pending\":\"\",\"error\":\"" + err + "\"}";
        return env->NewStringUTF(errJson.c_str());
    }

    return env->NewStringUTF(outBuf.data());
}

JNIEXPORT jstring JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeStreamTranscribeStop(
        JNIEnv* env,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    std::vector<char> outBuf(kDefaultOutCapacity, 0);
    int rc = needle_stream_transcribe_stop(outBuf.data(), static_cast<int>(outBuf.size()));
    if (rc < 0) {
        return env->NewStringUTF("{\"text\":\"\"}");
    }
    return env->NewStringUTF(outBuf.data());
}

JNIEXPORT jfloatArray JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeEmbedText(
        JNIEnv* env,
        jobject /* thiz */,
        jstring text) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    if (text == nullptr) {
        return env->NewFloatArray(0);
    }
    const char* textChars = env->GetStringUTFChars(text, nullptr);
    int dim = needle_embed(textChars, nullptr, 0, nullptr, 0);
    if (dim <= 0) {
        env->ReleaseStringUTFChars(text, textChars);
        return env->NewFloatArray(0);
    }
    std::vector<float> vec(dim, 0.0f);
    int written = needle_embed(textChars, nullptr, 0, vec.data(), dim);
    env->ReleaseStringUTFChars(text, textChars);
    if (written <= 0) {
        return env->NewFloatArray(0);
    }
    jfloatArray result = env->NewFloatArray(written);
    env->SetFloatArrayRegion(result, 0, written, vec.data());
    return result;
}

JNIEXPORT void JNICALL
Java_com_example_aura_engine_needle_NeedleNativeBridge_nativeUnloadAll(
        JNIEnv* /* env */,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_needle_mutex);
    needle_reset();
    g_text_model_map.release();
    g_speech_model_map.release();
}

} // extern "C"
