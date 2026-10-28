package com.example.aura.assistant

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

data class OemSideKeyGuide(
    val brandTitle: String,
    val steps: List<String>
)

object AssistantRoleHelper {

    /**
     * Checks whether Aura currently holds ROLE_ASSISTANT or is configured as the system
     * voice_interaction_service.
     */
    fun isAuraDefaultAssistant(context: Context): Boolean {
        val roleHeld = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
            rm?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
        } else {
            false
        }
        if (roleHeld) return true

        val currentService = runCatching {
            Settings.Secure.getString(context.contentResolver, "voice_interaction_service")
        }.getOrNull().orEmpty()
        return currentService.contains(context.packageName, ignoreCase = true)
    }

    /**
     * Deep-links to Android's Voice Input / Default Digital Assistant settings screen.
     */
    fun openDefaultAssistantSettings(context: Context) {
        val intents = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) break
        }
    }

    fun getOemSideKeyGuides(): List<OemSideKeyGuide> = listOf(
        OemSideKeyGuide(
            brandTitle = "Google Pixel (Android 12–16)",
            steps = listOf(
                "1. Tap 'Open Assistant Settings' and select Aura as your Default Digital Assistant app.",
                "2. Open Settings → System → Gestures → Press & hold power button.",
                "3. Enable 'Hold for Assistant' so long-pressing the power button launches Aura.",
                "Reversible anytime: switch Default Digital Assistant back to Gemini or None."
            )
        ),
        OemSideKeyGuide(
            brandTitle = "Samsung Galaxy (One UI)",
            steps = listOf(
                "1. Tap 'Open Assistant Settings' → Device assistance app → choose Aura.",
                "2. Open Settings → Advanced features → Side button → Press and hold → Digital assistant.",
                "3. Or add Aura's Quick Settings Tile / Home Screen Widget for one-tap access alongside Bixby."
            )
        )
    )
}
