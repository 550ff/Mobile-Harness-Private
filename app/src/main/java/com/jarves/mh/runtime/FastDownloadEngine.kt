package com.jarves.mh.runtime

import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.delay

/**
 * High-throughput resumable downloader with 256 KB buffered I/O, HTTP Range continuation,
 * exponential-backoff retries, and SHA-256 / SHA-512 verification.
 */
internal object FastDownloadEngine {
    const val BUFFER_SIZE_BYTES = 256 * 1024
    const val DEFAULT_CONNECT_TIMEOUT_MS = 15_000
    const val DEFAULT_READ_TIMEOUT_MS = 35_000
    const val DEFAULT_MAX_ATTEMPTS = 4

    data class Progress(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val bytesPerSecond: Long,
    )

    suspend fun downloadVerified(
        url: String,
        destination: File,
        expectedChecksum: String,
        algorithm: String = "SHA-256",
        maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
        onProgress: suspend (Progress) -> Unit = {},
    ): File {
        require(maxAttempts >= 1) { "maxAttempts must be at least 1" }
        destination.parentFile?.mkdirs()

        if (destination.isFile && digest(destination, algorithm).equals(expectedChecksum, ignoreCase = true)) {
            val size = destination.length()
            onProgress(Progress(size, size, 0L))
            return destination
        }

        val partial = File(destination.parentFile, "${destination.name}.part")
        var lastError: Throwable? = null

        for (attempt in 1..maxAttempts) {
            try {
                fetchOnce(
                    url = url,
                    partial = partial,
                    connectTimeoutMs = connectTimeoutMs,
                    readTimeoutMs = readTimeoutMs,
                    onProgress = onProgress,
                )
                val actual = digest(partial, algorithm)
                if (!actual.equals(expectedChecksum, ignoreCase = true)) {
                    partial.delete()
                    throw IOException("Checksum mismatch for ${destination.name}")
                }
                if (destination.exists()) destination.delete()
                if (!partial.renameTo(destination)) {
                    partial.copyTo(destination, overwrite = true)
                    partial.delete()
                }
                return destination
            } catch (error: Throwable) {
                lastError = error
                if (attempt < maxAttempts) {
                    val backoffMs = (1_000L shl (attempt - 1)).coerceAtMost(8_000L)
                    delay(backoffMs)
                }
            }
        }
        throw lastError ?: IOException("Download failed: $url")
    }

    private suspend fun fetchOnce(
        url: String,
        partial: File,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        onProgress: suspend (Progress) -> Unit,
    ) {
        val existingBytes = partial.takeIf(File::isFile)?.length() ?: 0L
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("Connection", "close")
            if (existingBytes > 0L) {
                setRequestProperty("Range", "bytes=$existingBytes-")
            }
        }
        try {
            val code = connection.responseCode
            if (code == 416 && existingBytes > 0L) {
                return
            }
            if (code !in 200..299) {
                throw IOException("HTTP $code")
            }
            val resuming = code == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L
            val contentLength = connection.contentLengthLong
            val totalBytes = when {
                resuming && contentLength > 0L -> existingBytes + contentLength
                contentLength > 0L -> contentLength
                else -> -1L
            }
            var downloaded = if (resuming) existingBytes else 0L
            var sampleBytes = downloaded
            var sampleTimeNs = System.nanoTime()
            var lastSpeed = 0L

            BufferedInputStream(connection.inputStream, BUFFER_SIZE_BYTES).use { input ->
                FileOutputStream(partial, resuming).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val nowNs = System.nanoTime()
                        val elapsedNs = nowNs - sampleTimeNs
                        if (elapsedNs >= 250_000_000L || (totalBytes > 0L && downloaded == totalBytes)) {
                            lastSpeed = if (elapsedNs > 0L) {
                                ((downloaded - sampleBytes).coerceAtLeast(0L) * 1_000_000_000L) / elapsedNs
                            } else {
                                lastSpeed
                            }
                            sampleBytes = downloaded
                            sampleTimeNs = nowNs
                            onProgress(Progress(downloaded, totalBytes, lastSpeed))
                        }
                    }
                    output.fd.sync()
                }
            }
            if (totalBytes > 0L && downloaded < totalBytes) {
                throw IOException("Interrupted at $downloaded / $totalBytes bytes")
            }
        } finally {
            connection.disconnect()
        }
    }

    fun sha256(file: File): String = digest(file, "SHA-256")

    fun digest(file: File, algorithm: String): String {
        val messageDigest = MessageDigest.getInstance(algorithm)
        BufferedInputStream(file.inputStream(), BUFFER_SIZE_BYTES).use { input ->
            val buffer = ByteArray(BUFFER_SIZE_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                messageDigest.update(buffer, 0, read)
            }
        }
        return messageDigest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
