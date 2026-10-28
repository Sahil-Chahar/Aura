package com.example.aura.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.auraDataStore by preferencesDataStore(name = "aura_preferences")

data class LlmSettings(
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val topK: Int = 40,
    val minP: Float = 0.05f,
    val repeatPenalty: Float = 1.1f,
    val maxTokens: Int = 512,
    val contextSize: Int = 4096,
    val threads: Int = Runtime.getRuntime().availableProcessors().coerceIn(2, 8),
    val gpuEnabled: Boolean = false,
    val systemPrompt: String = "You are Aura, a privacy-first on-device voice assistant and chatbot."
)

data class AssistantPreferences(
    val llmSettings: LlmSettings = LlmSettings(),
    val highConfidenceThreshold: Float = 0.75f,
    val confirmConfidenceThreshold: Float = 0.35f,
    val followUpListening: Boolean = false,
    val wifiOnlyDownloads: Boolean = false,
    val disabledTools: Set<String> = emptySet(),
    val hfUsername: String? = null,
    val hasHfToken: Boolean = false,
    val themePaletteId: String = "ORANGE_WHITE",
    val themeModeId: String = "SYSTEM",
    val activePalId: String = "aura_assistant"
)

class AuraPreferencesRepository(private val context: Context) {

    private object Keys {
        val TEMPERATURE = floatPreferencesKey("llm_temperature")
        val TOP_P = floatPreferencesKey("llm_top_p")
        val TOP_K = intPreferencesKey("llm_top_k")
        val MIN_P = floatPreferencesKey("llm_min_p")
        val REPEAT_PENALTY = floatPreferencesKey("llm_repeat_penalty")
        val MAX_TOKENS = intPreferencesKey("llm_max_tokens")
        val CONTEXT_SIZE = intPreferencesKey("llm_context_size")
        val THREADS = intPreferencesKey("llm_threads")
        val GPU_ENABLED = booleanPreferencesKey("llm_gpu_enabled")
        val SYSTEM_PROMPT = stringPreferencesKey("llm_system_prompt")
        val HIGH_CONFIDENCE = floatPreferencesKey("router_high_confidence")
        val CONFIRM_CONFIDENCE = floatPreferencesKey("router_confirm_confidence")
        val FOLLOW_UP_LISTENING = booleanPreferencesKey("overlay_follow_up_listening")
        val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("hub_wifi_only_downloads")
        val DISABLED_TOOLS = stringSetPreferencesKey("disabled_tools")
        val ENCRYPTED_HF_TOKEN = stringPreferencesKey("encrypted_hf_token")
        val HF_USERNAME = stringPreferencesKey("hf_username")
        val THEME_PALETTE = stringPreferencesKey("ui_theme_palette")
        val THEME_MODE = stringPreferencesKey("ui_theme_mode")
        val ACTIVE_PAL_ID = stringPreferencesKey("pocketpal_active_pal_id")
    }

    val preferencesFlow: Flow<AssistantPreferences> = context.auraDataStore.data.map { prefs ->
        mapPreferences(prefs)
    }

    suspend fun getSnapshot(): AssistantPreferences {
        return mapPreferences(context.auraDataStore.data.first())
    }

    private fun mapPreferences(prefs: Preferences): AssistantPreferences {
        val defaultCores = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
        return AssistantPreferences(
            llmSettings = LlmSettings(
                temperature = prefs[Keys.TEMPERATURE] ?: 0.7f,
                topP = prefs[Keys.TOP_P] ?: 0.9f,
                topK = prefs[Keys.TOP_K] ?: 40,
                minP = prefs[Keys.MIN_P] ?: 0.05f,
                repeatPenalty = prefs[Keys.REPEAT_PENALTY] ?: 1.1f,
                maxTokens = prefs[Keys.MAX_TOKENS] ?: 512,
                contextSize = prefs[Keys.CONTEXT_SIZE] ?: 4096,
                threads = prefs[Keys.THREADS] ?: defaultCores,
                gpuEnabled = prefs[Keys.GPU_ENABLED] ?: false,
                systemPrompt = prefs[Keys.SYSTEM_PROMPT]
                    ?: "You are Aura, a privacy-first on-device voice assistant and chatbot."
            ),
            highConfidenceThreshold = prefs[Keys.HIGH_CONFIDENCE] ?: 0.75f,
            confirmConfidenceThreshold = prefs[Keys.CONFIRM_CONFIDENCE] ?: 0.35f,
            followUpListening = prefs[Keys.FOLLOW_UP_LISTENING] ?: false,
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY_DOWNLOADS] ?: false,
            disabledTools = prefs[Keys.DISABLED_TOOLS] ?: emptySet(),
            hfUsername = prefs[Keys.HF_USERNAME],
            hasHfToken = !prefs[Keys.ENCRYPTED_HF_TOKEN].isNullOrBlank(),
            themePaletteId = prefs[Keys.THEME_PALETTE] ?: "ORANGE_WHITE",
            themeModeId = prefs[Keys.THEME_MODE] ?: "SYSTEM",
            activePalId = prefs[Keys.ACTIVE_PAL_ID] ?: "aura_assistant"
        )
    }

    suspend fun setThemePalette(paletteId: String) {
        context.auraDataStore.edit { prefs ->
            prefs[Keys.THEME_PALETTE] = paletteId
        }
    }

    suspend fun setThemeMode(modeId: String) {
        context.auraDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = modeId
        }
    }

    suspend fun setActivePal(palId: String, systemPrompt: String, temperature: Float) {
        context.auraDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_PAL_ID] = palId
            prefs[Keys.SYSTEM_PROMPT] = systemPrompt
            prefs[Keys.TEMPERATURE] = temperature
        }
    }

    suspend fun updateLlmSettings(settings: LlmSettings) {
        context.auraDataStore.edit { prefs ->
            prefs[Keys.TEMPERATURE] = settings.temperature
            prefs[Keys.TOP_P] = settings.topP
            prefs[Keys.TOP_K] = settings.topK
            prefs[Keys.MIN_P] = settings.minP
            prefs[Keys.REPEAT_PENALTY] = settings.repeatPenalty
            prefs[Keys.MAX_TOKENS] = settings.maxTokens
            prefs[Keys.CONTEXT_SIZE] = settings.contextSize
            prefs[Keys.THREADS] = settings.threads
            prefs[Keys.GPU_ENABLED] = settings.gpuEnabled
            prefs[Keys.SYSTEM_PROMPT] = settings.systemPrompt
        }
    }

    suspend fun setToolEnabled(toolName: String, enabled: Boolean) {
        context.auraDataStore.edit { prefs ->
            val current = (prefs[Keys.DISABLED_TOOLS] ?: emptySet()).toMutableSet()
            if (enabled) current.remove(toolName) else current.add(toolName)
            prefs[Keys.DISABLED_TOOLS] = current
        }
    }

    suspend fun setConfidenceThresholds(high: Float, confirm: Float) {
        context.auraDataStore.edit { prefs ->
            prefs[Keys.HIGH_CONFIDENCE] = high.coerceIn(0.4f, 0.99f)
            prefs[Keys.CONFIRM_CONFIDENCE] = confirm.coerceIn(0.1f, high)
        }
    }

    suspend fun setFollowUpListening(enabled: Boolean) {
        context.auraDataStore.edit { prefs ->
            prefs[Keys.FOLLOW_UP_LISTENING] = enabled
        }
    }

    suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        context.auraDataStore.edit { prefs ->
            prefs[Keys.WIFI_ONLY_DOWNLOADS] = enabled
        }
    }

    suspend fun saveHuggingFaceCredentials(token: String, username: String?) {
        val encrypted = encryptWithKeystore(token.trim())
        context.auraDataStore.edit { prefs ->
            prefs[Keys.ENCRYPTED_HF_TOKEN] = encrypted
            if (username != null) {
                prefs[Keys.HF_USERNAME] = username
            }
        }
    }

    suspend fun clearHuggingFaceCredentials() {
        context.auraDataStore.edit { prefs ->
            prefs.remove(Keys.ENCRYPTED_HF_TOKEN)
            prefs.remove(Keys.HF_USERNAME)
        }
    }

    suspend fun getHuggingFaceToken(): String? {
        val encrypted = context.auraDataStore.data.first()[Keys.ENCRYPTED_HF_TOKEN] ?: return null
        return decryptWithKeystore(encrypted)
    }

    suspend fun clearAllPreferences() {
        context.auraDataStore.edit { it.clear() }
    }

    // Android Keystore AES/GCM-256 encryption with graceful JVM fallback for Robolectric unit tests
    private fun getOrCreateSecretKey(): SecretKey? {
        return runCatching {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existing = keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry
            if (existing != null) return existing.secretKey

            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                "AndroidKeyStore"
            )
            val spec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        }.getOrNull()
    }

    private fun encryptWithKeystore(plainText: String): String {
        val secretKey = getOrCreateSecretKey()
        if (secretKey == null) {
            return "B64:" + Base64.encodeToString(plainText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
            "GCM:$ivB64:$dataB64"
        }.getOrElse {
            "B64:" + Base64.encodeToString(plainText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    private fun decryptWithKeystore(stored: String): String? {
        if (stored.startsWith("B64:")) {
            return runCatching {
                String(Base64.decode(stored.removePrefix("B64:"), Base64.NO_WRAP), Charsets.UTF_8)
            }.getOrNull()
        }
        if (stored.startsWith("GCM:")) {
            val parts = stored.split(":")
            if (parts.size != 3) return null
            val secretKey = getOrCreateSecretKey() ?: return null
            return runCatching {
                val iv = Base64.decode(parts[1], Base64.NO_WRAP)
                val cipherBytes = Base64.decode(parts[2], Base64.NO_WRAP)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
                String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            }.getOrNull()
        }
        return null
    }

    companion object {
        private const val KEYSTORE_ALIAS = "aura_hf_token_key_v1"
    }
}
