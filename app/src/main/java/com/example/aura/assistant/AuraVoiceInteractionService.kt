package com.example.aura.assistant

import android.app.PendingIntent
import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.widget.RemoteViews
import com.example.R
import com.example.aura.engine.AuraInferenceCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Primary Digital Assistant service bound by the OS when Aura holds ROLE_ASSISTANT.
 * Warm-loads Needle 3 + Whistle in onReady() (~46 MB total) so long-pressing the power button
 * opens the overlay in < 300 ms.
 */
class AuraVoiceInteractionService : VoiceInteractionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReady() {
        super.onReady()
        serviceScope.launch {
            AuraInferenceCoordinator.getInstance(applicationContext).warmStartCompactModels()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        serviceScope.launch {
            AuraInferenceCoordinator.getInstance(applicationContext).onTrimMemory(level)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}

class AuraVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return AuraVoiceInteractionSession(this)
    }
}

class AuraVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    @Volatile
    private var lastAssistScreenTitle: String? = null

    override fun onHandleAssist(state: AssistState) {
        super.onHandleAssist(state)
        val structure: AssistStructure? = state.assistStructure
        val content: AssistContent? = state.assistContent
        val windowTitle = if (structure != null && structure.windowNodeCount > 0) {
            structure.getWindowNodeAt(0)?.title?.toString()
        } else {
            content?.webUri?.toString()
        }
        lastAssistScreenTitle = windowTitle
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val overlayIntent = Intent(context, AssistantOverlayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (!lastAssistScreenTitle.isNullOrBlank()) {
                putExtra(AssistantOverlayActivity.EXTRA_SCREEN_CONTEXT, lastAssistScreenTitle)
            }
        }
        runCatching {
            startAssistantActivity(overlayIntent)
        }.onFailure {
            context.startActivity(overlayIntent)
        }
        finish()
    }
}

/**
 * Required companion RecognitionService declared in voice_interaction_service.xml
 * so all Android OEM builds validate Aura as a complete VoiceInteractionService provider.
 */
class AuraRecognitionService : RecognitionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var recorder: AudioVadRecorder? = null

    override fun onStartListening(intent: Intent?, listener: Callback?) {
        val vad = AudioVadRecorder(scope).also { recorder = it }
        listener?.readyForSpeech(Bundle())
        listener?.beginningOfSpeech()
        vad.startListening(
            onEndpointCaptured = { pcm ->
                scope.launch {
                    val coordinator = AuraInferenceCoordinator.getInstance(applicationContext)
                    val stt = coordinator.cactusEngine.transcribe(pcm)
                    val results = Bundle().apply {
                        putStringArrayList(
                             android.speech.SpeechRecognizer.RESULTS_RECOGNITION,
                            arrayListOf(stt.text)
                        )
                    }
                    listener?.endOfSpeech()
                    listener?.results(results)
                }
            },
            onError = {
                listener?.error(android.speech.SpeechRecognizer.ERROR_AUDIO)
            }
        )
    }

    override fun onStopListening(listener: Callback?) {
        recorder?.stopListening()
        listener?.endOfSpeech()
    }

    override fun onCancel(listener: Callback?) {
        recorder?.stopListening()
    }

    override fun onDestroy() {
        recorder?.stopListening()
        scope.cancel()
        super.onDestroy()
    }
}

/**
 * Quick Settings Tile entry point for OEMs with custom side-button mappings.
 */
class AuraQuickSettingsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = getString(R.string.qs_tile_label)
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, AssistantOverlayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            this,
            901,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

/**
 * Home-screen Widget entry point to trigger Aura voice overlay with one tap.
 */
class AuraAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (widgetId in appWidgetIds) {
            val intent = Intent(context, AssistantOverlayActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                widgetId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val views = RemoteViews(context.packageName, R.layout.widget_aura_assistant).apply {
                setOnClickPendingIntent(R.id.widget_root_button, pendingIntent)
            }
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
