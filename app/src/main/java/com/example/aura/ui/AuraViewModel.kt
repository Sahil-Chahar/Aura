package com.example.aura.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.aura.assistant.AssistantRoleHelper
import com.example.aura.data.AssistantPreferences
import com.example.aura.data.ConversationEntity
import com.example.aura.data.DownloadTaskEntity
import com.example.aura.data.InstalledModelEntity
import com.example.aura.data.LlmSettings
import com.example.aura.data.MessageEntity
import com.example.aura.data.ModelSlot
import com.example.aura.data.NoteEntity
import com.example.aura.engine.AuraInferenceCoordinator
import com.example.aura.engine.PipelineTurnResult
import com.example.aura.engine.RouteDecisionType
import com.example.aura.hub.CuratedRecommendedModel
import com.example.aura.hub.DeviceMemoryProfile
import com.example.aura.hub.GatedRepoException
import com.example.aura.hub.HubModelFile
import com.example.aura.hub.HubRepoSummary
import com.example.aura.hub.HuggingFaceAuthManager
import com.example.aura.hub.HuggingFaceHubApi
import com.example.aura.hub.ModelDownloadManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject

data class PlaygroundDiagnosticState(
    val inputQuery: String = "",
    val transcript: String = "",
    val rawNeedleJson: String = "",
    val confidence: Float? = null,
    val routeDecision: String = "IDLE",
    val routeReason: String = "",
    val executedSummary: String? = null,
    val sttLatencyMs: Long = 0L,
    val needleLatencyMs: Long = 0L,
    val executionLatencyMs: Long = 0L,
    val llmTokensPerSec: Float = 0f,
    val isRunning: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class AuraViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val coordinator = AuraInferenceCoordinator.getInstance(appContext)
    private val database = coordinator.database
    val preferencesRepo = coordinator.preferences
    val hubApi = HuggingFaceHubApi(appContext, preferencesRepo)
    val authManager = HuggingFaceAuthManager(appContext, preferencesRepo)
    val downloadManager = ModelDownloadManager(appContext)

    val preferences: StateFlow<AssistantPreferences> = preferencesRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AssistantPreferences())

    val installedModels: StateFlow<List<InstalledModelEntity>> = database.modelDao()
        .observeInstalledModels()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadTasks: StateFlow<List<DownloadTaskEntity>> = database.modelDao()
        .observeDownloadTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notes: StateFlow<List<NoteEntity>> = database.noteDao()
        .observeNotes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _drawerSearchQuery = MutableStateFlow("")
    val drawerSearchQuery: StateFlow<String> = _drawerSearchQuery.asStateFlow()

    val conversations: StateFlow<List<ConversationEntity>> = _drawerSearchQuery
        .flatMapLatest { q ->
            if (q.isBlank()) database.conversationDao().observeConversations()
            else database.conversationDao().searchConversations(q.trim())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeConversationId = MutableStateFlow<Long?>(null)
    val activeConversationId: StateFlow<Long?> = _activeConversationId.asStateFlow()

    val activeMessages: StateFlow<List<MessageEntity>> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else database.conversationDao().observeMessages(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isStreaming = MutableStateFlow(false)
    val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()

    private val _streamingPartialText = MutableStateFlow("")
    val streamingPartialText: StateFlow<String> = _streamingPartialText.asStateFlow()

    private val _streamingTps = MutableStateFlow(0f)
    val streamingTps: StateFlow<Float> = _streamingTps.asStateFlow()

    private val _pendingConfirmationTurn = MutableStateFlow<PipelineTurnResult?>(null)
    val pendingConfirmationTurn: StateFlow<PipelineTurnResult?> = _pendingConfirmationTurn.asStateFlow()

    private val _isDefaultAssistant = MutableStateFlow(false)
    val isDefaultAssistant: StateFlow<Boolean> = _isDefaultAssistant.asStateFlow()

    private val _hubActionRepos = MutableStateFlow<List<HubRepoSummary>>(emptyList())
    val hubActionRepos: StateFlow<List<HubRepoSummary>> = _hubActionRepos.asStateFlow()

    private val _hubChatRepos = MutableStateFlow<List<HubRepoSummary>>(emptyList())
    val hubChatRepos: StateFlow<List<HubRepoSummary>> = _hubChatRepos.asStateFlow()

    private val _selectedRepoFiles = MutableStateFlow<List<HubModelFile>>(emptyList())
    val selectedRepoFiles: StateFlow<List<HubModelFile>> = _selectedRepoFiles.asStateFlow()

    private val _selectedRepoId = MutableStateFlow<String?>(null)
    val selectedRepoId: StateFlow<String?> = _selectedRepoId.asStateFlow()

    private val _gatedRepoIdPrompt = MutableStateFlow<String?>(null)
    val gatedRepoIdPrompt: StateFlow<String?> = _gatedRepoIdPrompt.asStateFlow()

    private val _hubStatusBanner = MutableStateFlow<String?>(null)
    val hubStatusBanner: StateFlow<String?> = _hubStatusBanner.asStateFlow()

    private val _playgroundState = MutableStateFlow(PlaygroundDiagnosticState())
    val playgroundState: StateFlow<PlaygroundDiagnosticState> = _playgroundState.asStateFlow()

    val recommendedModels: List<CuratedRecommendedModel> = hubApi.getRecommendedModelsForPhone()
    val memoryProfile: DeviceMemoryProfile = hubApi.getDeviceMemoryProfile()

    private var streamJob: Job? = null

    init {
        refreshAssistantRoleState()
        viewModelScope.launch {
            coordinator.warmStartCompactModels()
            refreshHubCatalog("")
        }
    }

    fun refreshAssistantRoleState() {
        _isDefaultAssistant.value = AssistantRoleHelper.isAuraDefaultAssistant(appContext)
    }

    fun setDrawerSearchQuery(query: String) {
        _drawerSearchQuery.value = query
    }

    fun selectConversation(id: Long?) {
        _activeConversationId.value = id
    }

    fun createNewConversation() {
        viewModelScope.launch {
            val newId = database.conversationDao().insertConversation(
                ConversationEntity(title = "New Conversation")
            )
            _activeConversationId.value = newId
        }
    }

    fun renameConversation(id: Long, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch {
            database.conversationDao().renameConversation(id, newTitle.trim())
        }
    }

    fun togglePinConversation(conv: ConversationEntity) {
        viewModelScope.launch {
            database.conversationDao().setConversationPinned(conv.id, !conv.isPinned)
        }
    }

    fun deleteConversation(id: Long) {
        viewModelScope.launch {
            database.conversationDao().deleteConversation(id)
            if (_activeConversationId.value == id) {
                _activeConversationId.value = null
            }
        }
    }

    fun sendUserMessage(rawInput: String) {
        val text = rawInput.trim()
        if (text.isBlank()) return

        viewModelScope.launch {
            val convId = _activeConversationId.value ?: database.conversationDao().insertConversation(
                ConversationEntity(title = text.take(42))
            ).also { _activeConversationId.value = it }

            database.conversationDao().insertMessage(
                MessageEntity(
                    conversationId = convId,
                    role = "USER",
                    content = text
                )
            )

            // 1. Evaluate with Needle 3 + ConfidenceRouter first
            val turnResult = coordinator.evaluateTextInput(text)
            when (turnResult.routeEvaluation.decision) {
                RouteDecisionType.ACT -> {
                    val firstRes = turnResult.executedResults.firstOrNull()
                    val primaryCall = turnResult.routeEvaluation.primaryCall
                    val latencyJson = JSONObject()
                        .put("sttMs", turnResult.latency.sttMs)
                        .put("needleMs", turnResult.latency.needleMs)
                        .put("execMs", turnResult.latency.executionMs)
                        .toString()

                    database.conversationDao().insertMessage(
                        MessageEntity(
                            conversationId = convId,
                            role = "ASSISTANT",
                            content = firstRes?.spokenConfirmation ?: "Action executed.",
                            toolName = primaryCall?.name,
                            toolArgsJson = primaryCall?.rawArgumentsJson,
                            toolResultSummary = firstRes?.displaySummary,
                            confidence = turnResult.routeEvaluation.confidence,
                            canUndo = firstRes?.canUndo == true,
                            latencyMetricsJson = latencyJson
                        )
                    )
                }

                RouteDecisionType.CONFIRM -> {
                    _pendingConfirmationTurn.value = turnResult
                }

                RouteDecisionType.FALLBACK_TO_CHAT -> {
                    streamChatReply(convId, text)
                }
            }
        }
    }

    /**
     * Triggered by the Whistle STT Floating Action Button (FAB) in Chat:
     * Transcribes 16 kHz mono float audio via Whistle + evaluates Needle 3 tool calls in one pass,
     * inserts the transcribed user message, and routes to ACT / CONFIRM / FALLBACK_TO_CHAT.
     */
    fun sendVoiceMessageFromFab(pcmFloats: FloatArray) {
        if (pcmFloats.isEmpty()) return
        viewModelScope.launch {
            val turnResult = coordinator.evaluateAudioInput(pcmFloats)
            val transcript = turnResult.userTranscript.trim().ifBlank { "Voice command" }

            val convId = _activeConversationId.value ?: database.conversationDao().insertConversation(
                ConversationEntity(title = transcript.take(42))
            ).also { _activeConversationId.value = it }

            database.conversationDao().insertMessage(
                MessageEntity(
                    conversationId = convId,
                    role = "USER",
                    content = transcript
                )
            )

            when (turnResult.routeEvaluation.decision) {
                RouteDecisionType.ACT -> {
                    val firstRes = turnResult.executedResults.firstOrNull()
                    val primaryCall = turnResult.routeEvaluation.primaryCall
                    val latencyJson = JSONObject()
                        .put("sttMs", turnResult.latency.sttMs)
                        .put("needleMs", turnResult.latency.needleMs)
                        .put("execMs", turnResult.latency.executionMs)
                        .toString()

                    database.conversationDao().insertMessage(
                        MessageEntity(
                            conversationId = convId,
                            role = "ASSISTANT",
                            content = firstRes?.spokenConfirmation ?: "Action executed.",
                            toolName = primaryCall?.name,
                            toolArgsJson = primaryCall?.rawArgumentsJson,
                            toolResultSummary = firstRes?.displaySummary,
                            confidence = turnResult.routeEvaluation.confidence,
                            canUndo = firstRes?.canUndo == true,
                            latencyMetricsJson = latencyJson
                        )
                    )
                }

                RouteDecisionType.CONFIRM -> {
                    _pendingConfirmationTurn.value = turnResult
                }

                RouteDecisionType.FALLBACK_TO_CHAT -> {
                    streamChatReply(convId, transcript)
                }
            }
        }
    }

    fun confirmPendingAction() {
        val pending = _pendingConfirmationTurn.value ?: return
        _pendingConfirmationTurn.value = null
        viewModelScope.launch {
            val convId = _activeConversationId.value ?: return@launch
            val results = coordinator.executeConfirmedCalls(pending.routeEvaluation.allCalls)
            val firstRes = results.firstOrNull()
            val primaryCall = pending.routeEvaluation.primaryCall
            database.conversationDao().insertMessage(
                MessageEntity(
                    conversationId = convId,
                    role = "ASSISTANT",
                    content = firstRes?.spokenConfirmation ?: "Confirmed and executed.",
                    toolName = primaryCall?.name,
                    toolArgsJson = primaryCall?.rawArgumentsJson,
                    toolResultSummary = firstRes?.displaySummary,
                    confidence = pending.routeEvaluation.confidence,
                    canUndo = firstRes?.canUndo == true
                )
            )
        }
    }

    fun dismissPendingConfirmation() {
        val pending = _pendingConfirmationTurn.value ?: return
        _pendingConfirmationTurn.value = null
        viewModelScope.launch {
            val convId = _activeConversationId.value ?: return@launch
            streamChatReply(convId, pending.userTranscript)
        }
    }

    private fun streamChatReply(conversationId: Long, userPrompt: String) {
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            val loadResult = coordinator.ensureChatModelLoaded()
            if (loadResult.isFailure) {
                database.conversationDao().insertMessage(
                    MessageEntity(
                        conversationId = conversationId,
                        role = "ASSISTANT",
                        content = "No local GGUF chat model is installed yet. Open the **Model Hub** tab to download a recommended Qwen, Llama, or Gemma model (or import a `.gguf` file), while Needle 3 handles all 17 device actions right away!"
                    )
                )
                return@launch
            }

            val historySnapshot = database.conversationDao().getMessagesSnapshot(conversationId)
                .dropLast(1)
                .map { it.role to it.content }

            _isStreaming.value = true
            _streamingPartialText.value = ""
            _streamingTps.value = 0f

            var fullContent = ""
            var finalTps = 0f

            coordinator.streamChatFallback(
                history = historySnapshot,
                userPrompt = userPrompt,
                settings = preferences.value.llmSettings
            ).collect { chunk ->
                if (chunk.token.isNotEmpty()) {
                    fullContent += chunk.token
                    _streamingPartialText.value = fullContent
                    _streamingTps.value = chunk.tokensPerSecond
                }
                if (chunk.isDone) {
                    finalTps = chunk.tokensPerSecond
                }
            }

            _isStreaming.value = false
            _streamingPartialText.value = ""

            val (thinkBlock, cleanAnswer) = splitThinkingBlock(fullContent)
            database.conversationDao().insertMessage(
                MessageEntity(
                    conversationId = conversationId,
                    role = "ASSISTANT",
                    content = cleanAnswer.ifBlank { fullContent },
                    thinkingContent = thinkBlock,
                    tokensPerSecond = finalTps
                )
            )
        }
    }

    fun stopStreaming() {
        coordinator.chatEngine.cancelGeneration()
        streamJob?.cancel()
        _isStreaming.value = false
    }

    fun regenerateLastResponse() {
        viewModelScope.launch {
            val convId = _activeConversationId.value ?: return@launch
            val msgs = database.conversationDao().getMessagesSnapshot(convId)
            val lastAssistant = msgs.lastOrNull { it.role == "ASSISTANT" }
            val lastUser = msgs.lastOrNull { it.role == "USER" } ?: return@launch
            if (lastAssistant != null) {
                database.conversationDao().deleteMessage(lastAssistant.id)
            }
            streamChatReply(convId, lastUser.content)
        }
    }

    fun editUserMessage(message: MessageEntity, newText: String) {
        if (newText.isBlank()) return
        viewModelScope.launch {
            database.conversationDao().updateMessage(message.copy(content = newText.trim()))
            regenerateLastResponse()
        }
    }

    fun undoLastToolAction() {
        viewModelScope.launch {
            val summary = coordinator.undoLastAction() ?: return@launch
            val convId = _activeConversationId.value ?: return@launch
            database.conversationDao().insertMessage(
                MessageEntity(
                    conversationId = convId,
                    role = "ASSISTANT",
                    content = "Undone: $summary"
                )
            )
        }
    }

    fun rerunToolCall(toolName: String, rawArgsJson: String?) {
        viewModelScope.launch {
            val convId = _activeConversationId.value ?: return@launch
            val argsMap = mutableMapOf<String, Any?>()
            if (!rawArgsJson.isNullOrBlank()) {
                runCatching {
                    val obj = JSONObject(rawArgsJson)
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        argsMap[k] = obj.get(k)
                    }
                }
            }
            val res = coordinator.toolRegistry.executeTool(toolName, argsMap)
            database.conversationDao().insertMessage(
                MessageEntity(
                    conversationId = convId,
                    role = "ASSISTANT",
                    content = res.spokenConfirmation,
                    toolName = toolName,
                    toolArgsJson = rawArgsJson,
                    toolResultSummary = res.displaySummary,
                    confidence = 1.0f,
                    canUndo = res.canUndo
                )
            )
        }
    }

    // -----------------------------------------------------------------------
    // Hugging Face Hub & Downloads
    // -----------------------------------------------------------------------
    fun refreshHubCatalog(query: String) {
        viewModelScope.launch {
            val cactRes = hubApi.searchRepositories(query, isCactTab = true)
            _hubActionRepos.value = cactRes.getOrDefault(emptyList())

            val ggufRes = hubApi.searchRepositories(query, isCactTab = false)
            _hubChatRepos.value = ggufRes.getOrDefault(emptyList())
        }
    }

    fun inspectRepoFiles(repoIdOrUrl: String) {
        viewModelScope.launch {
            val cleanId = HuggingFaceHubApi.normalizeRepoId(repoIdOrUrl)
            _selectedRepoId.value = cleanId
            _gatedRepoIdPrompt.value = null
            val res = hubApi.fetchRepoFiles(cleanId)
            res.onSuccess { files ->
                _selectedRepoFiles.value = files
            }.onFailure { err ->
                if (err is GatedRepoException) {
                    _gatedRepoIdPrompt.value = err.repoId
                } else {
                    _hubStatusBanner.value = err.message
                }
            }
        }
    }

    fun closeRepoDetailSheet() {
        _selectedRepoId.value = null
        _selectedRepoFiles.value = emptyList()
        _gatedRepoIdPrompt.value = null
    }

    fun downloadStarterPack() {
        viewModelScope.launch {
            val res = downloadManager.enqueueStarterPack()
            _hubStatusBanner.value = if (res.isSuccess) {
                "Starter Pack queued: Needle 3 (~29 MB) + Whistle (~17 MB)"
            } else {
                res.exceptionOrNull()?.message ?: "Failed to queue Starter Pack"
            }
        }
    }

    fun downloadHubFile(file: HubModelFile) {
        viewModelScope.launch {
            val res = downloadManager.enqueueDownload(file)
            _hubStatusBanner.value = if (res.isSuccess) {
                "Downloading ${file.fileName}…"
            } else {
                res.exceptionOrNull()?.message ?: "Download failed to start"
            }
        }
    }

    fun downloadRecommendedModel(rec: CuratedRecommendedModel) {
        downloadHubFile(
            HubModelFile(
                repoId = rec.repoId,
                fileName = rec.recommendedFileName,
                sizeBytes = rec.estimatedSizeBytes,
                quantization = rec.quantization,
                slot = rec.slot,
                ramFit = rec.ramFit
            )
        )
    }

    fun pauseDownload(taskId: String) {
        viewModelScope.launch { downloadManager.pauseDownload(taskId) }
    }

    fun resumeDownload(taskId: String) {
        viewModelScope.launch { downloadManager.resumeDownload(taskId) }
    }

    fun cancelDownload(taskId: String) {
        viewModelScope.launch { downloadManager.cancelAndDeleteDownload(taskId) }
    }

    fun importLocalModelUri(uri: Uri) {
        viewModelScope.launch {
            val res = downloadManager.importLocalFileViaSaf(uri)
            _hubStatusBanner.value = res.fold(
                onSuccess = { "Imported ${it.fileName} (${it.slot})" },
                onFailure = { "Import failed: ${it.message}" }
            )
        }
    }

    fun setDefaultModel(model: InstalledModelEntity) {
        viewModelScope.launch {
            database.modelDao().setDefaultModelForSlot(model.slot, model.id)
            coordinator.warmStartCompactModels()
            _hubStatusBanner.value = "Set ${model.fileName} as default for ${model.slot}"
        }
    }

    fun deleteInstalledModel(model: InstalledModelEntity) {
        viewModelScope.launch {
            downloadManager.deleteInstalledModel(model)
            _hubStatusBanner.value = "Deleted ${model.fileName}"
        }
    }

    fun signInWithPersonalAccessToken(token: String) {
        viewModelScope.launch {
            val res = authManager.verifyAndSaveAccessToken(token)
            _hubStatusBanner.value = res.fold(
                onSuccess = { "Signed in to Hugging Face as $it" },
                onFailure = { "Sign-in failed: ${it.message}" }
            )
        }
    }

    fun launchOAuthPkce(activityContext: Context, clientId: String) {
        authManager.launchOAuthPkceFlow(activityContext, clientId)
    }

    fun handleOAuthCallbackUri(uri: Uri) {
        viewModelScope.launch {
            val res = authManager.handleOAuthRedirect(uri)
            _hubStatusBanner.value = res.fold(
                onSuccess = { "OAuth PKCE sign-in complete ($it)" },
                onFailure = { "OAuth failed: ${it.message}" }
            )
        }
    }

    fun signOutHuggingFace() {
        viewModelScope.launch {
            preferencesRepo.clearHuggingFaceCredentials()
            _hubStatusBanner.value = "Signed out of Hugging Face"
        }
    }

    fun clearHubBanner() {
        _hubStatusBanner.value = null
    }

    // -----------------------------------------------------------------------
    // Action Playground
    // -----------------------------------------------------------------------
    fun runPlaygroundText(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _playgroundState.value = _playgroundState.value.copy(
                inputQuery = query,
                isRunning = true
            )
            val result = coordinator.evaluateTextInput(query.trim())
            _playgroundState.value = PlaygroundDiagnosticState(
                inputQuery = query,
                transcript = result.userTranscript,
                rawNeedleJson = result.needleResponse.rawJson,
                confidence = result.routeEvaluation.confidence,
                routeDecision = result.routeEvaluation.decision.name,
                routeReason = result.routeEvaluation.reason,
                executedSummary = result.executedResults.firstOrNull()?.displaySummary,
                sttLatencyMs = result.latency.sttMs,
                needleLatencyMs = result.latency.needleMs,
                executionLatencyMs = result.latency.executionMs,
                llmTokensPerSec = result.needleResponse.decodeTps,
                isRunning = false
            )
        }
    }

    fun runPlaygroundAudio(pcmFloats: FloatArray) {
        viewModelScope.launch {
            _playgroundState.value = _playgroundState.value.copy(isRunning = true)
            val result = coordinator.evaluateAudioInput(pcmFloats)
            _playgroundState.value = PlaygroundDiagnosticState(
                inputQuery = result.userTranscript,
                transcript = result.userTranscript,
                rawNeedleJson = result.needleResponse.rawJson,
                confidence = result.routeEvaluation.confidence,
                routeDecision = result.routeEvaluation.decision.name,
                routeReason = result.routeEvaluation.reason,
                executedSummary = result.executedResults.firstOrNull()?.displaySummary,
                sttLatencyMs = result.latency.sttMs,
                needleLatencyMs = result.latency.needleMs,
                executionLatencyMs = result.latency.executionMs,
                llmTokensPerSec = result.needleResponse.decodeTps,
                isRunning = false
            )
        }
    }

    // -----------------------------------------------------------------------
    // Settings, Multi-Theme (Orange/SkyBlue/Gray + White), PocketPal Personas & Privacy Wipe
    // -----------------------------------------------------------------------
    fun setThemePalette(paletteId: String) {
        viewModelScope.launch {
            preferencesRepo.setThemePalette(paletteId)
        }
    }

    fun setThemeMode(modeId: String) {
        viewModelScope.launch {
            preferencesRepo.setThemeMode(modeId)
        }
    }

    fun selectPocketPalPersona(persona: PocketPalPersona) {
        viewModelScope.launch {
            preferencesRepo.setActivePal(
                palId = persona.id,
                systemPrompt = persona.systemPrompt,
                temperature = persona.defaultTemperature
            )
        }
    }

    fun unloadActiveChatModel() {
        viewModelScope.launch {
            stopStreaming()
            coordinator.chatEngine.unload()
            _hubStatusBanner.value = "Offloaded GGUF chat model from RAM"
        }
    }

    fun updateLlmSettings(settings: LlmSettings) {
        viewModelScope.launch {
            preferencesRepo.updateLlmSettings(settings)
        }
    }

    fun setToolEnabled(toolName: String, enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepo.setToolEnabled(toolName, enabled)
            coordinator.refreshToolSchemas()
        }
    }

    fun setConfidenceThresholds(high: Float, confirm: Float) {
        viewModelScope.launch {
            preferencesRepo.setConfidenceThresholds(high, confirm)
        }
    }

    fun setWifiOnlyDownloads(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepo.setWifiOnlyDownloads(enabled)
        }
    }

    fun deleteNote(noteId: Long) {
        viewModelScope.launch {
            database.noteDao().deleteNote(noteId)
        }
    }

    fun wipeAllLocalData() {
        viewModelScope.launch {
            stopStreaming()
            coordinator.cactusEngine.unload()
            coordinator.chatEngine.unload()
            downloadManager.modelsDir.deleteRecursively()
            database.conversationDao().deleteAllConversations()
            database.modelDao().deleteAllInstalledModels()
            database.modelDao().deleteAllDownloadTasks()
            database.noteDao().deleteAllNotes()
            preferencesRepo.clearAllPreferences()
            _activeConversationId.value = null
            _hubStatusBanner.value = "All local models, conversations, notes, and tokens wiped."
        }
    }

    companion object {
        fun splitThinkingBlock(raw: String): Pair<String?, String> {
            val regex = Regex("""<think>([\s\S]*?)</think>""")
            val match = regex.find(raw) ?: return null to raw.trim()
            val thinkText = match.groupValues[1].trim()
            val remainder = raw.replace(regex, "").trim()
            return thinkText to remainder
        }
    }
}
