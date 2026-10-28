package com.example.aura.engine.llama

import android.util.Log
import com.example.aura.engine.GgufHeaderInfo
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

interface LlamaTokenCallback {
    fun onToken(token: String): Boolean
}

/**
 * JNI wrapper for libaura_llama.so (separate .so from libaura_needle.so to prevent symbol clashes).
 * Also provides a pure-Kotlin GGUF v2/v3 binary header reader for JVM unit tests and pre-load inspection.
 */
object LlamaNativeBridge {
    private const val TAG = "LlamaNativeBridge"
    private const val GGUF_MAGIC = 0x46554747 // "GGUF" little-endian

    val isNativeAvailable: Boolean = try {
        System.loadLibrary("aura_llama")
        true
    } catch (t: Throwable) {
        Log.w(TAG, "libaura_llama.so not loaded in current runtime (${t.message}); using JVM GGUF parser")
        false
    }

    external fun nativeInspectGguf(filePath: String): String
    external fun nativeLoadModel(filePath: String, nCtx: Int, nThreads: Int, useGpu: Boolean): Long
    external fun nativeUnloadModel(handle: Long)
    external fun nativeApplyChatTemplate(handle: Long, systemPrompt: String, userPrompt: String): String
    external fun nativeCancelGeneration()
    external fun nativeClearKvCache(handle: Long)
    external fun nativeGetKvCacheSize(handle: Long): Int
    external fun nativeGenerateStream(
        handle: Long,
        formattedPrompt: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        topK: Int,
        minP: Float,
        repeatPenalty: Float,
        throttleDelayMs: Int,
        callback: LlamaTokenCallback
    ): String

    fun inspectGgufFile(filePath: String): GgufHeaderInfo {
        if (isNativeAvailable) {
            val raw = nativeInspectGguf(filePath)
            return parseHeaderJson(raw)
        }
        return parseGgufHeaderJvm(File(filePath))
    }

    fun parseHeaderJson(rawJson: String): GgufHeaderInfo {
        return runCatching {
            val obj = JSONObject(rawJson)
            GgufHeaderInfo(
                valid = obj.optBoolean("valid", false),
                version = obj.optInt("version", 3),
                architecture = obj.optString("architecture", "llama"),
                modelName = obj.optString("modelName", "Local GGUF"),
                contextLength = obj.optInt("contextLength", 4096),
                embeddingLength = obj.optInt("embeddingLength", 2048),
                blockCount = obj.optInt("blockCount", 24),
                headCount = obj.optInt("headCount", 16),
                quantization = obj.optString("quantization", "Q4_K_M"),
                vocabSize = obj.optLong("vocabSize", 32000L),
                tensorCount = obj.optLong("tensorCount", 0L),
                sizeBytes = obj.optLong("sizeBytes", 0L),
                chatTemplate = obj.optString("chatTemplate", ""),
                error = if (obj.has("error") && !obj.isNull("error")) obj.optString("error") else null
            )
        }.getOrElse { e ->
            GgufHeaderInfo(valid = false, error = e.message)
        }
    }

    /**
     * Pure-Kotlin binary GGUF v2/v3 header reader matching the GGUF specification.
     */
    fun parseGgufHeaderJvm(file: File): GgufHeaderInfo {
        if (!file.exists() || file.length() < 24L) {
            return GgufHeaderInfo(valid = false, error = "File missing or smaller than 24-byte GGUF header")
        }
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val maxHeaderBytes = minOf(file.length(), 4L * 1024L * 1024L).toInt()
                val bytes = ByteArray(maxHeaderBytes)
                raf.readFully(bytes)
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

                val magic = buf.int
                if (magic != GGUF_MAGIC) {
                    return GgufHeaderInfo(valid = false, error = "Invalid GGUF magic header")
                }
                val version = buf.int
                if (version !in 2..3) {
                    return GgufHeaderInfo(valid = false, error = "Unsupported GGUF version: $version")
                }
                val tensorCount = buf.long
                val kvCount = buf.long

                var arch = "llama"
                var modelName = file.nameWithoutExtension
                var contextLength = 4096
                var embeddingLength = 2048
                var blockCount = 24
                var headCount = 16
                var quantization = inferQuantFromFileName(file.name)
                var chatTemplate = ""
                var vocabSize = 32000L

                fun readGgufString(): String {
                    val len = buf.long.toInt()
                    if (len < 0 || buf.remaining() < len) throw IllegalStateException("Truncated string")
                    val strBytes = ByteArray(minOf(len, 4096))
                    buf.get(strBytes)
                    if (len > 4096) {
                        buf.position(buf.position() + (len - 4096))
                    }
                    return String(strBytes, Charsets.UTF_8)
                }

                fun skipValue(type: Int) {
                    when (type) {
                        0, 1, 7 -> buf.position(buf.position() + 1)
                        2, 3 -> buf.position(buf.position() + 2)
                        4, 5, 6 -> buf.position(buf.position() + 4)
                        8 -> {
                            val len = buf.long.toInt()
                            buf.position(buf.position() + len)
                        }
                        9 -> {
                            val elemType = buf.int
                            val count = buf.long
                            for (i in 0 until count) skipValue(elemType)
                        }
                        10, 11, 12 -> buf.position(buf.position() + 8)
                        else -> throw IllegalStateException("Unknown GGUF value type: $type")
                    }
                }

                fun readScalarInt(type: Int): Int {
                    return when (type) {
                        0, 1 -> buf.get().toInt()
                        2, 3 -> buf.short.toInt()
                        4, 5 -> buf.int
                        10, 11 -> buf.long.toInt()
                        else -> {
                            skipValue(type)
                            0
                        }
                    }
                }

                for (i in 0 until kvCount) {
                    if (buf.remaining() < 12) break
                    val key = readGgufString()
                    val valType = buf.int
                    when {
                        key == "general.architecture" && valType == 8 -> arch = readGgufString()
                        key == "general.name" && valType == 8 -> modelName = readGgufString()
                        key == "general.file_type" -> {
                            val ft = readScalarInt(valType)
                            quantization = fileTypeToQuant(ft, quantization)
                        }
                        key == "tokenizer.chat_template" && valType == 8 -> {
                            chatTemplate = readGgufString().take(512)
                        }
                        key.endsWith(".context_length") -> contextLength = readScalarInt(valType)
                        key.endsWith(".embedding_length") -> embeddingLength = readScalarInt(valType)
                        key.endsWith(".block_count") -> blockCount = readScalarInt(valType)
                        key.endsWith(".attention.head_count") -> headCount = readScalarInt(valType)
                        key == "tokenizer.ggml.tokens" && valType == 9 -> {
                            val elemType = buf.int
                            val count = buf.long
                            vocabSize = count
                            for (t in 0 until count) skipValue(elemType)
                        }
                        else -> skipValue(valType)
                    }
                }

                GgufHeaderInfo(
                    valid = true,
                    version = version,
                    architecture = arch,
                    modelName = modelName,
                    contextLength = contextLength,
                    embeddingLength = embeddingLength,
                    blockCount = blockCount,
                    headCount = headCount,
                    quantization = quantization,
                    vocabSize = vocabSize,
                    tensorCount = tensorCount,
                    sizeBytes = file.length(),
                    chatTemplate = chatTemplate
                )
            }
        }.getOrElse { e ->
            GgufHeaderInfo(valid = false, error = e.message)
        }
    }

    private fun inferQuantFromFileName(name: String): String {
        val upper = name.uppercase()
        val quants = listOf("Q4_K_M", "Q4_K_S", "Q5_K_M", "Q5_K_S", "Q6_K", "Q8_0", "Q4_0", "IQ4_XS", "F16")
        return quants.firstOrNull { upper.contains(it) } ?: "Q4_K_M"
    }

    private fun fileTypeToQuant(ft: Int, defaultQuant: String): String {
        return when (ft) {
            0 -> "F32"
            1 -> "F16"
            2 -> "Q4_0"
            3 -> "Q4_1"
            7 -> "Q8_0"
            14 -> "Q4_K_S"
            15 -> "Q4_K_M"
            16 -> "Q5_K_S"
            17 -> "Q5_K_M"
            18 -> "Q6_K"
            else -> defaultQuant
        }
    }
}
