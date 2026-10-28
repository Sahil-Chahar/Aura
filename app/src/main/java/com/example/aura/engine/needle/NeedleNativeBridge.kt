package com.example.aura.engine.needle

import android.util.Log

/**
 * JNI wrapper for libaura_needle.so (linking prebuilt android-arm64/libneedle.a + needle.h).
 */
object NeedleNativeBridge {
    private const val TAG = "NeedleNativeBridge"

    const val NEEDLE_TEXT_MASK = 1
    const val NEEDLE_SPEECH_MASK = 2

    val isNativeAvailable: Boolean = try {
        System.loadLibrary("aura_needle")
        true
    } catch (t: Throwable) {
        Log.w(TAG, "libaura_needle.so not loaded in current runtime (${t.message}); using JVM engine path")
        false
    }

    external fun nativeLoadModelFromFile(filePath: String, isSpeechSlot: Boolean): Int
    external fun nativeLoadedModelsMask(): Int
    external fun nativeLastError(): String
    external fun nativeInit(systemPrompt: String, toolsJson: String, toolIndexPath: String?): Int
    external fun nativeSetAudio(language: String?, keywords: String?, wordTimestamps: Boolean)
    external fun nativeReset()
    external fun nativeCompleteText(inputText: String, maxNewTokens: Int): String
    external fun nativeCompleteAudio(pcmSamples: FloatArray, maxNewTokens: Int): String
    external fun nativeTranscribe(
        pcmSamples: FloatArray,
        language: String?,
        keywords: String?,
        wordTimestamps: Boolean
    ): String
    external fun nativeStreamTranscribeProcess(
        pcmSamples: FloatArray,
        language: String?,
        keywords: String?
    ): String
    external fun nativeStreamTranscribeStop(): String
    external fun nativeEmbedText(text: String): FloatArray
    external fun nativeUnloadAll()
}
