package com.jarves.mh.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.Locale

/**
 * Embedded loopback HTTP server + WebView preview for static web / PWA workspaces.
 * Lets users preview apps like Cadence instantly or open in Chrome for "Add to Home screen".
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun ForgeWebPreviewSheet(
    title: String,
    rootDir: File,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val server = remember(rootDir.absolutePath) { LocalStaticServer(rootDir).also { it.start() } }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(server) {
        onDispose {
            runCatching { webViewRef?.destroy() }
            server.stop()
        }
    }

    val url = server.baseUrl

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ForgeGlass.SheetBg,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(620.dp)
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        url.removePrefix("http://"),
                        fontSize = 11.sp,
                        color = ForgeGlass.Muted,
                    )
                }
                IconButton(onClick = { webViewRef?.reload() }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Refresh, "Reload", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open in browser", tint = Color.White, modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Close, "Close", tint = ForgeGlass.Muted, modifier = Modifier.size(18.dp))
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black)
                    .border(0.8.dp, ForgeGlass.Hairline, RoundedCornerShape(18.dp)),
            ) {
                if (url.isNotBlank()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                setBackgroundColor(android.graphics.Color.BLACK)
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.databaseEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.cacheMode = WebSettings.LOAD_DEFAULT
                                webViewClient = WebViewClient()
                                webChromeClient = WebChromeClient()
                                loadUrl(url)
                                webViewRef = this
                            }
                        },
                    )
                } else {
                    Text(
                        "Preview server unavailable",
                        color = ForgeGlass.Muted,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

private class LocalStaticServer(private val rootDir: File) {
    @Volatile private var running = false
    private var socket: ServerSocket? = null
    private var thread: Thread? = null
    var baseUrl: String = ""
        private set

    fun start() {
        runCatching {
            val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            socket = ss
            running = true
            baseUrl = "http://127.0.0.1:${ss.localPort}/"
            thread = Thread({
                while (running) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    Thread { handle(client) }.apply { isDaemon = true; start() }
                }
            }, "forge-web-preview").apply {
                isDaemon = true
                start()
            }
        }
    }

    fun stop() {
        running = false
        runCatching { socket?.close() }
        socket = null
        thread = null
    }

    private fun handle(client: Socket) {
        client.use { s ->
            runCatching {
                s.soTimeout = 5_000
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val rawPath = parts[1].substringBefore('?').substringBefore('#')
                val decoded = URLDecoder.decode(rawPath, "UTF-8").trimStart('/')
                val rel = if (decoded.isEmpty()) "index.html" else decoded
                val rootCanon = rootDir.canonicalFile
                var target = File(rootCanon, rel).canonicalFile
                if (!target.path.startsWith(rootCanon.path + File.separator) && target != rootCanon) {
                    sendStatus(s, "403 Forbidden", "Forbidden")
                    return
                }
                if (target.isDirectory) target = File(target, "index.html")
                if (!target.isFile) {
                    sendStatus(s, "404 Not Found", "Not found")
                    return
                }
                val bytes = target.readBytes()
                val mime = mimeType(target.extension.lowercase(Locale.US))
                val out = s.getOutputStream()
                val headers = "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: $mime\r\n" +
                    "Content-Length: ${bytes.size}\r\n" +
                    "Cache-Control: no-store\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(headers.toByteArray(Charsets.US_ASCII))
                out.write(bytes)
                out.flush()
            }
        }
    }

    private fun sendStatus(s: Socket, code: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val out = s.getOutputStream()
        val headers = "HTTP/1.1 $code\r\nContent-Type: text/plain\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    private fun mimeType(ext: String): String = when (ext) {
        "html", "htm" -> "text/html; charset=utf-8"
        "js", "mjs" -> "application/javascript; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "json", "webmanifest" -> "application/json; charset=utf-8"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "ico" -> "image/x-icon"
        "woff2" -> "font/woff2"
        "wasm" -> "application/wasm"
        else -> "application/octet-stream"
    }
}
