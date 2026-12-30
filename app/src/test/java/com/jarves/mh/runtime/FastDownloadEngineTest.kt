package com.jarves.mh.runtime

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class FastDownloadEngineTest {
    @Test
    fun retriesTruncatedDownloadAndResumesWithRangeHeader() = runBlocking {
        val payload = ByteArray(16_384) { (it % 251).toByte() }
        val expectedHash = sha256(payload)
        val requests = AtomicInteger(0)
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (requests.get() < 2) {
                runCatching {
                    server.accept().use { socket ->
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                        var rangeStart = 0
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            if (line.startsWith("Range:", ignoreCase = true)) {
                                rangeStart = line.substringAfter("bytes=").substringBefore('-').trim().toIntOrNull() ?: 0
                            }
                        }
                        val out = socket.getOutputStream()
                        val attempt = requests.incrementAndGet()
                        if (attempt == 1) {
                            // Claim full size, drop halfway to simulate flaky mobile network.
                            val headers = "HTTP/1.1 200 OK\r\nContent-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
                            out.write(headers.toByteArray(Charsets.US_ASCII))
                            out.write(payload, 0, 4_096)
                            out.flush()
                        } else {
                            val remaining = payload.size - rangeStart
                            val headers = "HTTP/1.1 206 Partial Content\r\n" +
                                "Content-Range: bytes $rangeStart-${payload.lastIndex}/${payload.size}\r\n" +
                                "Content-Length: $remaining\r\nConnection: close\r\n\r\n"
                            out.write(headers.toByteArray(Charsets.US_ASCII))
                            out.write(payload, rangeStart, remaining)
                            out.flush()
                        }
                    }
                }
            }
        }.apply { isDaemon = true; start() }

        val tempDir = Files.createTempDirectory("fast-dl-test").toFile()
        try {
            val dest = File(tempDir, "bundle.bin")
            val downloaded = FastDownloadEngine.downloadVerified(
                url = "http://127.0.0.1:${server.localPort}/bundle.bin",
                destination = dest,
                expectedChecksum = expectedHash,
                maxAttempts = 3,
            )
            assertEquals(2, requests.get())
            assertArrayEquals(payload, downloaded.readBytes())
        } finally {
            server.close()
            serverThread.join(2_000)
            tempDir.deleteRecursively()
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
