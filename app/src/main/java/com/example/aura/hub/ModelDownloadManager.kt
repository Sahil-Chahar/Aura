package com.example.aura.hub

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.aura.data.AuraDatabase
import com.example.aura.data.AuraPreferencesRepository
import com.example.aura.data.DownloadStatus
import com.example.aura.data.DownloadTaskEntity
import com.example.aura.data.InstalledModelEntity
import com.example.aura.data.ModelSlot
import com.example.aura.engine.AuraInferenceCoordinator
import com.example.aura.engine.llama.LlamaNativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

class ModelDownloadManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val database = AuraDatabase.getInstance(appContext)
    private val preferences = AuraPreferencesRepository(appContext)
    private val workManager = WorkManager.getInstance(appContext)

    val modelsDir: File
        get() = File(appContext.filesDir, "models").apply { mkdirs() }

    fun getAvailableDiskBytes(): Long {
        val stat = StatFs(modelsDir.absolutePath)
        return stat.availableBlocksLong * stat.blockSizeLong
    }

    suspend fun enqueueStarterPack(): Result<Unit> = withContext(Dispatchers.IO) {
        val needleFile = HubModelFile(
            repoId = "Cactus-Compute/needle3",
            fileName = "needle3.cact",
            sizeBytes = 29_360_128L,
            quantization = "CQ2-bit (.cact)",
            slot = ModelSlot.ACTION,
            ramFit = RamFitBadge.FITS
        )
        val whistleFile = HubModelFile(
            repoId = "Cactus-Compute/whistle",
            fileName = "whistle.cact",
            sizeBytes = 17_720_934L,
            quantization = "CQ2-bit (.cact)",
            slot = ModelSlot.SPEECH,
            ramFit = RamFitBadge.FITS
        )

        val r1 = enqueueDownload(needleFile)
        val r2 = enqueueDownload(whistleFile)
        if (r1.isFailure) return@withContext r1
        if (r2.isFailure) return@withContext r2
        Result.success(Unit)
    }

    suspend fun enqueueDownload(file: HubModelFile): Result<Unit> = withContext(Dispatchers.IO) {
        val availableBytes = getAvailableDiskBytes()
        val requiredWithHeadroom = (file.sizeBytes * 1.15).toLong()
        if (file.sizeBytes > 0 && availableBytes < requiredWithHeadroom) {
            val needMb = requiredWithHeadroom / (1024 * 1024)
            val freeMb = availableBytes / (1024 * 1024)
            return@withContext Result.failure(
                IllegalStateException("Insufficient storage: need ${needMb} MB (with 15% safety headroom), only ${freeMb} MB free.")
            )
        }

        val taskId = "${file.repoId.replace('/', '_')}_${file.fileName}"
        val slotDir = File(modelsDir, file.slot.name.lowercase(Locale.US)).apply { mkdirs() }
        val targetFile = File(slotDir, file.fileName)
        val partFile = File(slotDir, "${file.fileName}.part")

        val existingBytes = if (partFile.exists()) partFile.length() else 0L

        val taskEntity = DownloadTaskEntity(
            id = taskId,
            repoId = file.repoId,
            fileName = file.fileName,
            slot = file.slot.name,
            quantization = file.quantization,
            downloadUrl = file.downloadUrl,
            expectedSha256 = file.sha256,
            totalBytes = file.sizeBytes,
            downloadedBytes = existingBytes,
            speedBytesPerSec = 0L,
            etaSeconds = -1L,
            status = DownloadStatus.QUEUED.name,
            destinationPath = targetFile.absolutePath
        )

        database.modelDao().upsertDownloadTask(taskEntity)
        scheduleWorker(taskEntity)
        Result.success(Unit)
    }

    suspend fun pauseDownload(taskId: String) = withContext(Dispatchers.IO) {
        workManager.cancelUniqueWork("download_$taskId")
        val existing = database.modelDao().getDownloadTask(taskId) ?: return@withContext
        database.modelDao().upsertDownloadTask(
            existing.copy(
                status = DownloadStatus.PAUSED.name,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun resumeDownload(taskId: String) = withContext(Dispatchers.IO) {
        val existing = database.modelDao().getDownloadTask(taskId) ?: return@withContext
        val updated = existing.copy(
            status = DownloadStatus.QUEUED.name,
            errorMessage = null,
            updatedAt = System.currentTimeMillis()
        )
        database.modelDao().upsertDownloadTask(updated)
        scheduleWorker(updated)
    }

    suspend fun cancelAndDeleteDownload(taskId: String) = withContext(Dispatchers.IO) {
        workManager.cancelUniqueWork("download_$taskId")
        val existing = database.modelDao().getDownloadTask(taskId)
        if (existing != null) {
            File("${existing.destinationPath}.part").delete()
            File(existing.destinationPath).delete()
            database.modelDao().deleteDownloadTask(taskId)
        }
    }

    suspend fun deleteInstalledModel(model: InstalledModelEntity) = withContext(Dispatchers.IO) {
        val coordinator = AuraInferenceCoordinator.getInstance(appContext)
        if (model.slot == ModelSlot.CHAT.name && coordinator.chatEngine.activeModelPath == model.filePath) {
            coordinator.chatEngine.unload()
        }
        File(model.filePath).delete()
        database.modelDao().deleteInstalledModel(model.id)
    }

    suspend fun importLocalFileViaSaf(uri: Uri): Result<InstalledModelEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = appContext.contentResolver
            var displayName = "imported_model.gguf"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        displayName = cursor.getString(idx) ?: displayName
                    }
                }
            }

            val lower = displayName.lowercase(Locale.US)
            if (!lower.endsWith(".cact") && !lower.endsWith(".gguf")) {
                throw IllegalArgumentException("Only .cact or .gguf model files can be imported.")
            }

            val slot = when {
                lower.endsWith(".cact") && lower.contains("whistle") -> ModelSlot.SPEECH
                lower.endsWith(".cact") -> ModelSlot.ACTION
                else -> ModelSlot.CHAT
            }

            val slotDir = File(modelsDir, slot.name.lowercase(Locale.US)).apply { mkdirs() }
            val destFile = File(slotDir, displayName)

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 256 * 1024)
                }
            } ?: throw IllegalStateException("Could not open selected file stream.")

            val sha256 = computeSha256Hex(destFile)
            val quant = HuggingFaceHubApi.extractQuantizationTag(displayName, slot)

            var arch = if (slot == ModelSlot.CHAT) "gguf" else "cactus-san"
            var ctxLen = if (slot == ModelSlot.CHAT) 4096 else 2048
            var chatTmpl = ""

            if (slot == ModelSlot.CHAT) {
                val meta = LlamaNativeBridge.parseGgufHeaderJvm(destFile)
                if (meta != null && meta.valid) {
                    arch = meta.architecture
                    ctxLen = meta.contextLength
                    chatTmpl = meta.chatTemplate
                }
            }

            val modelId = "local_${UUID.randomUUID()}"
            val existingDefault = database.modelDao().getDefaultModelForSlot(slot.name)
            val isFirstForSlot = existingDefault == null

            val entity = InstalledModelEntity(
                id = modelId,
                repoId = "local/saf-import",
                fileName = displayName,
                slot = slot.name,
                filePath = destFile.absolutePath,
                sizeBytes = destFile.length(),
                sha256 = sha256,
                architecture = arch,
                quantization = quant,
                contextLength = ctxLen,
                chatTemplate = chatTmpl,
                isDefault = isFirstForSlot
            )
            database.modelDao().insertInstalledModel(entity)
            if (isFirstForSlot) {
                database.modelDao().setDefaultModelForSlot(slot.name, entity.id)
                AuraInferenceCoordinator.getInstance(appContext).warmStartCompactModels()
            }
            entity
        }
    }

    private suspend fun scheduleWorker(task: DownloadTaskEntity) {
        val prefs = preferences.getSnapshot()
        val networkType = if (prefs.wifiOnlyDownloads) {
            NetworkType.UNMETERED
        } else {
            NetworkType.CONNECTED
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .build()

        val inputData = Data.Builder()
            .putString(ModelDownloadWorker.KEY_TASK_ID, task.id)
            .build()

        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(constraints)
            .setInputData(inputData)
            .addTag("aura_model_download")
            .build()

        workManager.enqueueUniqueWork(
            "download_${task.id}",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    companion object {
        fun buildRangeHeader(existingBytes: Long): String? {
            return if (existingBytes > 0L) "bytes=$existingBytes-" else null
        }

        fun computeSha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val read = fis.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

class ModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val database = AuraDatabase.getInstance(appContext)
    private val preferences = AuraPreferencesRepository(appContext)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return@withContext Result.failure()
        val task = database.modelDao().getDownloadTask(taskId) ?: return@withContext Result.failure()

        ensureNotificationChannel()
        setForegroundAsync(createForegroundInfo(task.fileName, 0))

        val targetFile = File(task.destinationPath)
        targetFile.parentFile?.mkdirs()
        val partFile = File("${task.destinationPath}.part")

        var existingBytes = if (partFile.exists()) partFile.length() else 0L

        val reqBuilder = Request.Builder()
            .url(task.downloadUrl)
            .get()

        val token = preferences.getHuggingFaceToken()
        if (!token.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }

        ModelDownloadManager.buildRangeHeader(existingBytes)?.let { rangeHeader ->
            reqBuilder.header("Range", rangeHeader)
        }

        try {
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                if (response.code == 401 || response.code == 403) {
                    markTaskFailed(taskId, "Gated model (HTTP ${response.code}): Sign in to Hugging Face and accept repo license.")
                    return@withContext Result.failure()
                }

                if (!response.isSuccessful && response.code != 416) {
                    markTaskFailed(taskId, "HTTP ${response.code}: ${response.message}")
                    return@withContext Result.retry()
                }

                val isPartial = response.code == 206
                if (!isPartial && response.code == 200) {
                    existingBytes = 0L
                }

                val body = response.body ?: run {
                    markTaskFailed(taskId, "Empty response body")
                    return@withContext Result.failure()
                }

                val contentLength = body.contentLength()
                val totalBytes = when {
                    contentLength > 0 && isPartial -> existingBytes + contentLength
                    contentLength > 0 -> contentLength
                    else -> task.totalBytes
                }

                database.modelDao().updateDownloadProgress(
                    taskId = taskId,
                    downloadedBytes = existingBytes,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    status = DownloadStatus.DOWNLOADING.name
                )

                RandomAccessFile(partFile, "rw").use { raf ->
                    raf.seek(existingBytes)
                    body.byteStream().use { input ->
                        val buffer = ByteArray(128 * 1024)
                        var bytesDownloaded = existingBytes
                        var lastReportTime = System.currentTimeMillis()
                        var bytesAtLastReport = existingBytes

                        while (!isStopped) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            raf.write(buffer, 0, read)
                            bytesDownloaded += read

                            val now = System.currentTimeMillis()
                            val elapsedMs = now - lastReportTime
                            if (elapsedMs >= 500L) {
                                val deltaBytes = bytesDownloaded - bytesAtLastReport
                                val speedBps = if (elapsedMs > 0) (deltaBytes * 1000L) / elapsedMs else 0L
                                val remaining = (totalBytes - bytesDownloaded).coerceAtLeast(0L)
                                val etaSec = if (speedBps > 0) remaining / speedBps else -1L

                                database.modelDao().updateDownloadProgress(
                                    taskId = taskId,
                                    downloadedBytes = bytesDownloaded,
                                    speedBytesPerSec = speedBps,
                                    etaSeconds = etaSec,
                                    status = DownloadStatus.DOWNLOADING.name
                                )

                                val pct = if (totalBytes > 0) ((bytesDownloaded * 100) / totalBytes).toInt() else 0
                                setForegroundAsync(createForegroundInfo(task.fileName, pct))

                                lastReportTime = now
                                bytesAtLastReport = bytesDownloaded
                            }
                        }
                    }
                }

                if (isStopped) {
                    return@withContext Result.success()
                }

                // Verify SHA-256 if provided by Hugging Face LFS
                database.modelDao().updateDownloadProgress(
                    taskId = taskId,
                    downloadedBytes = partFile.length(),
                    speedBytesPerSec = 0L,
                    etaSeconds = 0L,
                    status = DownloadStatus.VERIFYING.name
                )

                val computedSha = ModelDownloadManager.computeSha256Hex(partFile)
                if (task.expectedSha256.isNotBlank() &&
                    !task.expectedSha256.equals(computedSha, ignoreCase = true)
                ) {
                    partFile.delete()
                    markTaskFailed(taskId, "SHA-256 mismatch (expected ${task.expectedSha256.take(8)}…, got ${computedSha.take(8)}…)")
                    return@withContext Result.failure()
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                var arch = if (task.slot == ModelSlot.CHAT.name) "gguf" else "cactus-san"
                var ctxLen = if (task.slot == ModelSlot.CHAT.name) 4096 else 2048
                var chatTmpl = ""
                if (task.slot == ModelSlot.CHAT.name) {
                    val meta = LlamaNativeBridge.parseGgufHeaderJvm(targetFile)
                    if (meta != null && meta.valid) {
                        arch = meta.architecture
                        ctxLen = meta.contextLength
                        chatTmpl = meta.chatTemplate
                    }
                }

                val existingDefault = database.modelDao().getDefaultModelForSlot(task.slot)
                val shouldMakeDefault = existingDefault == null

                val installed = InstalledModelEntity(
                    id = task.id,
                    repoId = task.repoId,
                    fileName = task.fileName,
                    slot = task.slot,
                    filePath = targetFile.absolutePath,
                    sizeBytes = targetFile.length(),
                    sha256 = computedSha,
                    architecture = arch,
                    quantization = task.quantization,
                    contextLength = ctxLen,
                    chatTemplate = chatTmpl,
                    isDefault = shouldMakeDefault
                )

                database.modelDao().insertInstalledModel(installed)
                if (shouldMakeDefault) {
                    database.modelDao().setDefaultModelForSlot(task.slot, installed.id)
                }

                database.modelDao().updateDownloadProgress(
                    taskId = taskId,
                    downloadedBytes = targetFile.length(),
                    speedBytesPerSec = 0L,
                    etaSeconds = 0L,
                    status = DownloadStatus.COMPLETED.name
                )

                AuraInferenceCoordinator.getInstance(applicationContext).warmStartCompactModels()
                Result.success()
            }
        } catch (e: Exception) {
            markTaskFailed(taskId, e.message ?: "Network error during download")
            Result.retry()
        }
    }

    private suspend fun markTaskFailed(taskId: String, errorMsg: String) {
        val current = database.modelDao().getDownloadTask(taskId) ?: return
        database.modelDao().upsertDownloadTask(
            current.copy(
                status = DownloadStatus.FAILED.name,
                errorMessage = errorMsg,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun ensureNotificationChannel() {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            applicationContext.getString(R.string.notification_channel_downloads),
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)
    }

    private fun createForegroundInfo(fileName: String, progressPercent: Int): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Downloading $fileName")
            .setContentText("$progressPercent% complete")
            .setProgress(100, progressPercent.coerceIn(0, 100), progressPercent <= 0)
            .setOngoing(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
        private const val CHANNEL_ID = "aura_model_downloads"
        private const val NOTIFICATION_ID = 4102
    }
}
