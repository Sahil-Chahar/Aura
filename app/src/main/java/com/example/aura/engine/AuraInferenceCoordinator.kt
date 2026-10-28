package com.example.aura.engine

import android.content.ComponentCallbacks2
import android.content.Context
import com.example.aura.data.AuraDatabase
import com.example.aura.data.AuraPreferencesRepository
import com.example.aura.data.ModelSlot
import com.example.aura.engine.llama.LlamaCppChatEngine
import com.example.aura.engine.needle.CactusNeedleEngine
import com.example.aura.tools.ToolExecutionResult
import com.example.aura.tools.ToolRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class StageLatencyBreakdown(
    val sttMs: Long = 0L,
    val needleMs: Long = 0L,
    val executionMs: Long = 0L,
    val llmTokensPerSec: Float = 0f,
    val unifiedFastPathUsed: Boolean = false
)

data class PipelineTurnResult(
    val userTranscript: String,
    val needleResponse: NeedleCompletionResponse,
    val routeEvaluation: RouteEvaluation,
    val executedResults: List<ToolExecutionResult> = emptyList(),
    val latency: StageLatencyBreakdown = StageLatencyBreakdown()
)

/**
 * Shared singleton inference service so the main app, Action Playground, and VoiceInteractionService
 * overlay share loaded models (warm-loaded Needle 3 + Whistle; lazy-loaded GGUF chat model).
 */
class AuraInferenceCoordinator private constructor(context: Context) {

    private val appContext = context.applicationContext
    val database = AuraDatabase.getInstance(appContext)
    val preferences = AuraPreferencesRepository(appContext)
    val toolRegistry = ToolRegistry(appContext, database.noteDao())

    val cactusEngine = CactusNeedleEngine()
    val chatEngine = LlamaCppChatEngine(appContext)

    private val _statusMessage = MutableStateFlow("Ready")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val _lastUndoAction = MutableStateFlow<(suspend () -> String)?>(null)
    val lastUndoAction: StateFlow<(suspend () -> String)?> = _lastUndoAction.asStateFlow()

    /**
     * Warm-loads Needle 3 (.cact) and Whistle (.cact) and initializes tool schemas.
     * Called from VoiceInteractionService.onReady() and app startup.
     */
    suspend fun warmStartCompactModels() {
        val prefs = preferences.getSnapshot()
        val actionModel = database.modelDao().getDefaultModelForSlot(ModelSlot.ACTION.name)
        val speechModel = database.modelDao().getDefaultModelForSlot(ModelSlot.SPEECH.name)

        if (actionModel != null && File(actionModel.filePath).exists()) {
            cactusEngine.loadActionModel(actionModel.filePath)
        }
        if (speechModel != null && File(speechModel.filePath).exists()) {
            cactusEngine.loadSpeechModel(speechModel.filePath)
        }

        val toolsJson = toolRegistry.buildToolsJson(prefs.disabledTools)
        val indexFile = File(appContext.filesDir, "needle_tools.idx").absolutePath
        cactusEngine.initializeTools(
            systemFacts = CactusNeedleEngine.buildDefaultSystemFacts(),
            toolsJson = toolsJson,
            toolIndexPath = indexFile
        )
    }

    suspend fun refreshToolSchemas() {
        val prefs = preferences.getSnapshot()
        val toolsJson = toolRegistry.buildToolsJson(prefs.disabledTools)
        val indexFile = File(appContext.filesDir, "needle_tools.idx").absolutePath
        cactusEngine.initializeTools(
            systemFacts = CactusNeedleEngine.buildDefaultSystemFacts(),
            toolsJson = toolsJson,
            toolIndexPath = indexFile
        )
    }

    /**
     * Lazy-loads the default GGUF Chat model only when needed.
     */
    suspend fun ensureChatModelLoaded(): Result<GgufHeaderInfo> {
        val prefs = preferences.getSnapshot()
        val defaultChat = database.modelDao().getDefaultModelForSlot(ModelSlot.CHAT.name)
            ?: database.modelDao().getInstalledModelsSnapshot().firstOrNull { it.slot == ModelSlot.CHAT.name }
            ?: return Result.failure(IllegalStateException("No GGUF chat model installed"))

        return chatEngine.loadModel(defaultChat.filePath, prefs.llmSettings)
    }

    /**
     * Unloads the heavy GGUF model on memory pressure or idle while keeping tiny Needle + Whistle warm.
     */
    suspend fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        ) {
            chatEngine.unload()
        }
    }

    /**
     * Evaluates a spoken audio buffer (16 kHz mono float PCM) through Whistle + Needle 3 -> ConfidenceRouter.
     */
    suspend fun evaluateAudioInput(
        pcm16kMonoFloat: FloatArray,
        fallbackTranscriptOverride: String? = null
    ): PipelineTurnResult {
        val prefs = preferences.getSnapshot()
        refreshToolSchemas()

        val unifiedAvailable = cactusEngine.isActionLoaded && cactusEngine.isSpeechLoaded &&
            fallbackTranscriptOverride.isNullOrBlank()

        val sttStart = System.nanoTime()
        val needleResp: NeedleCompletionResponse
        val transcript: String
        val sttMs: Long
        val needleMs: Long

        if (unifiedAvailable) {
            // Fast path: needle_complete takes the audio clip directly and returns transcript + tool calls in ONE call!
            val resp = cactusEngine.completeAudioUnified(pcm16kMonoFloat, maxNewTokens = 192)
            transcript = resp.audioTranscript?.trim().orEmpty()
            sttMs = resp.audioTtftMs.toLong().coerceAtLeast(1L)
            needleMs = (resp.latencyMs - sttMs).coerceAtLeast(1L)
            needleResp = resp
        } else {
            val sttResult = if (!fallbackTranscriptOverride.isNullOrBlank()) {
                TranscriptionResult(text = fallbackTranscriptOverride, latencyMs = 1L)
            } else {
                cactusEngine.transcribe(pcm16kMonoFloat)
            }
            sttMs = ((System.nanoTime() - sttStart) / 1_000_000L).coerceAtLeast(1L)
            transcript = sttResult.text.trim()
            val needleStart = System.nanoTime()
            needleResp = if (transcript.isNotBlank()) {
                cactusEngine.completeText(transcript, maxNewTokens = 192)
            } else {
                NeedleCompletionResponse(
                    type = "call",
                    success = true,
                    functionCalls = emptyList(),
                    confidence = 0f
                )
            }
            needleMs = ((System.nanoTime() - needleStart) / 1_000_000L).coerceAtLeast(1L)
        }

        return routeAndOptionallyExecute(
            transcript = transcript,
            needleResp = needleResp,
            sttMs = sttMs,
            needleMs = needleMs,
            unifiedFastPath = unifiedAvailable,
            highThreshold = prefs.highConfidenceThreshold,
            confirmThreshold = prefs.confirmConfidenceThreshold
        )
    }

    /**
     * Evaluates a typed text prompt through Needle 3 -> ConfidenceRouter.
     */
    suspend fun evaluateTextInput(userText: String): PipelineTurnResult {
        val prefs = preferences.getSnapshot()
        refreshToolSchemas()
        val needleStart = System.nanoTime()
        val needleResp = cactusEngine.completeText(userText, maxNewTokens = 192)
        val needleMs = ((System.nanoTime() - needleStart) / 1_000_000L).coerceAtLeast(1L)

        return routeAndOptionallyExecute(
            transcript = userText,
            needleResp = needleResp,
            sttMs = 0L,
            needleMs = needleMs,
            unifiedFastPath = false,
            highThreshold = prefs.highConfidenceThreshold,
            confirmThreshold = prefs.confirmConfidenceThreshold
        )
    }

    private suspend fun routeAndOptionallyExecute(
        transcript: String,
        needleResp: NeedleCompletionResponse,
        sttMs: Long,
        needleMs: Long,
        unifiedFastPath: Boolean,
        highThreshold: Float,
        confirmThreshold: Float
    ): PipelineTurnResult {
        val route = ConfidenceRouter.evaluate(
            response = needleResp,
            highConfidenceThreshold = highThreshold,
            confirmConfidenceThreshold = confirmThreshold,
            isHighRiskTool = { toolRegistry.isHighRisk(it) }
        )

        val executed = mutableListOf<ToolExecutionResult>()
        var execMs = 0L

        if (route.decision == RouteDecisionType.ACT && route.allCalls.isNotEmpty()) {
            val execStart = System.nanoTime()
            for (call in route.allCalls) {
                val res = toolRegistry.executeTool(call.name, call.arguments)
                if (res.canUndo && res.undoAction != null) {
                    _lastUndoAction.value = res.undoAction
                }
                executed.add(res)
            }
            execMs = ((System.nanoTime() - execStart) / 1_000_000L).coerceAtLeast(1L)
        }

        return PipelineTurnResult(
            userTranscript = transcript,
            needleResponse = needleResp,
            routeEvaluation = route,
            executedResults = executed,
            latency = StageLatencyBreakdown(
                sttMs = sttMs,
                needleMs = needleMs,
                executionMs = execMs,
                unifiedFastPathUsed = unifiedFastPath
            )
        )
    }

    suspend fun executeConfirmedCalls(calls: List<NeedleFunctionCall>): List<ToolExecutionResult> {
        val results = mutableListOf<ToolExecutionResult>()
        for (call in calls) {
            val res = toolRegistry.executeTool(call.name, call.arguments)
            if (res.canUndo && res.undoAction != null) {
                _lastUndoAction.value = res.undoAction
            }
            results.add(res)
        }
        return results
    }

    suspend fun undoLastAction(): String? {
        val action = _lastUndoAction.value ?: return null
        _lastUndoAction.value = null
        return action.invoke()
    }

    fun streamChatFallback(
        history: List<Pair<String, String>>,
        userPrompt: String,
        settings: com.example.aura.data.LlmSettings
    ): Flow<ChatStreamChunk> {
        return chatEngine.streamCompletion(history, userPrompt, settings)
    }

    companion object {
        @Volatile
        private var INSTANCE: AuraInferenceCoordinator? = null

        fun getInstance(context: Context): AuraInferenceCoordinator {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AuraInferenceCoordinator(context).also { INSTANCE = it }
            }
        }
    }
}
