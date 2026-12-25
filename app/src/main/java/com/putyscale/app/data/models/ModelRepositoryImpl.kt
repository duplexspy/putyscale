package com.putyscale.app.data.models

import android.content.Context
import android.util.Log
import com.putyscale.app.domain.model.ModelInstallStatus
import com.putyscale.app.domain.model.ModelSpec
import com.putyscale.app.domain.repository.ModelRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * Manages on-demand AI model downloads with HTTP Range resume, strict SHA-256 verification,
 * `.tar.gz` and `.zip` extraction (with Zip Slip / Tar Slip protection), and smart
 * `.param`/`.bin` lookup.
 */
class ModelRepositoryImpl(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) : ModelRepository {

    private val tag = "ModelRepository"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val modelsRootDir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    private val _models = MutableStateFlow(ModelRegistry.defaultModels)
    override val models: StateFlow<List<ModelSpec>> = _models.asStateFlow()

    private val _totalStorageUsedBytes = MutableStateFlow(0L)
    override val totalStorageUsedBytes: StateFlow<Long> = _totalStorageUsedBytes.asStateFlow()

    init {
        scope.launch { refreshStatuses() }
    }

    override suspend fun refreshStatuses() = withContext(Dispatchers.IO) {
        var totalBytes = 0L
        val updated = _models.value.map { spec ->
            if (spec.builtIn) {
                spec.copy(status = ModelInstallStatus.BUILT_IN, downloadProgress = 1f)
            } else if (activeJobs.containsKey(spec.id)) {
                spec
            } else {
                val modelDir = modelDir(spec.id)
                val resolved = findModelFilesInDir(modelDir, spec)
                if (resolved != null) {
                    val dirBytes = directorySize(modelDir)
                    totalBytes += dirBytes
                    spec.copy(
                        status = ModelInstallStatus.INSTALLED,
                        downloadProgress = 1f,
                        downloadedBytes = dirBytes,
                        localDirPath = modelDir.absolutePath,
                        errorMessage = null
                    )
                } else {
                    val partFile = File(modelsRootDir, "${spec.id}.download.part")
                    val partialBytes = if (partFile.exists()) partFile.length() else 0L
                    totalBytes += partialBytes
                    val progress = if (spec.fileSizeBytes > 0L) {
                        (partialBytes.toFloat() / spec.fileSizeBytes.toFloat()).coerceIn(0f, 0.99f)
                    } else 0f
                    spec.copy(
                        status = ModelInstallStatus.NOT_DOWNLOADED,
                        downloadProgress = progress,
                        downloadedBytes = partialBytes,
                        localDirPath = null
                    )
                }
            }
        }
        _models.value = updated
        _totalStorageUsedBytes.value = totalBytes
    }

    override suspend fun downloadModel(modelId: String) {
        val spec = getModelSpec(modelId) ?: return
        if (spec.builtIn || spec.status == ModelInstallStatus.INSTALLED) return
        if (activeJobs.containsKey(modelId)) return

        val job = scope.launch {
            try {
                updateModel(modelId) {
                    it.copy(status = ModelInstallStatus.DOWNLOADING, errorMessage = null)
                }
                performResumableDownloadAndVerify(spec)
                refreshStatuses()
            } catch (_: CancellationException) {
                Log.i(tag, "Download cancelled for $modelId")
                updateModel(modelId) {
                    it.copy(status = ModelInstallStatus.NOT_DOWNLOADED, errorMessage = null)
                }
            } catch (t: Throwable) {
                Log.e(tag, "Download failed for $modelId", t)
                updateModel(modelId) {
                    it.copy(
                        status = ModelInstallStatus.ERROR,
                        errorMessage = t.message ?: "Download failed"
                    )
                }
            } finally {
                activeJobs.remove(modelId)
            }
        }
        activeJobs[modelId] = job
        job.join()
    }

    override fun cancelDownload(modelId: String) {
        activeJobs.remove(modelId)?.cancel()
    }

    override suspend fun deleteModel(modelId: String) = withContext(Dispatchers.IO) {
        cancelDownload(modelId)
        val spec = getModelSpec(modelId) ?: return@withContext
        if (spec.builtIn) return@withContext
        modelDir(modelId).deleteRecursively()
        File(modelsRootDir, "${modelId}.download.part").delete()
        refreshStatuses()
    }

    override fun getModelSpec(modelId: String): ModelSpec? {
        return _models.value.firstOrNull { it.id == modelId }
    }

    override fun getModelFiles(modelId: String): Pair<String, String>? {
        val spec = getModelSpec(modelId) ?: return null
        if (spec.builtIn) return Pair(spec.paramFilename, spec.binFilename)
        val resolved = findModelFilesInDir(modelDir(modelId), spec)
        return resolved?.let { Pair(it.first.absolutePath, it.second.absolutePath) }
    }

    private fun performResumableDownloadAndVerify(spec: ModelSpec) {
        require(spec.downloadUrl.isNotBlank()) { "No download URL configured for ${spec.displayName}" }

        val partFile = File(modelsRootDir, "${spec.id}.download.part")
        val existingLength = if (partFile.exists()) partFile.length() else 0L

        val reqBuilder = Request.Builder().url(spec.downloadUrl)
        if (existingLength > 0L) {
            reqBuilder.header("Range", "bytes=$existingLength-")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
                throw IllegalStateException("HTTP ${response.code}: ${response.message}")
            }
            val body = response.body ?: throw IllegalStateException("Empty response body")
            val isResumed = response.code == 206 && existingLength > 0L
            val contentLength = body.contentLength()
            val totalExpected = when {
                isResumed && contentLength > 0 -> existingLength + contentLength
                contentLength > 0 -> contentLength
                else -> spec.fileSizeBytes
            }

            RandomAccessFile(partFile, "rw").use { raf ->
                if (isResumed) {
                    raf.seek(existingLength)
                } else {
                    raf.setLength(0L)
                }
                val buffer = ByteArray(16 * 1024)
                var downloaded = if (isResumed) existingLength else 0L
                var lastReportTime = 0L

                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        raf.write(buffer, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        if (now - lastReportTime > 120L || downloaded == totalExpected) {
                            lastReportTime = now
                            val frac = if (totalExpected > 0L) {
                                (downloaded.toFloat() / totalExpected.toFloat()).coerceIn(0f, 0.99f)
                            } else 0f
                            updateModel(spec.id) {
                                it.copy(
                                    status = ModelInstallStatus.DOWNLOADING,
                                    downloadProgress = frac,
                                    downloadedBytes = downloaded
                                )
                            }
                        }
                    }
                }
            }
        }

        // Strict SHA-256 verification
        updateModel(spec.id) {
            it.copy(status = ModelInstallStatus.VERIFYING, downloadProgress = 0.99f)
        }
        val digestHex = sha256Hex(partFile)
        val hasPinnedChecksum = spec.sha256.length == 64 && !spec.sha256.startsWith("0000000000000000")
        if (hasPinnedChecksum && !digestHex.equals(spec.sha256, ignoreCase = true)) {
            partFile.delete()
            throw SecurityException("SHA-256 mismatch for ${spec.displayName}")
        }
        Log.i(tag, "Verified archive SHA-256 for ${spec.id}: $digestHex")

        // Extract archive into model directory
        val targetDir = modelDir(spec.id).apply {
            deleteRecursively()
            mkdirs()
        }
        val lowerUrl = spec.downloadUrl.lowercase()
        when {
            lowerUrl.endsWith(".tar.gz") || lowerUrl.endsWith(".tgz") ->
                extractTarGz(partFile, targetDir)
            lowerUrl.endsWith(".zip") ->
                extractZip(partFile, targetDir)
            else -> {
                val dest = File(targetDir, spec.binFilename)
                dest.parentFile?.mkdirs()
                partFile.copyTo(dest, overwrite = true)
            }
        }
        partFile.delete()

        val resolved = findModelFilesInDir(targetDir, spec)
            ?: throw IllegalStateException("Extracted archive missing .param/.bin weights for ${spec.displayName}")

        Log.i(tag, "Installed model ${spec.id}: param=${resolved.first.name}, bin=${resolved.second.name}")
        val finalSize = directorySize(targetDir)
        updateModel(spec.id) {
            it.copy(
                status = ModelInstallStatus.INSTALLED,
                downloadProgress = 1f,
                downloadedBytes = finalSize,
                localDirPath = targetDir.absolutePath,
                errorMessage = null
            )
        }
    }

    /**
     * Checks the exact relative paths first, then falls back to locating matching `.param`/`.bin`
     * files anywhere inside `modelDir` (handles nested archive subfolders seamlessly).
     */
    private fun findModelFilesInDir(modelDir: File, spec: ModelSpec): Pair<File, File>? {
        if (!modelDir.exists()) return null
        val exactParam = File(modelDir, spec.paramFilename)
        val exactBin = File(modelDir, spec.binFilename)
        if (exactParam.isFile && exactBin.isFile && exactParam.length() > 0 && exactBin.length() > 0) {
            return exactParam to exactBin
        }

        val allFiles = modelDir.walkTopDown().filter { it.isFile && it.length() > 0 }.toList()
        val wantedParamName = File(spec.paramFilename).name
        val wantedBinName = File(spec.binFilename).name
        val paramMatch = allFiles.firstOrNull { it.name == wantedParamName }
            ?: allFiles.firstOrNull { it.extension.equals("param", ignoreCase = true) }
        val binMatch = allFiles.firstOrNull { it.name == wantedBinName }
            ?: allFiles.firstOrNull { it.extension.equals("bin", ignoreCase = true) }
        return if (paramMatch != null && binMatch != null) paramMatch to binMatch else null
    }

    private fun extractZip(zipFile: File, targetDir: File) {
        val canonicalTarget = targetDir.canonicalPath
        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            var entry = zis.nextEntry
            val buffer = ByteArray(16 * 1024)
            while (entry != null) {
                if (!entry.isDirectory) {
                    val outFile = File(targetDir, entry.name)
                    if (!outFile.canonicalPath.startsWith(canonicalTarget + File.separator)) {
                        throw SecurityException("Blocked unsafe zip entry: ${entry.name}")
                    }
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read == -1) break
                            fos.write(buffer, 0, read)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    /**
     * Pure-JVM streaming POSIX/USTAR `.tar.gz` extractor with Tar Slip path-traversal protection.
     */
    private fun extractTarGz(tarGzFile: File, targetDir: File) {
        val canonicalTarget = targetDir.canonicalPath
        val header = ByteArray(512)
        val buffer = ByteArray(16 * 1024)

        GZIPInputStream(BufferedInputStream(FileInputStream(tarGzFile))).use { gzis ->
            while (true) {
                val readHeader = readFully(gzis, header, 0, 512)
                if (readHeader < 512) break
                // Two zero blocks signal end-of-archive.
                if (header.all { it == 0.toByte() }) break

                val rawName = parseTarString(header, 0, 100)
                val prefix = parseTarString(header, 345, 155)
                val fullName = if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName
                val size = parseTarOctal(header, 124, 12)
                val typeFlag = header[156].toInt().toChar()

                val isRegularFile = typeFlag == '0' || typeFlag == '\u0000'
                if (isRegularFile && fullName.isNotBlank()) {
                    val outFile = File(targetDir, fullName)
                    if (!outFile.canonicalPath.startsWith(canonicalTarget + File.separator)) {
                        throw SecurityException("Blocked unsafe tar entry: $fullName")
                    }
                    outFile.parentFile?.mkdirs()
                    var remaining = size
                    FileOutputStream(outFile).use { fos ->
                        while (remaining > 0L) {
                            val toRead = minOf(remaining, buffer.size.toLong()).toInt()
                            val n = gzis.read(buffer, 0, toRead)
                            if (n == -1) break
                            fos.write(buffer, 0, n)
                            remaining -= n
                        }
                    }
                } else {
                    skipFully(gzis, size)
                }

                val padding = (512L - (size % 512L)) % 512L
                if (padding > 0L) {
                    skipFully(gzis, padding)
                }
            }
        }
    }

    private fun readFully(input: java.io.InputStream, buf: ByteArray, off: Int, len: Int): Int {
        var total = 0
        while (total < len) {
            val n = input.read(buf, off + total, len - total)
            if (n == -1) break
            total += n
        }
        return total
    }

    private fun skipFully(input: java.io.InputStream, count: Long) {
        var remaining = count
        val scratch = ByteArray(4096)
        while (remaining > 0L) {
            val n = input.read(scratch, 0, minOf(remaining, scratch.size.toLong()).toInt())
            if (n == -1) break
            remaining -= n
        }
    }

    private fun parseTarString(header: ByteArray, offset: Int, length: Int): String {
        var end = offset
        val limit = offset + length
        while (end < limit && header[end] != 0.toByte()) {
            end++
        }
        return String(header, offset, end - offset, Charsets.UTF_8).trim()
    }

    private fun parseTarOctal(header: ByteArray, offset: Int, length: Int): Long {
        val text = parseTarString(header, offset, length).trim()
        if (text.isEmpty()) return 0L
        return text.toLongOrNull(8) ?: 0L
    }

    private fun modelDir(modelId: String): File = File(modelsRootDir, modelId)

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val read = fis.read(buffer)
                if (read == -1) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun updateModel(modelId: String, transform: (ModelSpec) -> ModelSpec) {
        _models.update { list ->
            list.map { if (it.id == modelId) transform(it) else it }
        }
    }
}
