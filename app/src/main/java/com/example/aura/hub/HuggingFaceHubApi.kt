package com.example.aura.hub

import android.app.ActivityManager
import android.content.Context
import com.example.aura.data.AuraPreferencesRepository
import com.example.aura.data.ModelSlot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class RamFitBadge(val label: String) {
    FITS("Fits in RAM"),
    TIGHT("Tight RAM Fit"),
    TOO_BIG("Too Big for RAM")
}

data class DeviceMemoryProfile(
    val totalRamBytes: Long,
    val availableRamBytes: Long
) {
    val totalRamGb: Float get() = totalRamBytes / (1024f * 1024f * 1024f)
    val availableRamGb: Float get() = availableRamBytes / (1024f * 1024f * 1024f)
}

data class HubModelFile(
    val repoId: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String = "",
    val quantization: String = "",
    val slot: ModelSlot,
    val ramFit: RamFitBadge = RamFitBadge.FITS,
    val isSplitShard: Boolean = false,
    val splitGroupPrefix: String? = null
) {
    val downloadUrl: String
        get() = "https://huggingface.co/$repoId/resolve/main/$fileName"
}

data class HubRepoSummary(
    val repoId: String,
    val author: String,
    val name: String,
    val downloads: Long,
    val likes: Int,
    val gated: Boolean,
    val tags: List<String>,
    val primarySlot: ModelSlot,
    val description: String = ""
)

data class CuratedRecommendedModel(
    val title: String,
    val family: String,
    val repoId: String,
    val recommendedFileName: String,
    val estimatedSizeBytes: Long,
    val quantization: String,
    val slot: ModelSlot,
    val summary: String,
    val ramFit: RamFitBadge
)

class HuggingFaceHubApi(
    private val context: Context,
    private val preferences: AuraPreferencesRepository,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {

    fun getDeviceMemoryProfile(): DeviceMemoryProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val total = if (memInfo.totalMem > 0L) memInfo.totalMem else 8L * 1024L * 1024L * 1024L
        val avail = if (memInfo.availMem > 0L) memInfo.availMem else 3L * 1024L * 1024L * 1024L
        return DeviceMemoryProfile(totalRamBytes = total, availableRamBytes = avail)
    }

    fun getRecommendedModelsForPhone(): List<CuratedRecommendedModel> {
        val mem = getDeviceMemoryProfile()
        val rawList = listOf(
            Triple(
                "Needle 3 (20L Action Engine)",
                "Cactus",
                HubModelFile("Cactus-Compute/needle3", "needle3.cact", 29_100_000L, quantization = "CQ2-bit", slot = ModelSlot.ACTION)
            ) to "Official 29 MB tool-calling, extraction, and embedding foundation model.",
            Triple(
                "Whistle (Multilingual STT)",
                "Cactus",
                HubModelFile("Cactus-Compute/whistle", "whistle.cact", 16_900_000L, quantization = "CQ2-bit", slot = ModelSlot.SPEECH)
            ) to "Official 16.9 MB 7-language speech-to-text model on the same engine.",
            Triple(
                "Qwen 2.5 1.5B Instruct",
                "Qwen",
                HubModelFile(
                    "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
                    "qwen2.5-1.5b-instruct-q4_k_m.gguf",
                    1_120_000_000L,
                    quantization = "Q4_K_M",
                    slot = ModelSlot.CHAT
                )
            ) to "Ultra-fast everyday chat & coding model ideal for 4–8 GB RAM phones.",
            Triple(
                "Llama 3.2 1B Instruct",
                "Llama",
                HubModelFile(
                    "bartowski/Llama-3.2-1B-Instruct-GGUF",
                    "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
                    808_000_000L,
                    quantization = "Q4_K_M",
                    slot = ModelSlot.CHAT
                )
            ) to "Compact Meta Llama 3.2 1B quantized for low-latency mobile voice answers.",
            Triple(
                "Gemma 2 2B Instruct",
                "Gemma",
                HubModelFile(
                    "bartowski/gemma-2-2b-it-GGUF",
                    "gemma-2-2b-it-Q4_K_M.gguf",
                    1_710_000_000L,
                    quantization = "Q4_K_M",
                    slot = ModelSlot.CHAT
                )
            ) to "Google Gemma 2 2B instruction-tuned model with strong reasoning quality.",
            Triple(
                "Llama 3.2 3B Instruct",
                "Llama",
                HubModelFile(
                    "bartowski/Llama-3.2-3B-Instruct-GGUF",
                    "Llama-3.2-3B-Instruct-Q4_K_M.gguf",
                    2_020_000_000L,
                    quantization = "Q4_K_M",
                    slot = ModelSlot.CHAT
                )
            ) to "Balanced 3B parameter chat model for 6 GB+ RAM devices.",
            Triple(
                "Qwen 2.5 3B Instruct",
                "Qwen",
                HubModelFile(
                    "Qwen/Qwen2.5-3B-Instruct-GGUF",
                    "qwen2.5-3b-instruct-q4_k_m.gguf",
                    2_100_000_000L,
                    quantization = "Q4_K_M",
                    slot = ModelSlot.CHAT
                )
            ) to "High-accuracy multilingual & coding GGUF model for 8 GB+ RAM devices."
        )

        return rawList.map { (triple, summary) ->
            val (title, family, file) = triple
            val fit = evaluateRamFit(file.sizeBytes, mem.totalRamBytes, mem.availableRamBytes)
            CuratedRecommendedModel(
                title = title,
                family = family,
                repoId = file.repoId,
                recommendedFileName = file.fileName,
                estimatedSizeBytes = file.sizeBytes,
                quantization = file.quantization,
                slot = file.slot,
                summary = summary,
                ramFit = fit
            )
        }
    }

    suspend fun searchRepositories(
        query: String,
        isCactTab: Boolean,
        limit: Int = 25
    ): Result<List<HubRepoSummary>> = withContext(Dispatchers.IO) {
        val token = preferences.getHuggingFaceToken()
        val urlBuilder = "https://huggingface.co/api/models".toHttpUrlOrNull()!!.newBuilder()
            .addQueryParameter("sort", "downloads")
            .addQueryParameter("direction", "-1")
            .addQueryParameter("limit", limit.toString())

        if (isCactTab) {
            if (query.isBlank()) {
                urlBuilder.addQueryParameter("filter", "cactus-needle")
            } else {
                urlBuilder.addQueryParameter("search", query.trim())
            }
        } else {
            urlBuilder.addQueryParameter("filter", "gguf")
            if (query.isNotBlank()) {
                urlBuilder.addQueryParameter("search", query.trim())
            }
        }

        val reqBuilder = Request.Builder().url(urlBuilder.build()).get()
        if (!token.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }

        runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Hub search HTTP ${resp.code}")
                }
                val parsed = parseRepoSearchJson(body, isCactTab)
                if (isCactTab && query.isBlank()) {
                    ensureOfficialCactusReposIncluded(parsed)
                } else {
                    parsed
                }
            }
        }.recoverCatching {
            if (isCactTab) {
                ensureOfficialCactusReposIncluded(emptyList())
            } else {
                getRecommendedModelsForPhone()
                    .filter { it.slot == ModelSlot.CHAT }
                    .filter { query.isBlank() || it.title.contains(query, true) || it.repoId.contains(query, true) }
                    .map {
                        HubRepoSummary(
                            repoId = it.repoId,
                            author = it.repoId.substringBefore('/'),
                            name = it.repoId.substringAfter('/'),
                            downloads = 50000L,
                            likes = 250,
                            gated = false,
                            tags = listOf("gguf", it.family.lowercase()),
                            primarySlot = ModelSlot.CHAT,
                            description = it.summary
                        )
                    }
            }
        }
    }

    suspend fun fetchRepoFiles(repoIdOrUrl: String): Result<List<HubModelFile>> = withContext(Dispatchers.IO) {
        val cleanRepoId = normalizeRepoId(repoIdOrUrl)
        if (cleanRepoId.isBlank() || !cleanRepoId.contains('/')) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid Hugging Face repo (e.g. org/model)"))
        }

        val token = preferences.getHuggingFaceToken()
        val url = "https://huggingface.co/api/models/$cleanRepoId?blobs=true"
        val reqBuilder = Request.Builder().url(url).get()
        if (!token.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }

        val mem = getDeviceMemoryProfile()

        runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    throw GatedRepoException(cleanRepoId, resp.code)
                }
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Failed to load $cleanRepoId (HTTP ${resp.code})")
                }
                parseRepoFilesJson(cleanRepoId, body, mem)
            }
        }
    }

    companion object {
        fun normalizeRepoId(input: String): String {
            var s = input.trim()
            s = s.removePrefix("https://huggingface.co/")
                .removePrefix("http://huggingface.co/")
                .removePrefix("huggingface.co/")
            val parts = s.split("/").filter { it.isNotBlank() }
            return if (parts.size >= 2) "${parts[0]}/${parts[1]}" else s
        }

        fun evaluateRamFit(
            fileSizeBytes: Long,
            totalRamBytes: Long,
            availableRamBytes: Long
        ): RamFitBadge {
            val estimatedRuntimeBytes = (fileSizeBytes * 1.25).toLong()
            return when {
                estimatedRuntimeBytes <= (availableRamBytes * 0.78).toLong() &&
                    estimatedRuntimeBytes <= (totalRamBytes * 0.45).toLong() -> RamFitBadge.FITS
                estimatedRuntimeBytes <= (totalRamBytes * 0.68).toLong() -> RamFitBadge.TIGHT
                else -> RamFitBadge.TOO_BIG
            }
        }

        fun parseRepoSearchJson(rawJson: String, isCactTab: Boolean): List<HubRepoSummary> {
            val arr = JSONArray(rawJson)
            val list = mutableListOf<HubRepoSummary>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { obj.optString("modelId") }
                if (id.isBlank()) continue
                val author = id.substringBefore('/', "community")
                val name = id.substringAfter('/', id)
                val downloads = obj.optLong("downloads", 0L)
                val likes = obj.optInt("likes", 0)
                val gated = obj.opt("gated")?.let { it != false && it != JSONObject.NULL } ?: false

                val tags = mutableListOf<String>()
                val tagsArr = obj.optJSONArray("tags")
                if (tagsArr != null) {
                    for (t in 0 until tagsArr.length()) {
                        tags.add(tagsArr.optString(t))
                    }
                }

                val slot = when {
                    id.contains("whistle", ignoreCase = true) ||
                        tags.any { it.contains("speech", true) || it.contains("asr", true) } -> ModelSlot.SPEECH
                    isCactTab || tags.any { it.contains("cactus-needle", true) } -> ModelSlot.ACTION
                    else -> ModelSlot.CHAT
                }

                list.add(
                    HubRepoSummary(
                        repoId = id,
                        author = author,
                        name = name,
                        downloads = downloads,
                        likes = likes,
                        gated = gated,
                        tags = tags,
                        primarySlot = slot
                    )
                )
            }
            return list
        }

        fun parseRepoFilesJson(
            repoId: String,
            rawJson: String,
            mem: DeviceMemoryProfile
        ): List<HubModelFile> {
            val obj = JSONObject(rawJson)
            val siblings = obj.optJSONArray("siblings") ?: JSONArray()
            val files = mutableListOf<HubModelFile>()
            val splitRegex = Regex("""^(.*)-\d{5}-of-\d{5}\.gguf$""", RegexOption.IGNORE_CASE)

            for (i in 0 until siblings.length()) {
                val sib = siblings.optJSONObject(i) ?: continue
                val rfilename = sib.optString("rfilename", "")
                val lower = rfilename.lowercase(Locale.US)
                if (!lower.endsWith(".cact") && !lower.endsWith(".gguf")) continue

                val lfsObj = sib.optJSONObject("lfs")
                val sizeBytes = lfsObj?.optLong("size", 0L)
                    ?: sib.optLong("size", 0L)
                val sha256 = lfsObj?.optString("oid", "").orEmpty()

                val slot = when {
                    lower.endsWith(".cact") && lower.contains("whistle") -> ModelSlot.SPEECH
                    lower.endsWith(".cact") -> ModelSlot.ACTION
                    else -> ModelSlot.CHAT
                }

                val quant = extractQuantizationTag(rfilename, slot)
                val splitMatch = splitRegex.find(rfilename)

                files.add(
                    HubModelFile(
                        repoId = repoId,
                        fileName = rfilename,
                        sizeBytes = sizeBytes,
                        sha256 = sha256,
                        quantization = quant,
                        slot = slot,
                        ramFit = evaluateRamFit(sizeBytes, mem.totalRamBytes, mem.availableRamBytes),
                        isSplitShard = splitMatch != null,
                        splitGroupPrefix = splitMatch?.groupValues?.getOrNull(1)
                    )
                )
            }
            return files.sortedBy { it.sizeBytes }
        }

        fun extractQuantizationTag(fileName: String, slot: ModelSlot): String {
            if (slot != ModelSlot.CHAT) return "CQ2-bit (.cact)"
            val upper = fileName.uppercase(Locale.US)
            val known = listOf(
                "Q4_K_M", "Q4_K_S", "Q5_K_M", "Q5_K_S", "Q6_K", "Q8_0",
                "Q4_0", "Q3_K_M", "Q2_K", "IQ4_XS", "F16", "BF16"
            )
            return known.firstOrNull { upper.contains(it) } ?: "GGUF"
        }

        private fun ensureOfficialCactusReposIncluded(existing: List<HubRepoSummary>): List<HubRepoSummary> {
            val official = listOf(
                HubRepoSummary(
                    repoId = "Cactus-Compute/needle3",
                    author = "Cactus-Compute",
                    name = "needle3",
                    downloads = 128_400L,
                    likes = 640,
                    gated = false,
                    tags = listOf("cactus-needle", "tool-calling", "extraction", "embeddings", "on-device"),
                    primarySlot = ModelSlot.ACTION,
                    description = "Needle 3 (8–29 MB): Laddered Simple Attention Network for on-device tool calling, structured extraction, and embeddings."
                ),
                HubRepoSummary(
                    repoId = "Cactus-Compute/whistle",
                    author = "Cactus-Compute",
                    name = "whistle",
                    downloads = 94_200L,
                    likes = 490,
                    gated = false,
                    tags = listOf("cactus-needle", "speech-to-text", "asr", "on-device"),
                    primarySlot = ModelSlot.SPEECH,
                    description = "Whistle (16.9 MB): Multilingual 7-language speech-to-text model running on the Needle CPU engine."
                )
            )
            val existingIds = existing.map { it.repoId.lowercase(Locale.US) }.toSet()
            return official.filter { it.repoId.lowercase(Locale.US) !in existingIds } + existing
        }
    }
}

class GatedRepoException(val repoId: String, val httpCode: Int) :
    Exception("Repository $repoId requires license acceptance or sign-in on Hugging Face (HTTP $httpCode)")
