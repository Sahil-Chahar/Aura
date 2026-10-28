package com.example.aura.assistant

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

/**
 * Speaks tool confirmations and streaming LLM responses sentence-by-sentence via Android TextToSpeech,
 * exposing speaking state and synthetic waveform amplitude for the Siri-style overlay.
 */
class SentenceTtsSpeaker(context: Context) {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null

    @Volatile
    private var isReady = false

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _speakingAmplitude = MutableStateFlow(0f)
    val speakingAmplitude: StateFlow<Float> = _speakingAmplitude.asStateFlow()

    private val pendingSentenceBuffer = StringBuilder()
    private var activeUtteranceCount = 0

    init {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale.getDefault()
                    isReady = true
                }
            }.apply {
                setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        activeUtteranceCount++
                        _isSpeaking.value = true
                        _speakingAmplitude.value = 0.65f
                    }

                    override fun onDone(utteranceId: String?) {
                        activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
                        if (activeUtteranceCount == 0) {
                            _isSpeaking.value = false
                            _speakingAmplitude.value = 0f
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
                        if (activeUtteranceCount == 0) {
                            _isSpeaking.value = false
                            _speakingAmplitude.value = 0f
                        }
                    }
                })
            }
        }
    }

    fun speakImmediate(text: String) {
        if (!isReady || text.isBlank()) return
        val clean = stripMarkdownForSpeech(text)
        if (clean.isBlank()) return
        val id = UUID.randomUUID().toString()
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
    }

    /**
     * Appends a streaming token from the LLM and speaks completed sentences as soon as
     * a sentence boundary (`. `, `! `, `? `, or `\n`) is reached.
     */
    fun appendStreamingToken(token: String) {
        pendingSentenceBuffer.append(token)
        flushCompletedSentences(forceAll = false)
    }

    fun finishStreamingSpeech() {
        flushCompletedSentences(forceAll = true)
    }

    private fun flushCompletedSentences(forceAll: Boolean) {
        if (!isReady) {
            if (forceAll) pendingSentenceBuffer.clear()
            return
        }
        val current = pendingSentenceBuffer.toString()
        if (forceAll) {
            val remaining = stripMarkdownForSpeech(current)
            pendingSentenceBuffer.clear()
            if (remaining.isNotBlank()) {
                enqueueSentence(remaining)
            }
            return
        }

        val boundaryIdx = findSentenceBoundary(current)
        if (boundaryIdx > 0) {
            val sentence = current.substring(0, boundaryIdx + 1)
            pendingSentenceBuffer.delete(0, boundaryIdx + 1)
            val clean = stripMarkdownForSpeech(sentence)
            if (clean.isNotBlank()) {
                enqueueSentence(clean)
            }
        }
    }

    private fun enqueueSentence(sentence: String) {
        val id = UUID.randomUUID().toString()
        tts?.speak(sentence, TextToSpeech.QUEUE_ADD, Bundle(), id)
    }

    fun stop() {
        pendingSentenceBuffer.clear()
        activeUtteranceCount = 0
        _isSpeaking.value = false
        _speakingAmplitude.value = 0f
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
    }

    companion object {
        fun findSentenceBoundary(text: String): Int {
            for (i in 0 until text.length - 1) {
                val c = text[i]
                val next = text[i + 1]
                if ((c == '.' || c == '!' || c == '?') && (next == ' ' || next == '\n')) {
                    return i
                }
                if (c == '\n') return i
            }
            return -1
        }

        fun stripMarkdownForSpeech(raw: String): String {
            return raw
                .replace(Regex("""<think>[\s\S]*?</think>"""), "")
                .replace(Regex("""```[\s\S]*?```"""), " code block ")
                .replace(Regex("""[*_`#~>]"""), "")
                .trim()
        }
    }
}
