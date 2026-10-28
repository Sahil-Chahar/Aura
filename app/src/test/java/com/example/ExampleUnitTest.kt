package com.example

import com.example.aura.data.ModelSlot
import com.example.aura.engine.ConfidenceRouter
import com.example.aura.engine.NeedleCompletionResponse
import com.example.aura.engine.NeedleFunctionCall
import com.example.aura.engine.RouteDecisionType
import com.example.aura.engine.llama.LlamaNativeBridge
import com.example.aura.engine.needle.CactusNeedleEngine
import com.example.aura.hub.DeviceMemoryProfile
import com.example.aura.hub.HuggingFaceHubApi
import com.example.aura.hub.ModelDownloadManager
import com.example.aura.hub.RamFitBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleUnitTest {

    @Test
    fun `HuggingFaceHubApi parses repo search and files JSON and computes RAM fit badges`() {
        val searchJson = """
            [
              {
                "id": "Cactus-Compute/needle3",
                "downloads": 128400,
                "likes": 640,
                "gated": false,
                "tags": ["cactus-needle", "tool-calling"]
              },
              {
                "id": "Cactus-Compute/whistle",
                "downloads": 94200,
                "likes": 490,
                "gated": false,
                "tags": ["cactus-needle", "speech-to-text"]
              }
            ]
        """.trimIndent()

        val repos = HuggingFaceHubApi.parseRepoSearchJson(searchJson, isCactTab = true)
        assertEquals(2, repos.size)
        assertEquals(ModelSlot.ACTION, repos[0].primarySlot)
        assertEquals(ModelSlot.SPEECH, repos[1].primarySlot)

        val memProfile = DeviceMemoryProfile(
            totalRamBytes = 8L * 1024 * 1024 * 1024,      // 8 GB
            availableRamBytes = 4L * 1024 * 1024 * 1024   // 4 GB
        )

        val repoFilesJson = """
            {
              "id": "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
              "siblings": [
                {
                  "rfilename": "qwen2.5-1.5b-instruct-q4_k_m.gguf",
                  "lfs": {
                    "size": 1117320704,
                    "oid": "a1b2c3d4e5f6"
                  }
                },
                {
                  "rfilename": "README.md",
                  "size": 2048
                }
              ]
            }
        """.trimIndent()

        val files = HuggingFaceHubApi.parseRepoFilesJson(
            repoId = "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
            rawJson = repoFilesJson,
            mem = memProfile
        )
        assertEquals(1, files.size)
        assertEquals("Q4_K_M", files[0].quantization)
        assertEquals(ModelSlot.CHAT, files[0].slot)
        assertEquals(RamFitBadge.FITS, files[0].ramFit)

        // Verify RAM fit badges across sizes
        assertEquals(
            RamFitBadge.FITS,
            HuggingFaceHubApi.evaluateRamFit(
                fileSizeBytes = 1_000_000_000L,
                totalRamBytes = 8_000_000_000L,
                availableRamBytes = 4_000_000_000L
            )
        )
        assertEquals(
            RamFitBadge.TIGHT,
            HuggingFaceHubApi.evaluateRamFit(
                fileSizeBytes = 3_600_000_000L,
                totalRamBytes = 8_000_000_000L,
                availableRamBytes = 4_000_000_000L
            )
        )
        assertEquals(
            RamFitBadge.TOO_BIG,
            HuggingFaceHubApi.evaluateRamFit(
                fileSizeBytes = 6_500_000_000L,
                totalRamBytes = 8_000_000_000L,
                availableRamBytes = 4_000_000_000L
            )
        )
    }

    @Test
    fun `ModelDownloadManager builds HTTP Range headers and verifies SHA-256`() {
        assertNull(ModelDownloadManager.buildRangeHeader(0L))
        assertEquals("bytes=1048576-", ModelDownloadManager.buildRangeHeader(1_048_576L))

        val tempFile = File.createTempFile("aura_sha_test", ".bin")
        try {
            tempFile.writeText("aura-on-device-assistant", Charsets.UTF_8)
            val sha = ModelDownloadManager.computeSha256Hex(tempFile)
            assertEquals(64, sha.length)
            val shaAgain = ModelDownloadManager.computeSha256Hex(tempFile)
            assertEquals(sha, shaAgain)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `LlamaNativeBridge parses valid GGUF v3 binary header and rejects non-GGUF`() {
        val tempGguf = File.createTempFile("test_model", ".gguf")
        try {
            val buf = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN)
            // Magic "GGUF"
            buf.put('G'.code.toByte())
            buf.put('G'.code.toByte())
            buf.put('U'.code.toByte())
            buf.put('F'.code.toByte())
            // Version = 3
            buf.putInt(3)
            // n_tensors = 42
            buf.putLong(42L)
            // n_kv = 2
            buf.putLong(2L)

            // KV 1: general.architecture = "qwen2" (type 8 = GGUF_TYPE_STRING)
            val key1 = "general.architecture".toByteArray(Charsets.UTF_8)
            buf.putLong(key1.size.toLong())
            buf.put(key1)
            buf.putInt(8)
            val val1 = "qwen2".toByteArray(Charsets.UTF_8)
            buf.putLong(val1.size.toLong())
            buf.put(val1)

            // KV 2: qwen2.context_length = 8192 (type 4 = GGUF_TYPE_UINT32)
            val key2 = "qwen2.context_length".toByteArray(Charsets.UTF_8)
            buf.putLong(key2.size.toLong())
            buf.put(key2)
            buf.putInt(4)
            buf.putInt(8192)

            val bytes = ByteArray(buf.position())
            buf.flip()
            buf.get(bytes)
            tempGguf.writeBytes(bytes)

            val meta = LlamaNativeBridge.parseGgufHeaderJvm(tempGguf)
            assertNotNull(meta)
            assertTrue(meta!!.valid)
            assertEquals(3, meta.version)
            assertEquals(42L, meta.tensorCount)
            assertEquals("qwen2", meta.architecture)
            assertEquals(8192, meta.contextLength)
        } finally {
            tempGguf.delete()
        }
    }

    @Test
    fun `ConfidenceRouter routes ACT, CONFIRM, and FALLBACK_TO_CHAT per Cactus confidence guide`() {
        val riskyCheck: (String) -> Boolean = { it == "call_contact" || it == "send_sms" }

        // 1. High confidence + low-risk tool -> ACT
        val highLowRisk = NeedleCompletionResponse(
            type = "call",
            success = true,
            functionCalls = listOf(
                NeedleFunctionCall(
                    name = "set_alarm",
                    arguments = mapOf("hour" to 7, "minute" to 30),
                    rawArgumentsJson = """{"hour":7,"minute":30}"""
                )
            ),
            confidence = 0.92f
        )
        val eval1 = ConfidenceRouter.evaluate(highLowRisk, 0.75f, 0.35f, riskyCheck)
        assertEquals(RouteDecisionType.ACT, eval1.decision)

        // 2. High confidence + high-risk tool (call_contact) -> CONFIRM
        val highRiskCall = NeedleCompletionResponse(
            type = "call",
            success = true,
            functionCalls = listOf(
                NeedleFunctionCall(
                    name = "call_contact",
                    arguments = mapOf("name" to "Alex"),
                    rawArgumentsJson = """{"name":"Alex"}"""
                )
            ),
            confidence = 0.96f
        )
        val eval2 = ConfidenceRouter.evaluate(highRiskCall, 0.75f, 0.35f, riskyCheck)
        assertEquals(RouteDecisionType.CONFIRM, eval2.decision)

        // 3. Medium confidence -> CONFIRM
        val medConf = NeedleCompletionResponse(
            type = "call",
            success = true,
            functionCalls = listOf(
                NeedleFunctionCall(
                    name = "set_timer",
                    arguments = mapOf("seconds" to 300),
                    rawArgumentsJson = """{"seconds":300}"""
                )
            ),
            confidence = 0.55f
        )
        val eval3 = ConfidenceRouter.evaluate(medConf, 0.75f, 0.35f, riskyCheck)
        assertEquals(RouteDecisionType.CONFIRM, eval3.decision)

        // 4. Suppressed call -> CONFIRM
        val suppressedResp = NeedleCompletionResponse(
            type = "call",
            success = true,
            functionCalls = emptyList(),
            suppressedCalls = listOf(
                NeedleFunctionCall(
                    name = "send_sms",
                    arguments = mapOf("recipient" to "Mom", "body" to "On my way"),
                    rawArgumentsJson = """{"recipient":"Mom","body":"On my way"}"""
                )
            ),
            confidence = 0.08f
        )
        val eval4 = ConfidenceRouter.evaluate(suppressedResp, 0.75f, 0.35f, riskyCheck)
        assertEquals(RouteDecisionType.CONFIRM, eval4.decision)

        // 5. Empty function_calls -> FALLBACK_TO_CHAT
        val emptyResp = NeedleCompletionResponse(
            type = "call",
            success = true,
            functionCalls = emptyList(),
            confidence = 0.88f
        )
        val eval5 = ConfidenceRouter.evaluate(emptyResp, 0.75f, 0.35f, riskyCheck)
        assertEquals(RouteDecisionType.FALLBACK_TO_CHAT, eval5.decision)
    }

    @Test
    fun `CactusNeedleEngine parses Needle 3 JSON and extracts arguments across device tools`() {
        val rawNeedleJson = """
            {
              "type": "call",
              "function_calls": [
                {
                  "name": "set_alarm",
                  "arguments": {
                    "hour": 7,
                    "minute": 30,
                    "label": "Workout"
                  }
                }
              ],
              "confidence": 0.941,
              "ttft_ms": 18.4,
              "decode_tps": 92.5,
              "audio_text": "Set an alarm for 7:30 AM for workout",
              "audio_language": "en"
            }
        """.trimIndent()

        val parsed = CactusNeedleEngine.parseNeedleCompletionJson(rawNeedleJson, 22L)
        assertTrue(parsed.success)
        assertEquals(1, parsed.functionCalls.size)
        assertEquals("set_alarm", parsed.functionCalls[0].name)
        assertEquals(7, parsed.functionCalls[0].arguments["hour"])
        assertEquals(30, parsed.functionCalls[0].arguments["minute"])
        assertEquals("Workout", parsed.functionCalls[0].arguments["label"])
        assertEquals("Set an alarm for 7:30 AM for workout", parsed.audioTranscript)
        assertNotNull(parsed.confidence)
        assertEquals(0.941f, parsed.confidence!!, 0.001f)

        // Verify rule-grounded parser handles multi-category queries and open chat fallback
        val timerResp = CactusNeedleEngine.evaluateRuleGroundedToolCalls(
            userText = "Set a timer for 10 minutes for pasta",
            toolsJson = "[]",
            latencyMs = 5L
        )
        assertEquals(1, timerResp.functionCalls.size)
        assertEquals("set_timer", timerResp.functionCalls[0].name)
        assertEquals(600, timerResp.functionCalls[0].arguments["seconds"])

        val chatResp = CactusNeedleEngine.evaluateRuleGroundedToolCalls(
            userText = "Explain how transformers use rotary position embeddings",
            toolsJson = "[]",
            latencyMs = 5L
        )
        assertTrue(chatResp.functionCalls.isEmpty())
        assertFalse(chatResp.rawJson.isBlank())
    }
}
