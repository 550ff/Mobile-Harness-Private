package com.jarves.mh.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.os.IBinder
import android.os.PowerManager
import android.system.Os
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jarves.mh.MainActivity
import com.jarves.mh.R
import com.jarves.mh.data.ApiKeyVault
import com.jarves.mh.data.AppPreferences
import com.jarves.mh.model.AgentKind
import com.jarves.mh.model.ProviderKind
import com.jarves.mh.model.ProviderProfile
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

enum class FreeLlmApiPhase { IDLE, INSTALLING, INSTALLED, STARTING, RUNNING, ERROR }

data class FreeLlmApiSnapshot(
    val phase: FreeLlmApiPhase = FreeLlmApiPhase.IDLE,
    val installed: Boolean = false,
    val running: Boolean = false,
    val message: String = "FreeLLMAPI is not installed",
    val error: String? = null,
)

sealed interface FreeLlmApiConnectResult {
    data class Connected(
        val keyMasked: String,
        val reusedExisting: Boolean,
        val profile: ProviderProfile,
    ) : FreeLlmApiConnectResult
    data class MissingKey(val reason: String) : FreeLlmApiConnectResult
    data class Failed(val reason: String) : FreeLlmApiConnectResult
}

object FreeLlmApiController {
    private val mutableSnapshot = MutableStateFlow(FreeLlmApiSnapshot())
    val snapshot: StateFlow<FreeLlmApiSnapshot> = mutableSnapshot.asStateFlow()

    /** Increments whenever FreeLLMAPI finishes auto-linking its unified key so the UI syncs live. */
    private val mutableAutoLinkRevision = MutableStateFlow(0L)
    val autoLinkRevision: StateFlow<Long> = mutableAutoLinkRevision.asStateFlow()

    private val startGeneration = AtomicLong(0L)
    @Volatile internal var lastErrorGeneration: Long = 0L
    @Volatile internal var gatewayProcess: Process? = null
    @Volatile internal var serviceActive: Boolean = false
    @Volatile internal var externalRunning: Boolean = false

    @Synchronized
    fun refresh(context: Context) {
        val installed = isInstalled(context)
        val running = gatewayProcess?.isAlive == true || externalRunning
        val current = mutableSnapshot.value
        val phase = when {
            running -> FreeLlmApiPhase.RUNNING
            serviceActive -> current.phase
            current.phase == FreeLlmApiPhase.ERROR -> FreeLlmApiPhase.ERROR
            installed -> FreeLlmApiPhase.INSTALLED
            else -> FreeLlmApiPhase.IDLE
        }
        mutableSnapshot.value = current.copy(
            phase = phase,
            installed = installed,
            running = running,
            message = when (phase) {
                FreeLlmApiPhase.IDLE -> "Install once inside Forge Studio — no Termux or subscription needed"
                FreeLlmApiPhase.INSTALLING -> current.message
                FreeLlmApiPhase.INSTALLED -> "Installed · ready to start"
                FreeLlmApiPhase.STARTING -> "Starting local gateway…"
                FreeLlmApiPhase.RUNNING -> "Running on this device · 127.0.0.1:3001"
                FreeLlmApiPhase.ERROR -> current.message
            },
            error = if (phase == FreeLlmApiPhase.ERROR) current.error else null,
        )
    }

    /** Call off the main thread (Dispatchers.IO) to detect a live gateway on 127.0.0.1:3001. */
    fun checkAndSyncHealth(context: Context): Boolean {
        val healthy = FreeLlmApiService.isGatewayHealthy()
        externalRunning = healthy && gatewayProcess?.isAlive != true
        if (healthy) {
            update(
                context,
                FreeLlmApiSnapshot(
                    phase = FreeLlmApiPhase.RUNNING,
                    installed = isInstalled(context),
                    running = true,
                    message = "Running on this device · 127.0.0.1:3001",
                ),
            )
        } else if (externalRunning) {
            externalRunning = false
            refresh(context)
        }
        return healthy
    }

    fun isInstalled(context: Context): Boolean {
        val home = File(context.filesDir, "freellmapi/freellmapi")
        val marker = runCatching { File(home, ".mobile-harness-version").readText().trim() }.getOrNull()
        return marker == FreeLlmApiRuntimeConfig.PINNED_COMMIT &&
            File(home, "server/dist/index.js").isFile &&
            File(home, "client/dist/index.html").isFile
    }

    /** Reads FreeLLMAPI's generated unified proxy key directly from its local SQLite DB. */
    fun readUnifiedApiKey(context: Context): String? {
        val dbFile = File(context.filesDir, FreeLlmApiRuntimeConfig.DB_RELATIVE_PATH)
        if (!dbFile.isFile || dbFile.length() <= 0L) return null
        return runCatching {
            SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY,
            ).use { db ->
                db.rawQuery(
                    "SELECT value FROM settings WHERE key = ? LIMIT 1",
                    arrayOf("unified_api_key"),
                ).use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    cursor.getString(0)?.trim()
                }
            }
        }.getOrNull()?.takeIf(FreeLlmApiRuntimeConfig::isValidUnifiedKey)
    }

    /** Retries briefly after startup so SQLite WAL creation/flush never causes a false miss. */
    suspend fun awaitUnifiedApiKey(
        context: Context,
        attempts: Int = 6,
        delayMs: Long = 350L,
    ): String? {
        repeat(attempts) { attempt ->
            readUnifiedApiKey(context)?.let { return it }
            if (attempt < attempts - 1) delay(delayMs)
        }
        return null
    }

    /** Checks whether the embedded FreeLLMAPI unified key is active in Custom API storage. */
    fun isAutoConnected(context: Context): Boolean {
        val key = readUnifiedApiKey(context) ?: return false
        val saved = runCatching { ApiKeyVault(context).get(ProviderKind.CUSTOM.name) }.getOrNull()
        return saved == key
    }

    /**
     * Imports FreeLLMAPI's unified API key into Android Keystore-backed storage and writes
     * an IPv4-normalized Custom API profile targeting `http://127.0.0.1:3001`.
     */
    fun autoConnectAgent(
        context: Context,
        modelOverride: String? = null,
        backgroundModelOverride: String? = null,
    ): FreeLlmApiConnectResult {
        val key = readUnifiedApiKey(context)
            ?: return FreeLlmApiConnectResult.MissingKey(
                "Start FreeLLMAPI once so it creates its unified key, then tap Auto-link.",
            )
        return runCatching {
            val vault = ApiKeyVault(context)
            val existing = vault.credentials(ProviderKind.CUSTOM.name).firstOrNull { it.secret == key }
            val reused = existing != null
            if (existing != null) {
                vault.activate(ProviderKind.CUSTOM.name, existing.id)
            } else {
                val created = vault.add(ProviderKind.CUSTOM.name, "FreeLLMAPI (Auto)", key)
                vault.activate(ProviderKind.CUSTOM.name, created.id)
            }
            val prefs = AppPreferences(context)
            val storedAgent = runCatching { AgentKind.valueOf(prefs.agentKind) }.getOrDefault(AgentKind.CLAUDE_CODE)
            val targetAgent = if (storedAgent == AgentKind.ANTIGRAVITY) AgentKind.CLAUDE_CODE else storedAgent
            val selectedModel = modelOverride?.trim()?.takeIf(String::isNotEmpty)
                ?: FreeLlmApiRuntimeConfig.DEFAULT_MODEL_ALIAS
            val selectedBackground = backgroundModelOverride?.trim()?.takeIf(String::isNotEmpty)
                ?: FreeLlmApiRuntimeConfig.DEFAULT_BACKGROUND_MODEL_ALIAS
            val profile = ProviderProfile(
                kind = ProviderKind.CUSTOM,
                baseUrl = FreeLlmApiRuntimeConfig.API_URL,
                model = selectedModel,
                hasSecret = true,
                dshApi = "anthropic-messages",
                backgroundModel = selectedBackground,
            )
            prefs.saveProvider(profile, targetAgent)
            mutableAutoLinkRevision.value += 1L
            FreeLlmApiConnectResult.Connected(maskKey(key), reused, profile)
        }.getOrElse { error ->
            FreeLlmApiConnectResult.Failed(error.message?.take(200) ?: "Could not save FreeLLMAPI key.")
        }
    }

    internal fun maskKey(key: String): String =
        if (key.length > 18) key.take(14) + "…" + key.takeLast(4) else "${FreeLlmApiRuntimeConfig.UNIFIED_KEY_PREFIX}…"

    @Synchronized
    internal fun prepareStartRequest(context: Context): Long {
        val generation = startGeneration.incrementAndGet()
        mutableSnapshot.value = FreeLlmApiSnapshot(
            phase = FreeLlmApiPhase.STARTING,
            installed = isInstalled(context),
            running = false,
            message = "Starting local gateway…",
            error = null,
        )
        return generation
    }

    @Synchronized
    internal fun recordError(context: Context, message: String, error: String, generation: Long = startGeneration.get()) {
        lastErrorGeneration = maxOf(lastErrorGeneration, generation)
        mutableSnapshot.value = FreeLlmApiSnapshot(
            phase = FreeLlmApiPhase.ERROR,
            installed = isInstalled(context),
            running = false,
            message = message,
            error = error,
        )
    }

    @Synchronized
    internal fun currentGeneration(): Long = startGeneration.get()

    internal fun update(context: Context, snapshot: FreeLlmApiSnapshot) {
        mutableSnapshot.value = snapshot.copy(installed = isInstalled(context))
    }
}

class FreeLlmApiService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var operationJob: Job? = null
    private var installProcess: Process? = null
    private var serverProcess: Process? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val workspace by lazy { File(filesDir, "freellmapi").apply { mkdirs() } }
    private val installer by lazy { RuntimeInstaller(this) }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        FreeLlmApiController.refresh(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopGateway()
            ACTION_INSTALL -> beginInstall(autoStart = intent.getBooleanExtra(EXTRA_AUTO_START, true))
            ACTION_START, null -> beginStart()
            else -> stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun beginInstall(autoStart: Boolean) {
        if (operationJob?.isActive == true || serverProcess?.isAlive == true) return
        startForeground(NOTIFICATION_ID, notification("Preparing FreeLLMAPI installation"))
        acquireWakeLock()
        FreeLlmApiController.serviceActive = true
        val generation = FreeLlmApiController.currentGeneration()
        FreeLlmApiController.update(
            this,
            FreeLlmApiSnapshot(phase = FreeLlmApiPhase.INSTALLING, message = "Checking the embedded Linux runtime…"),
        )
        operationJob = scope.launch {
            var installSucceeded = false
            try {
                check(installer.isInstalled()) {
                    "Install the Forge Studio Linux runtime first, then install FreeLLMAPI here."
                }
                val runtime = installer.installedRuntime()
                val script = File(workspace, ".mh-install-freellmapi.sh")
                assets.open("freellmapi/install.sh").use { input ->
                    script.outputStream().use { output -> input.copyTo(output) }
                }
                Os.chmod(script.absolutePath, 0b111101101)
                val log = File(workspace, "install.log")
                log.delete()
                val process = installer.process(
                    runtime.proot,
                    runtime.rootfs,
                    workspace,
                    emptyMap(),
                    listOf("/usr/bin/env", "bash", "/workspace/.mh-install-freellmapi.sh"),
                    emulateHardLinks = false,
                    outputFile = log,
                )
                installProcess = process
                FreeLlmApiController.update(
                    this@FreeLlmApiService,
                    FreeLlmApiSnapshot(
                        phase = FreeLlmApiPhase.INSTALLING,
                        message = "Downloading archive, installing packages, and building dashboard…",
                    ),
                )
                withTimeout(INSTALL_TIMEOUT_MS) {
                    while (process.isAlive && isActive) {
                        updateInstallNotification(log)
                        delay(1_000)
                    }
                }
                check(!process.isAlive) { "FreeLLMAPI installation was interrupted." }
                check(process.exitValue() == 0) {
                    "FreeLLMAPI installation failed. " + log.readFreeLlmApiTailText(1_200).takeLast(800)
                }
                check(FreeLlmApiController.isInstalled(this@FreeLlmApiService)) {
                    "FreeLLMAPI build finished but its server/dashboard files are incomplete."
                }
                log.delete()
                script.delete()
                installSucceeded = true
                FreeLlmApiController.update(
                    this@FreeLlmApiService,
                    FreeLlmApiSnapshot(
                        phase = FreeLlmApiPhase.INSTALLED,
                        installed = true,
                        message = if (autoStart) "Installed · booting gateway automatically…" else "Installed · ready to start",
                    ),
                )
                if (!autoStart) {
                    showResult("FreeLLMAPI installed", "The local gateway is ready. Start it from Home or Settings.")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                FreeLlmApiController.recordError(
                    this@FreeLlmApiService,
                    message = "Installation failed",
                    error = error.message?.take(500) ?: "Unknown installation error",
                    generation = generation,
                )
                showResult("FreeLLMAPI needs attention", error.message?.take(180) ?: "Installation failed")
            } finally {
                installProcess?.takeIf { it.isAlive }?.destroyForcibly()
                installProcess = null
                operationJob = null
                if (installSucceeded && autoStart) {
                    // Chain straight into gateway boot so installation is genuinely one-tap.
                    beginStart()
                } else {
                    FreeLlmApiController.serviceActive = false
                    FreeLlmApiController.refresh(this@FreeLlmApiService)
                    releaseWakeLock()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private fun beginStart() {
        if (serverProcess?.isAlive == true || operationJob?.isActive == true) return
        startForeground(NOTIFICATION_ID, notification("Starting local FreeLLMAPI gateway"))
        acquireWakeLock()
        FreeLlmApiController.serviceActive = true
        val generation = FreeLlmApiController.currentGeneration()
        FreeLlmApiController.update(
            this,
            FreeLlmApiSnapshot(phase = FreeLlmApiPhase.STARTING, message = "Starting local gateway…"),
        )
        operationJob = scope.launch {
            try {
                if (isGatewayHealthy()) {
                    FreeLlmApiController.externalRunning = true
                    runCatching {
                        FreeLlmApiController.awaitUnifiedApiKey(this@FreeLlmApiService)
                        if (!FreeLlmApiController.isAutoConnected(this@FreeLlmApiService) &&
                            ApiKeyVault(this@FreeLlmApiService).get(ProviderKind.CUSTOM.name).isNullOrBlank()
                        ) {
                            FreeLlmApiController.autoConnectAgent(this@FreeLlmApiService)
                        }
                    }
                    FreeLlmApiController.update(
                        this@FreeLlmApiService,
                        FreeLlmApiSnapshot(
                            phase = FreeLlmApiPhase.RUNNING,
                            installed = FreeLlmApiController.isInstalled(this@FreeLlmApiService),
                            running = true,
                            message = "Running on this device · 127.0.0.1:3001",
                        ),
                    )
                    updateRunningNotification()
                    while (isActive && isGatewayHealthy()) delay(3_000)
                    FreeLlmApiController.externalRunning = false
                    return@launch
                }

                check(FreeLlmApiController.isInstalled(this@FreeLlmApiService)) {
                    "Install FreeLLMAPI once from Home or Settings before starting the gateway."
                }
                val runtime = installer.installedRuntime()
                val encryptionKey = loadOrCreateEncryptionKey()
                val log = File(workspace, "server.log")
                log.delete()
                val launchScript = """
                    set -e
                    NODE_BIN="$(command -v node || true)"
                    if [ -z "${'$'}NODE_BIN" ] && [ -x /usr/local/bin/node ]; then NODE_BIN=/usr/local/bin/node; fi
                    if [ -z "${'$'}NODE_BIN" ]; then echo "Node.js binary not found in runtime" >&2; exit 127; fi
                    mkdir -p /workspace/data
                    chmod 700 /workspace/data 2>/dev/null || true
                    echo "[MH] Starting FreeLLMAPI with ${'$'}("${'$'}NODE_BIN" -v)"
                    exec "${'$'}NODE_BIN" /workspace/freellmapi/server/dist/index.js
                """.trimIndent()
                val process = installer.process(
                    runtime.proot,
                    runtime.rootfs,
                    workspace,
                    FreeLlmApiRuntimeConfig.serverEnvironment(encryptionKey),
                    listOf("/usr/bin/env", "bash", "-lc", launchScript),
                    emulateHardLinks = false,
                    outputFile = log,
                )
                serverProcess = process
                FreeLlmApiController.gatewayProcess = process
                FreeLlmApiController.externalRunning = false

                val startTime = System.currentTimeMillis()
                val ready = withTimeout(START_TIMEOUT_MS) {
                    while (isActive && process.isAlive) {
                        if (isHealthy()) return@withTimeout true
                        val elapsed = System.currentTimeMillis() - startTime
                        delay(
                            when {
                                elapsed < 10_000L -> 250L
                                elapsed < 30_000L -> 500L
                                else -> 1_000L
                            },
                        )
                    }
                    false
                }
                check(ready) {
                    val detail = log.readFreeLlmApiTailText(1_400).takeLast(900).ifBlank {
                        "The server exited before becoming ready."
                    }
                    "FreeLLMAPI did not start: $detail"
                }

                // Wait briefly for SQLite key creation/WAL flush, then auto-link if Custom API has no key yet.
                runCatching {
                    FreeLlmApiController.awaitUnifiedApiKey(this@FreeLlmApiService)
                    if (!FreeLlmApiController.isAutoConnected(this@FreeLlmApiService) &&
                        ApiKeyVault(this@FreeLlmApiService).get(ProviderKind.CUSTOM.name).isNullOrBlank()
                    ) {
                        FreeLlmApiController.autoConnectAgent(this@FreeLlmApiService)
                    }
                }
                FreeLlmApiController.update(
                    this@FreeLlmApiService,
                    FreeLlmApiSnapshot(
                        phase = FreeLlmApiPhase.RUNNING,
                        installed = true,
                        running = true,
                        message = "Running on this device · 127.0.0.1:3001",
                    ),
                )
                updateRunningNotification()
                while (isActive && process.isAlive) delay(1_500)
                if (isActive) {
                    val code = runCatching { process.exitValue() }.getOrDefault(-1)
                    val tail = log.readFreeLlmApiTailText(800).takeLast(400)
                    val errorDetail = if (tail.isNotBlank()) {
                        "FreeLLMAPI exited (code $code): $tail"
                    } else {
                        "FreeLLMAPI exited (code $code). Start it again from Home or Settings."
                    }
                    FreeLlmApiController.gatewayProcess = null
                    FreeLlmApiController.recordError(
                        this@FreeLlmApiService,
                        message = "Gateway stopped unexpectedly",
                        error = errorDetail,
                        generation = generation,
                    )
                    showResult("FreeLLMAPI stopped", "The gateway exited unexpectedly (code $code).")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                serverProcess?.takeIf { it.isAlive }?.destroyForcibly()
                serverProcess = null
                FreeLlmApiController.gatewayProcess = null
                FreeLlmApiController.externalRunning = false
                FreeLlmApiController.recordError(
                    this@FreeLlmApiService,
                    message = "Gateway failed to start",
                    error = error.message?.take(500) ?: "Unknown startup error",
                    generation = generation,
                )
                showResult("FreeLLMAPI needs attention", error.message?.take(180) ?: "Gateway failed to start")
            } finally {
                if (FreeLlmApiController.snapshot.value.phase != FreeLlmApiPhase.RUNNING) {
                    FreeLlmApiController.gatewayProcess = null
                    FreeLlmApiController.externalRunning = false
                    serverProcess = null
                    FreeLlmApiController.serviceActive = false
                    FreeLlmApiController.refresh(this@FreeLlmApiService)
                    releaseWakeLock()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private fun stopGateway() {
        operationJob?.cancel(CancellationException("Stopped by user"))
        installProcess?.takeIf { it.isAlive }?.destroyForcibly()
        serverProcess?.takeIf { it.isAlive }?.destroyForcibly()
        serverProcess = null
        installProcess = null
        FreeLlmApiController.gatewayProcess = null
        FreeLlmApiController.externalRunning = false
        FreeLlmApiController.serviceActive = false
        FreeLlmApiController.refresh(this)
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun loadOrCreateEncryptionKey(): String {
        val vault = ApiKeyVault(this)
        vault.get(FreeLlmApiRuntimeConfig.ENCRYPTION_KEY_STORAGE_ID)?.let { return it }
        val database = File(workspace, "data/freeapi.db")
        check(!database.isFile || database.length() == 0L) {
            "The FreeLLMAPI encryption key is missing but its database still exists. Refusing to replace it and lose saved credentials."
        }
        val bytes = ByteArray(32).also(SecureRandom()::nextBytes)
        val generated = bytes.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        vault.put(FreeLlmApiRuntimeConfig.ENCRYPTION_KEY_STORAGE_ID, generated)
        return vault.get(FreeLlmApiRuntimeConfig.ENCRYPTION_KEY_STORAGE_ID)
            ?: error("Could not persist the FreeLLMAPI encryption key in Android Keystore storage.")
    }

    private fun isHealthy(): Boolean = isGatewayHealthy()

    private fun updateInstallNotification(log: File) {
        val marker = log.readFreeLlmApiTailText(4096).lineSequence()
            .map(String::trim)
            .lastOrNull { it.startsWith("[MH]") }
            ?.removePrefix("[MH]")?.trim()
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_ID,
            notification(marker ?: "Installing FreeLLMAPI dependencies…"),
        )
    }

    private fun updateRunningNotification() {
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_ID,
            notification("Gateway running · 127.0.0.1:3001"),
        )
    }

    private fun notification(detail: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            201,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this,
            202,
            Intent(this, FreeLlmApiService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("FreeLLMAPI · Forge Studio")
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setContentIntent(openApp)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Stop", stop)
            .build()
    }

    private fun showResult(title: String, detail: String) {
        val result = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    203,
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        getSystemService(NotificationManager::class.java).notify(RESULT_NOTIFICATION_ID, result)
    }

    private fun ensureNotificationChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "FreeLLMAPI gateway",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = "Local FreeLLMAPI install and gateway status" },
        )
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "com.jarves.mh:freellmapi-gateway")
            .apply { acquire(MAX_WAKE_LOCK_MS) }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    override fun onDestroy() {
        installProcess?.takeIf { it.isAlive }?.destroyForcibly()
        serverProcess?.takeIf { it.isAlive }?.destroyForcibly()
        FreeLlmApiController.gatewayProcess = null
        FreeLlmApiController.externalRunning = false
        FreeLlmApiController.serviceActive = false
        FreeLlmApiController.refresh(this)
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_INSTALL = "com.jarves.mh.FREELLMAPI_INSTALL"
        const val ACTION_START = "com.jarves.mh.FREELLMAPI_START"
        const val ACTION_STOP = "com.jarves.mh.FREELLMAPI_STOP"
        const val EXTRA_AUTO_START = "auto_start_after_install"
        private const val CHANNEL_ID = "freellmapi-gateway"
        private const val NOTIFICATION_ID = 61
        private const val RESULT_NOTIFICATION_ID = 62
        private const val INSTALL_TIMEOUT_MS = 50L * 60L * 1000L
        private const val START_TIMEOUT_MS = 120_000L
        private const val MAX_WAKE_LOCK_MS = 6L * 60L * 60L * 1000L

        fun install(context: Context, autoStart: Boolean = true) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, FreeLlmApiService::class.java)
                    .setAction(ACTION_INSTALL)
                    .putExtra(EXTRA_AUTO_START, autoStart),
            )
        }

        fun start(context: Context) {
            FreeLlmApiController.prepareStartRequest(context.applicationContext)
            ContextCompat.startForegroundService(
                context,
                Intent(context, FreeLlmApiService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, FreeLlmApiService::class.java).setAction(ACTION_STOP))
        }

        suspend fun ensureRunning(context: Context) {
            val appContext = context.applicationContext
            if (isGatewayHealthy()) return
            FreeLlmApiController.refresh(appContext)
            check(FreeLlmApiController.isInstalled(appContext)) {
                "Embedded FreeLLMAPI is not installed. Tap Install on Home or open Settings → FreeLLMAPI."
            }
            val generation = FreeLlmApiController.prepareStartRequest(appContext)
            ContextCompat.startForegroundService(
                appContext,
                Intent(appContext, FreeLlmApiService::class.java).setAction(ACTION_START),
            )
            withTimeout(START_TIMEOUT_MS + 15_000L) {
                while (!isGatewayHealthy()) {
                    val current = FreeLlmApiController.snapshot.value
                    if (current.phase == FreeLlmApiPhase.ERROR &&
                        FreeLlmApiController.lastErrorGeneration >= generation
                    ) {
                        error(current.error ?: "FreeLLMAPI could not start.")
                    }
                    delay(400)
                }
            }
        }

        internal fun isGatewayHealthy(): Boolean = runCatching {
            val connection = URL(FreeLlmApiRuntimeConfig.API_URL + FreeLlmApiRuntimeConfig.HEALTH_PATH)
                .openConnection(Proxy.NO_PROXY) as HttpURLConnection
            connection.connectTimeout = 2_000
            connection.readTimeout = 2_500
            connection.useCaches = false
            connection.requestMethod = "GET"
            connection.setRequestProperty("Connection", "close")
            try {
                connection.responseCode in 200..299
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(false)
    }
}

private fun File.readFreeLlmApiTailText(maxBytes: Int): String = runCatching {
    if (!isFile || length() <= 0L) return@runCatching ""
    val bytes = minOf(length(), maxBytes.toLong()).toInt()
    RandomAccessFile(this, "r").use { file ->
        file.seek(file.length() - bytes)
        ByteArray(bytes).also(file::readFully).toString(Charsets.UTF_8)
    }
}.getOrDefault("")
