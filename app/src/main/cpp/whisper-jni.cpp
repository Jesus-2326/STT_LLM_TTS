#include <jni.h>
#include <string>
#include <android/log.h>
#include "whisper.h"

#define LOG_TAG "WhisperJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// Expands to the correct JNI symbol name for a static method declared with
// @JvmStatic in the companion object of WhisperLocalSttEngine.
// Static JNI methods receive (JNIEnv*, jclass, ...) instead of (JNIEnv*, jobject, ...).
#define JNI_METHOD(name) \
    Java_com_example_procesadorvozcomparation_data_engines_stt_WhisperLocalSttEngine_##name

extern "C" {

// ── 1. initContext ─────────────────────────────────────────────────────────────
// Loads the whisper model from the given file-system path and returns an opaque
// pointer to the whisper_context cast to jlong. Returns 0 on failure.
JNIEXPORT jlong JNICALL
JNI_METHOD(initContext)(JNIEnv* env, jclass /* clazz */, jstring modelPathJ) {
    const char* modelPath = env->GetStringUTFChars(modelPathJ, nullptr);

    whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu    = false; // CPU-only build: no GPU backend on Android
    cparams.flash_attn = false;

    LOGI("Loading whisper model from: %s", modelPath);
    whisper_context* ctx = whisper_init_from_file_with_params(modelPath, cparams);

    env->ReleaseStringUTFChars(modelPathJ, modelPath);

    if (ctx == nullptr) {
        LOGE("whisper_init_from_file_with_params returned null — check model path/format");
        return 0L;
    }

    LOGI("Whisper context initialised: %p", ctx);
    return reinterpret_cast<jlong>(ctx);
}

// ── 2. transcribe ─────────────────────────────────────────────────────────────
// Runs full inference on the provided Float32 PCM samples ([-1.0, 1.0] range,
// 16 kHz mono) and returns the concatenated transcript as a jstring.
JNIEXPORT jstring JNICALL
JNI_METHOD(transcribe)(JNIEnv* env, jclass /* clazz */, jlong ctxPtr, jfloatArray audioDataJ) {
    if (ctxPtr == 0L) {
        LOGE("transcribe() called with null context pointer");
        return env->NewStringUTF("");
    }

    auto* ctx = reinterpret_cast<whisper_context*>(ctxPtr);

    // Pin the float array in native memory for the duration of the call.
    jsize    nSamples = env->GetArrayLength(audioDataJ);
    jfloat*  samples  = env->GetFloatArrayElements(audioDataJ, nullptr);

    // Build inference parameters.
    whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.language        = "es";   // target language
    params.n_threads       = 4;      // 4 threads is a good default for Android
    params.no_context      = true;   // don't carry state across calls
    params.print_progress  = false;  // suppress per-step progress to logcat
    params.print_realtime  = false;  // suppress inline token printing
    params.print_timestamps = false;
    params.print_special   = false;

    LOGI("Running whisper_full on %d samples (~%.1f s)", (int)nSamples, (float)nSamples / 16000.0f);
    int rc = whisper_full(ctx, params, samples, (int)nSamples);

    // Release the Java array — JNI_ABORT because we only read, never wrote.
    env->ReleaseFloatArrayElements(audioDataJ, samples, JNI_ABORT);

    if (rc != 0) {
        LOGE("whisper_full failed with return code %d", rc);
        return env->NewStringUTF("");
    }

    // Concatenate all output segments into a single string.
    std::string result;
    const int nSegments = whisper_full_n_segments(ctx);
    for (int i = 0; i < nSegments; ++i) {
        const char* segText = whisper_full_get_segment_text(ctx, i);
        if (segText != nullptr) {
            result += segText;
        }
    }

    LOGI("Transcription complete (%d segment(s)): %s", nSegments, result.c_str());
    return env->NewStringUTF(result.c_str());
}

// ── 3. freeContext ─────────────────────────────────────────────────────────────
// Releases all native memory held by the whisper_context.
// Must be called exactly once after each successful initContext().
JNIEXPORT void JNICALL
JNI_METHOD(freeContext)(JNIEnv* /* env */, jclass /* clazz */, jlong ctxPtr) {
    if (ctxPtr == 0L) return;
    auto* ctx = reinterpret_cast<whisper_context*>(ctxPtr);
    whisper_free(ctx);
    LOGI("Whisper context freed: %p", ctx);
}

} // extern "C"
