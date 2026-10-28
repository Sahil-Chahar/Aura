package com.example.aura.engine

import com.example.aura.data.LlmSettings
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

data class NeedleFunctionCall(
    val name: String,
    val arguments: Map<String, Any?>,
    val rawArgumentsJson: String
)

data class WordTimestamp(
    val word: String,
    val startSec: Float,
    val endSec: Float,
    val probability: Float
)

data class TranscriptionResult(
    val text: String,
    val language: String = "en",
    val ttftMs: Float = 0f,
    val decodeTps: Float = 0f,
    val words: List<WordTimestamp> = emptyList(),
    val latencyMs: Long = 0L,
    val rawJson: String = "{}"
)

data class NeedleCompletionResponse(
    val type: String, // "call", "respond", "error"
    val success: Boolean,
    val functionCalls: List<NeedleFunctionCall>,
    val suppressedCalls: List<NeedleFunctionCall> = emptyList(),
    val ungroundedFields: List<String> = emptyList(),
    val reasoning: String = "",
    val confidence: Float? = null,
    val prefillTps: Float = 0f,
    val decodeTps: Float = 0f,
    // Present when unified Whistle + Needle fast-path runs in a single needle_complete(pcm) call:
    val audioTranscript: String? = null,
    val audioLanguage: String? = null,
    val audioTtftMs: Float = 0f,
    val audioDecodeTps: Float = 0f,
    val latencyMs: Long = 0L,
    val rawJson: String = "{}",
    val error: String? = null
)

data class GgufHeaderInfo(
    val valid: Boolean,
    val version: Int = 3,
    val architecture: String = "llama",
    val modelName: String = "Local GGUF",
    val contextLength: Int = 4096,
    val embeddingLength: Int = 2048,
    val blockCount: Int = 24,
    val headCount: Int = 16,
    val quantization: String = "Q4_K_M",
    val vocabSize: Long = 32000L,
    val tensorCount: Long = 0L,
    val sizeBytes: Long = 0L,
    val chatTemplate: String = "",
    val error: String? = null
)

data class ChatStreamChunk(
    val token: String,
    val isDone: Boolean = false,
    val tokensGenerated: Int = 0,
    val tokensPerSecond: Float = 0f,
    val kvCacheReused: Int = 0,
    val error: String? = null
)

/**
 * SPEECH slot interface (default: Whistle .cact; swappable with Whisper GGML later).
 */
interface SttEngine {
    val isLoaded: Boolean
    val activeModelPath: String?
    suspend fun loadModel(filePath: String): Result<Unit>
    suspend fun transcribe(
        pcm16kMonoFloat: FloatArray,
        language: String? = null,
        keywords: String? = null,
        wordTimestamps: Boolean = false
    ): TranscriptionResult
    suspend fun unload()
}

/**
 * ACTION slot interface (default: Needle 3 .cact).
 * Supports text-to-tools, unified audio-to-tools fast path (when Whistle is loaded in the same engine),
 * and local text embeddings.
 */
interface ActionEngine {
    val isLoaded: Boolean
    val activeModelPath: String?
    suspend fun loadModel(filePath: String): Result<Unit>
    suspend fun initializeTools(systemFacts: String, toolsJson: String, toolIndexPath: String? = null): Result<Int>
    suspend fun completeText(
        userText: String,
        maxNewTokens: Int = 192
    ): NeedleCompletionResponse
    suspend fun completeAudioUnified(
        pcm16kMonoFloat: FloatArray,
        maxNewTokens: Int = 192
    ): NeedleCompletionResponse
    suspend fun embedText(text: String): FloatArray
    suspend fun resetConversation()
    suspend fun unload()
}

/**
 * CHAT slot interface (any GGUF model from Hugging Face via llama.cpp JNI).
 */
interface ChatEngine {
    val isLoaded: Boolean
    val activeModelPath: String?
    val loadedHeaderInfo: GgufHeaderInfo?
    suspend fun inspectGgufHeader(filePath: String): GgufHeaderInfo
    suspend fun loadModel(filePath: String, settings: LlmSettings): Result<GgufHeaderInfo>
    fun streamCompletion(
        conversationHistory: List<Pair<String, String>>,
        userPrompt: String,
        settings: LlmSettings
    ): Flow<ChatStreamChunk>
    fun cancelGeneration()
    suspend fun clearKvCache()
    suspend fun unload()
}
