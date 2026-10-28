package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.aura.assistant.AssistantRoleHelper
import com.example.aura.data.AuraDatabase
import com.example.aura.hub.HuggingFaceAuthManager
import com.example.aura.tools.ToolRegistry
import com.example.aura.ui.DefaultPocketPalPersonas
import com.example.ui.theme.AuraThemeMode
import com.example.ui.theme.AuraThemePalette
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @Test
    fun `app_name is Aura and ToolRegistry exposes 17 compact tools for Needle 3 retrieval`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Aura", appName)

        val db = AuraDatabase.getInstance(context)
        val registry = ToolRegistry(context, db.noteDao())
        val tools = registry.allTools
        assertEquals(17, tools.size)
        assertTrue("Needle 3 tool retrieval requires > 5 tools", tools.size > 5)

        val toolsJson = registry.buildToolsJson(emptySet())
        val jsonArray = JSONArray(toolsJson)
        assertEquals(17, jsonArray.length())

        // High-risk tools must be marked isHighRisk = true
        assertTrue(registry.isHighRisk("call_contact"))
        assertTrue(registry.isHighRisk("send_sms"))
        assertFalse(registry.isHighRisk("set_alarm"))
        assertFalse(registry.isHighRisk("battery_status"))
    }

    @Test
    fun `HuggingFaceAuthManager generates valid RFC 7636 PKCE verifier and S256 challenge`() {
        val verifier = HuggingFaceAuthManager.generateCodeVerifier()
        assertTrue(verifier.length >= 43)
        val challenge = HuggingFaceAuthManager.computeS256CodeChallenge(verifier)
        assertFalse(challenge.isBlank())
        assertFalse(challenge.contains("="))
        assertFalse(challenge.contains("+"))
        assertFalse(challenge.contains("/"))
    }

    @Test
    fun `AssistantRoleHelper provides OEM power button instructions`() {
        val guides = AssistantRoleHelper.getOemSideKeyGuides()
        assertTrue(guides.size >= 2)
        assertTrue(guides.any { it.brandTitle.contains("Pixel", ignoreCase = true) })
        assertTrue(guides.any { it.brandTitle.contains("Samsung", ignoreCase = true) })
    }

    @Test
    fun `Multi-theme palettes and PocketPal personas resolve cleanly`() {
        assertEquals(3, AuraThemePalette.entries.size)
        assertEquals(AuraThemePalette.ORANGE_WHITE, AuraThemePalette.fromId("ORANGE_WHITE"))
        assertEquals(AuraThemePalette.SKY_BLUE_WHITE, AuraThemePalette.fromId("SKY_BLUE_WHITE"))
        assertEquals(AuraThemePalette.GRAY_WHITE, AuraThemePalette.fromId("GRAY_WHITE"))

        assertEquals(3, AuraThemeMode.entries.size)
        assertEquals(AuraThemeMode.LIGHT, AuraThemeMode.fromId("LIGHT"))
        assertEquals(AuraThemeMode.DARK, AuraThemeMode.fromId("DARK"))
        assertEquals(AuraThemeMode.SYSTEM, AuraThemeMode.fromId("SYSTEM"))

        assertTrue(DefaultPocketPalPersonas.size >= 4)
        assertTrue(DefaultPocketPalPersonas.all { it.systemPrompt.isNotBlank() && it.defaultTemperature in 0.1f..1.5f })
    }
}
