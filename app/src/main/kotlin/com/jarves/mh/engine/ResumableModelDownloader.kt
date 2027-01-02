package com.jarves.mh.engine

import com.jarves.mh.model.LocalModelSpec
import com.jarves.mh.model.ModelDownloadProgress
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Resumable HTTP Range model downloader (256 KB buffer) writing directly to app-private storage.
 * Never runs when Air-Gap Mode is enabled.
 */
object ResumableModelDownloader {
    private const val BUFFER_BYTES = 256 * 1024
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 45_000

    suspend fun download(
        spec: LocalModelSpec,
        destination: File,
        onProgress: (ModelDownloadProgress) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        require(spec.downloadUrl.startsWith("https://")) { "Model URL must use HTTPS" }
        destination.parentFile?.mkdirs()

        val partial = File(destination.parentFile, "${destination.name}.part")
        val existing = partial.takeIf(File::isFile)?.length() ?: 0L

        val conn = (URL(spec.downloadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("User-Agent", "AuraLocalAI-Android/3.0")
            if (existing > 0L) {
                setRequestProperty("Range", "bytes=$existing-")
            }
        }

        try {
            val code = conn.responseCode
            if (code == 416 && existing > 0L) {
                finalizeFile(partial, destination)
                val size = destination.length()
                onProgress(ModelDownloadProgress(spec.id, size, size, 0L, active = false))
                return@withContext destination
            }
            if (code == 401 || code == 403) {
                throw IOException("Access denied (HTTP $code). Use an ungated model or import the file locally.")
            }
            if (code !in 200..299) {
                throw IOException("Download failed (HTTP $code)")
            }

            val resuming = code == HttpURLConnection.HTTP_PARTIAL && existing > 0L
            val contentLength = conn.contentLengthLong
            val totalBytes = when {
                resuming && contentLength > 0L -> existing + contentLength
                contentLength > 0L -> contentLength
                else -> spec.expectedSizeBytes
            }

            var downloaded = if (resuming) existing else 0L
            var sampleBytes = downloaded
            var sampleTimeNs = System.nanoTime()
            var speedBps = 0L

            onProgress(ModelDownloadProgress(spec.id, downloaded, totalBytes, 0L, active = true))

            conn.inputStream.use { input ->
                FileOutputStream(partial, resuming).use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read

                        val nowNs = System.nanoTime()
                        val elapsedNs = nowNs - sampleTimeNs
                        if (elapsedNs >= 350_000_000L || (totalBytes > 0L && downloaded >= totalBytes)) {
                            speedBps = if (elapsedNs > 0L) {
                                ((downloaded - sampleBytes).coerceAtLeast(0L) * 1_000_000_000L) / elapsedNs
                            } else {
                                speedBps
                            }
                            sampleBytes = downloaded
                            sampleTimeNs = nowNs
                            onProgress(ModelDownloadProgress(spec.id, downloaded, totalBytes, speedBps, active = true))
                        }
                    }
                    output.flush()
                }
            }

            if (totalBytes > 0L && downloaded < (totalBytes * 0.95).toLong()) {
                throw IOException("Download interrupted (${ModelCatalog.formatBytes(downloaded)} / ${ModelCatalog.formatBytes(totalBytes)}). Tap Download to resume.")
            }

            finalizeFile(partial, destination)
            val finalSize = destination.length()
            onProgress(ModelDownloadProgress(spec.id, finalSize, finalSize, speedBps, active = false))
            destination
        } finally {
            conn.disconnect()
        }
    }

    private fun finalizeFile(partial: File, destination: File) {
        if (destination.exists()) destination.delete()
        if (!partial.renameTo(destination)) {
            partial.copyTo(destination, overwrite = true)
            partial.delete()
        }
    }
}
