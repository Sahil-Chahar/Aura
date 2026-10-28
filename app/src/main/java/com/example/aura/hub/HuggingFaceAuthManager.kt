package com.example.aura.hub

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import com.example.aura.data.AuraPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Handles Hugging Face OAuth 2.0 + PKCE via Custom Tabs as well as Personal Access Token (hf_...)
 * validation and Keystore-backed storage.
 */
class HuggingFaceAuthManager(
    private val context: Context,
    private val preferences: AuraPreferencesRepository,
    private val httpClient: OkHttpClient = OkHttpClient()
) {
    companion object {
        const val REDIRECT_URI = "com.aura.assistant://oauth/callback"
        const val AUTHORIZE_ENDPOINT = "https://huggingface.co/oauth/authorize"
        const val TOKEN_ENDPOINT = "https://huggingface.co/oauth/token"
        const val WHOAMI_ENDPOINT = "https://huggingface.co/api/whoami-v2"
        const val TOKENS_SETTINGS_URL = "https://huggingface.co/settings/tokens"

        @Volatile
        private var pendingCodeVerifier: String? = null

        @Volatile
        private var pendingClientId: String = ""

        fun generateCodeVerifier(): String {
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            return Base64.encodeToString(
                bytes,
                Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
            )
        }

        fun computeS256CodeChallenge(verifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(verifier.toByteArray(Charsets.US_ASCII))
            return Base64.encodeToString(
                digest,
                Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
            )
        }
    }

    /**
     * Launches Hugging Face OAuth 2.0 Authorization Code + PKCE flow in a Custom Tab.
     */
    fun launchOAuthPkceFlow(activityContext: Context, clientId: String) {
        val verifier = generateCodeVerifier()
        val challenge = computeS256CodeChallenge(verifier)
        pendingCodeVerifier = verifier
        pendingClientId = clientId.trim()

        val authUri = Uri.parse(AUTHORIZE_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", pendingClientId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", "openid profile read-repos")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", "aura_pkce")
            .build()

        runCatching {
            val customTabsIntent = CustomTabsIntent.Builder().setShowTitle(true).build()
            customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            customTabsIntent.launchUrl(activityContext, authUri)
        }.onFailure {
            val fallback = Intent(Intent.ACTION_VIEW, authUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activityContext.startActivity(fallback)
        }
    }

    /**
     * Exchanges the authorization code returned to `com.aura.assistant://oauth/callback?code=...`
     * for an OAuth access token using the stored PKCE code_verifier.
     */
    suspend fun handleOAuthRedirect(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val code = uri.getQueryParameter("code")
            ?: return@withContext Result.failure(IllegalArgumentException("Missing authorization code in callback"))
        val verifier = pendingCodeVerifier
            ?: return@withContext Result.failure(IllegalStateException("No pending PKCE code_verifier"))

        val formBody = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("client_id", pendingClientId)
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("code_verifier", verifier)
            .build()

        val request = Request.Builder()
            .url(TOKEN_ENDPOINT)
            .post(formBody)
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("OAuth token exchange failed (${resp.code}): $bodyStr")
                }
                val json = JSONObject(bodyStr)
                val accessToken = json.getString("access_token")
                val username = fetchWhoAmI(accessToken).getOrNull() ?: "HF OAuth User"
                preferences.saveHuggingFaceCredentials(accessToken, username)
                username
            }
        }
    }

    /**
     * Validates a pasted Hugging Face Access Token (`hf_...`) against `/api/whoami-v2` and saves it encrypted.
     */
    suspend fun verifyAndSaveAccessToken(rawToken: String): Result<String> = withContext(Dispatchers.IO) {
        val token = rawToken.trim()
        if (token.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Access token cannot be empty"))
        }
        val whoAmI = fetchWhoAmI(token)
        val username = whoAmI.getOrElse {
            // Even if offline during token entry, save valid-looking hf_ token so the user can retry downloads
            if (token.startsWith("hf_")) {
                preferences.saveHuggingFaceCredentials(token, "HuggingFace User")
                return@withContext Result.success("HuggingFace User")
            }
            return@withContext Result.failure(it)
        }
        preferences.saveHuggingFaceCredentials(token, username)
        Result.success(username)
    }

    suspend fun fetchWhoAmI(token: String): Result<String> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(WHOAMI_ENDPOINT)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Invalid Hugging Face token (HTTP ${resp.code})")
                }
                val obj = JSONObject(body)
                obj.optString("name").ifBlank { "HF User" }
            }
        }
    }

    fun openTokenSettingsPage(activityContext: Context) {
        openExternalUrl(activityContext, TOKENS_SETTINGS_URL)
    }

    fun openRepoLicensePage(activityContext: Context, repoId: String) {
        openExternalUrl(activityContext, "https://huggingface.co/$repoId")
    }

    private fun openExternalUrl(activityContext: Context, url: String) {
        val uri = Uri.parse(url)
        runCatching {
            val customTabs = CustomTabsIntent.Builder().setShowTitle(true).build()
            customTabs.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            customTabs.launchUrl(activityContext, uri)
        }.onFailure {
            val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { activityContext.startActivity(intent) }
        }
    }
}
