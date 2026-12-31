package com.jarves.mh.runtime

import android.content.Context
import android.os.StatFs
import android.system.Os
import com.jarves.mh.BuildConfig
import com.jarves.mh.model.AgentKind
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream

internal data class ForgeBundleSpec(
    val id: String,
    val label: String,
    val fileName: String,
    val sha256: String,
    val sizeBytes: Long,
)

internal enum class ForgeInstallPhase { IDLE, DOWNLOADING, EXTRACTING, DONE, ERROR }

internal data class ForgeInstallSnapshot(
    val phase: ForgeInstallPhase = ForgeInstallPhase.IDLE,
    val activeTarget: String = "",
    val stageLabel: String = "",
    val fraction: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val error: String? = null,
)

internal data class ForgeRuntimeState(
    val coreReady: Boolean = false,
    val agyReady: Boolean = false,
    val agyVersion: String = "",
    val agyUpdateNeeded: Boolean = false,
    val claudeReady: Boolean = false,
    val dshReady: Boolean = false,
    val freeStorageBytes: Long = 0L,
)

/**
 * High-speed runtime & agent installer:
 * - Installs official Antigravity CLI 1.5.20 directly (fixes old 1.1.27 chat failures).
 * - Downloads Core + Agent bundles in parallel with 256 KB HTTP Range resume.
 * - Verifies SHA-256 / SHA-512 checksums.
 * - Lexical path validation permits Ubuntu guest-absolute symlinks safely.
 * - Provides direct `agy models` sync & universal parser for Google AI Pro / newer models.
 */
internal object ForgeRuntimeManager {
    private const val RELEASE_BASE =
        "https://github.com/techjarves/Mobile-Harness/releases/download/runtime-2026.09.4"
    private const val ROOTFS_VERSION = "ubuntu-20.04.5-arm64"
    private const val CORE_TOOLS_VERSION = "core-bundle-2026.09.5"
    private const val LEGACY_CORE_TOOLS_VERSION = "core-bundle-2026.09.4"

    const val AGY_MINIMUM_VERSION = "1.5.20"
    private const val AGY_OFFICIAL_URL =
        "https://storage.googleapis.com/antigravity-public/antigravity-cli/1.5.20-6722198040346624/linux-arm/cli_linux_arm64.tar.gz"
    private const val AGY_OFFICIAL_SHA512 =
        "03b1ead36217ab57eb10ab7ddeb2957133da12011b8b579786419a35c51a94757a66240af2cbd0e6de20a29020f9c8447d46baf8e812330f3f351e247f3755df"
    const val AGY_OFFICIAL_BYTES = 94_461_381L

    private const val CLAUDE_VERSION = "2.1.316"
    private const val DSH_VERSION = "2026.09.1"

    val CORE_BUNDLE = ForgeBundleSpec(
        id = "core",
        label = "CORE",
        fileName = "pocketdev-core-arm64-2026.09.5.tar.zst",
        sha256 = "df0cf7251c74f82d424231e3804114a4ca66b16130eea9abab11e220dc7ac012",
        sizeBytes = 72_185_773L,
    )

    val AGY_SPEC = ForgeBundleSpec(
        id = "agy",
        label = "AGY",
        fileName = "antigravity-$AGY_MINIMUM_VERSION-linux-arm64.tar.gz",
        sha256 = "",
        sizeBytes = AGY_OFFICIAL_BYTES,
    )

    val CLAUDE_BUNDLE = ForgeBundleSpec(
        id = "claude",
        label = "CLAUDE",
        fileName = "pocketdev-claude-arm64-2026.11.1.tar.zst",
        sha256 = "26316a6481983e5f42d362b4b6fdfa0441a1c27e9ddc74eb33fd4fcbba4fe3eb",
        sizeBytes = 116_997_995L,
    )

    val DSH_BUNDLE = ForgeBundleSpec(
        id = "dsh",
        label = "DSH",
        fileName = "pocketdev-dsh-arm64-2026.09.1.tar.zst",
        sha256 = "88e6a23ba74e1cd74a2c923b7e0d6bd78ba4b7e5f8a9b649f12bf4ffe158cce5",
        sizeBytes = 27_752_194L,
    )

    private val busy = AtomicBoolean(false)

    private val mutableInstallState = MutableStateFlow(ForgeInstallSnapshot())
    val installState: StateFlow<ForgeInstallSnapshot> = mutableInstallState.asStateFlow()

    private val mutableRuntimeState = MutableStateFlow(ForgeRuntimeState())
    val runtimeState: StateFlow<ForgeRuntimeState> = mutableRuntimeState.asStateFlow()

    fun releaseUrlFor(bundle: ForgeBundleSpec): String {
        val base = BuildConfig.RUNTIME_RELEASE_BASE_URL.ifBlank { RELEASE_BASE }.trimEnd('/')
        return "$base/${bundle.fileName}"
    }

    internal fun isBelowAntigravityMinimum(version: String): Boolean {
        val trimmed = version.trim()
        if (trimmed.isEmpty()) return true
        fun parts(value: String) = Regex("\\d+").findAll(value).mapNotNull { it.value.toIntOrNull() }.toList()
        val minParts = parts(AGY_MINIMUM_VERSION)
        val curParts = parts(trimmed)
        if (curParts.isEmpty()) return true
        repeat(maxOf(minParts.size, curParts.size)) { i ->
            val cmp = minParts.getOrElse(i) { 0 }.compareTo(curParts.getOrElse(i) { 0 })
            if (cmp != 0) return cmp > 0
        }
        return false
    }

    internal fun parseAgyModelIds(output: String): List<String> {
        val idPattern = Regex("[a-z0-9][a-z0-9._-]*[a-z0-9]")
        val parenPattern = Regex("\\(([a-z0-9][a-z0-9._-]*[a-z0-9])\\)")
        return output.lineSequence()
            .map { it.trim().trimStart('*', '-', '•', '>', '·', ' ', '\t').trim() }
            .filter { it.isNotEmpty() && !it.endsWith(":") && !it.startsWith("error", ignoreCase = true) }
            .mapNotNull { line ->
                parenPattern.find(line)?.groupValues?.get(1)?.takeIf { it.contains('-') }
                    ?: line.split(Regex("\\s+"), limit = 2).first().takeIf { tok ->
                        idPattern.matches(tok) && tok.contains('-')
                    }
            }
            .distinct()
            .toList()
    }

    fun inspect(context: Context): ForgeRuntimeState {
        val filesDir = context.filesDir
        val rootfs = File(filesDir, "runtime/ubuntu")
        val proot = File(context.applicationInfo.nativeLibraryDir, "libproot.so")
        val coreTools = File(rootfs, ".pocket-core-tools-version").readTextSafe()
        val legacyTools = File(rootfs, ".pocket-language-tools-version").readTextSafe()
        val coreOk = proot.canExecute() &&
            File(rootfs, "usr/bin/bash").exists() &&
            File(rootfs, ".pocket-rootfs-version").readTextSafe() == ROOTFS_VERSION &&
            File(rootfs, "usr/local/bin/node").exists() &&
            File(rootfs, "usr/bin/git").exists() &&
            File(rootfs, ".pocket-runtime-ready").exists() &&
            (coreTools in setOf(CORE_TOOLS_VERSION, LEGACY_CORE_TOOLS_VERSION) ||
                legacyTools == "node-v24.19.0-python3-v1")

        val installedAgyVer = File(rootfs, ".pocket-agy-version").readTextSafe().orEmpty()
        val agyBinaryOk = coreOk && File(rootfs, "root/.local/bin/agy").canExecute()
        val agyNeedsUpgrade = agyBinaryOk && isBelowAntigravityMinimum(installedAgyVer)
        val agyOk = agyBinaryOk && !agyNeedsUpgrade

        val claudeOk = coreOk &&
            File(rootfs, "usr/local/bin/claude").canExecute() &&
            !File(rootfs, ".pocket-claude-version").readTextSafe().isNullOrBlank()

        val dshOk = coreOk &&
            File(rootfs, "usr/local/lib/dsh/node_modules/.bin/dsh").isFile &&
            !File(rootfs, ".pocket-dsh-version").readTextSafe().isNullOrBlank()

        val freeBytes = runCatching { StatFs(filesDir.absolutePath).availableBytes }.getOrDefault(0L)
        return ForgeRuntimeState(
            coreReady = coreOk,
            agyReady = agyOk,
            agyVersion = installedAgyVer,
            agyUpdateNeeded = agyNeedsUpgrade,
            claudeReady = claudeOk,
            dshReady = dshOk,
            freeStorageBytes = freeBytes,
        ).also { mutableRuntimeState.value = it }
    }

    fun clearError() {
        if (mutableInstallState.value.phase == ForgeInstallPhase.ERROR) {
            mutableInstallState.value = ForgeInstallSnapshot()
        }
    }

    suspend fun setupCoreAndAgent(
        context: Context,
        agent: AgentKind,
    ): Result<ForgeRuntimeState> = withContext(Dispatchers.IO) {
        if (!busy.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("Install already running"))
        }
        val appContext = context.applicationContext
        val runtimeDir = File(appContext.filesDir, "runtime").apply { mkdirs() }
        val rootfs = File(runtimeDir, "ubuntu")
        val downloads = File(appContext.cacheDir, "runtime-downloads").apply { mkdirs() }
        val targetId = agent.stableId
        try {
            val current = inspect(appContext)
            val needCore = !current.coreReady
            val agentBundle = specFor(agent)
            val needAgent = !isAgentReady(current, agent)

            if (!needCore && !needAgent) {
                mutableInstallState.value = ForgeInstallSnapshot(
                    phase = ForgeInstallPhase.DONE,
                    activeTarget = targetId,
                    stageLabel = "READY",
                    fraction = 1f,
                )
                return@withContext Result.success(current)
            }

            val totalBytes = (if (needCore) CORE_BUNDLE.sizeBytes else 0L) +
                (if (needAgent) agentBundle.sizeBytes else 0L)
            val coreDownloaded = AtomicLong(0L)
            val agentDownloaded = AtomicLong(0L)
            val coreSpeed = AtomicLong(0L)
            val agentSpeed = AtomicLong(0L)

            fun emitDownload(stage: String) {
                val sum = (coreDownloaded.get() + agentDownloaded.get()).coerceAtMost(totalBytes)
                val ratio = if (totalBytes > 0L) (sum.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                mutableInstallState.value = ForgeInstallSnapshot(
                    phase = ForgeInstallPhase.DOWNLOADING,
                    activeTarget = targetId,
                    stageLabel = stage,
                    fraction = (ratio * 0.80f).coerceIn(0f, 0.80f),
                    downloadedBytes = sum,
                    totalBytes = totalBytes,
                    bytesPerSecond = coreSpeed.get() + agentSpeed.get(),
                )
            }

            emitDownload(if (needCore && needAgent) "SYNC" else if (needCore) "CORE" else agentBundle.label)

            val (coreArchive, agentFile) = coroutineScope {
                val coreJob = if (needCore) {
                    async {
                        obtainBundle(appContext, CORE_BUNDLE, downloads) { p ->
                            coreDownloaded.set(p.downloadedBytes)
                            coreSpeed.set(p.bytesPerSecond)
                            emitDownload(if (needAgent) "SYNC" else "CORE")
                        }
                    }
                } else {
                    null
                }
                val agentJob = if (needAgent) {
                    async {
                        if (agent == AgentKind.ANTIGRAVITY) {
                            downloadOfficialAgy(downloads) { p ->
                                agentDownloaded.set(p.downloadedBytes)
                                agentSpeed.set(p.bytesPerSecond)
                                emitDownload(if (needCore) "SYNC" else "AGY")
                            }
                        } else {
                            obtainBundle(appContext, agentBundle, downloads) { p ->
                                agentDownloaded.set(p.downloadedBytes)
                                agentSpeed.set(p.bytesPerSecond)
                                emitDownload(if (needCore) "SYNC" else agentBundle.label)
                            }
                        }
                    }
                } else {
                    null
                }
                coreJob?.await() to agentJob?.await()
            }

            if (coreArchive != null) {
                mutableInstallState.value = ForgeInstallSnapshot(
                    phase = ForgeInstallPhase.EXTRACTING,
                    activeTarget = targetId,
                    stageLabel = "CORE",
                    fraction = 0.84f,
                    downloadedBytes = totalBytes,
                    totalBytes = totalBytes,
                )
                val staging = File(runtimeDir, "ubuntu.installing")
                val backup = File(runtimeDir, "ubuntu.repair-backup")
                RootfsRepair.reconcileInterruptedSwap(
                    rootfs = rootfs,
                    staging = staging,
                    backup = backup,
                    validate = ::isValidCoreRootfs,
                )
                staging.deleteRecursively()
                staging.mkdirs()
                extractZstdTar(coreArchive, staging)
                check(ensureCompatibilityLinks(staging)) { "Core runtime links failed" }
                File(staging, ".pocket-rootfs-version").writeText("$ROOTFS_VERSION\n")
                File(staging, ".pocket-core-tools-version").writeText("$CORE_TOOLS_VERSION\n")
                File(staging, ".pocket-runtime-ready").writeText("$CORE_TOOLS_VERSION\n")
                RootfsRepair.activate(
                    rootfs = rootfs,
                    staging = staging,
                    backup = backup,
                    validate = ::isValidCoreRootfs,
                )
                writeResolver(rootfs)
                if (coreArchive.parentFile == downloads) coreArchive.delete()
            }

            if (agentFile != null) {
                mutableInstallState.value = ForgeInstallSnapshot(
                    phase = ForgeInstallPhase.EXTRACTING,
                    activeTarget = targetId,
                    stageLabel = agentBundle.label,
                    fraction = 0.93f,
                    downloadedBytes = totalBytes,
                    totalBytes = totalBytes,
                )
                if (agent == AgentKind.ANTIGRAVITY) {
                    extractOfficialAgyTarGz(agentFile, rootfs)
                } else {
                    installAgentFromArchive(agent, agentFile, rootfs)
                }
                if (agentFile.parentFile == downloads) agentFile.delete()
            }

            writeResolver(rootfs)
            val updated = inspect(appContext)
            check(updated.coreReady) { "Core verification failed" }
            check(isAgentReady(updated, agent)) { "${agentBundle.label} verification failed" }

            mutableInstallState.value = ForgeInstallSnapshot(
                phase = ForgeInstallPhase.DONE,
                activeTarget = targetId,
                stageLabel = "READY",
                fraction = 1f,
                downloadedBytes = totalBytes,
                totalBytes = totalBytes,
            )
            Result.success(updated)
        } catch (error: Throwable) {
            val detail = RuntimeDiagnostics.safeError(error)
            mutableInstallState.value = ForgeInstallSnapshot(
                phase = ForgeInstallPhase.ERROR,
                activeTarget = targetId,
                stageLabel = "FAILED",
                fraction = 0f,
                error = detail,
            )
            Result.failure(error)
        } finally {
            busy.set(false)
        }
    }

    suspend fun installSingleAgent(
        context: Context,
        agent: AgentKind,
    ): Result<ForgeRuntimeState> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val preCheck = inspect(appContext)
        if (!preCheck.coreReady) {
            return@withContext setupCoreAndAgent(appContext, agent)
        }
        if (!busy.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("Install already running"))
        }
        val rootfs = File(appContext.filesDir, "runtime/ubuntu")
        val downloads = File(appContext.cacheDir, "runtime-downloads").apply { mkdirs() }
        val spec = specFor(agent)
        val targetId = agent.stableId
        try {
            if (isAgentReady(preCheck, agent)) {
                mutableInstallState.value = ForgeInstallSnapshot(
                    phase = ForgeInstallPhase.DONE,
                    activeTarget = targetId,
                    stageLabel = "READY",
                    fraction = 1f,
                )
                return@withContext Result.success(preCheck)
            }

            val downloaded = if (agent == AgentKind.ANTIGRAVITY) {
                downloadOfficialAgy(downloads) { p ->
                    val ratio = if (p.totalBytes > 0L) (p.downloadedBytes.toFloat() / p.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                    mutableInstallState.value = ForgeInstallSnapshot(
                        phase = ForgeInstallPhase.DOWNLOADING,
                        activeTarget = targetId,
                        stageLabel = "AGY",
                        fraction = (ratio * 0.85f).coerceIn(0f, 0.85f),
                        downloadedBytes = p.downloadedBytes,
                        totalBytes = if (p.totalBytes > 0L) p.totalBytes else AGY_OFFICIAL_BYTES,
                        bytesPerSecond = p.bytesPerSecond,
                    )
                }
            } else {
                obtainBundle(appContext, spec, downloads) { p ->
                    val ratio = if (p.totalBytes > 0L) (p.downloadedBytes.toFloat() / p.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                    mutableInstallState.value = ForgeInstallSnapshot(
                        phase = ForgeInstallPhase.DOWNLOADING,
                        activeTarget = targetId,
                        stageLabel = spec.label,
                        fraction = (ratio * 0.85f).coerceIn(0f, 0.85f),
                        downloadedBytes = p.downloadedBytes,
                        totalBytes = if (p.totalBytes > 0L) p.totalBytes else spec.sizeBytes,
                        bytesPerSecond = p.bytesPerSecond,
                    )
                }
            }
            mutableInstallState.value = ForgeInstallSnapshot(
                phase = ForgeInstallPhase.EXTRACTING,
                activeTarget = targetId,
                stageLabel = "UNPACK",
                fraction = 0.92f,
                downloadedBytes = spec.sizeBytes,
                totalBytes = spec.sizeBytes,
            )
            if (agent == AgentKind.ANTIGRAVITY) {
                extractOfficialAgyTarGz(downloaded, rootfs)
            } else {
                installAgentFromArchive(agent, downloaded, rootfs)
            }
            if (downloaded.parentFile == downloads) downloaded.delete()

            val updated = inspect(appContext)
            check(isAgentReady(updated, agent)) { "${spec.label} binary not executable" }
            mutableInstallState.value = ForgeInstallSnapshot(
                phase = ForgeInstallPhase.DONE,
                activeTarget = targetId,
                stageLabel = "READY",
                fraction = 1f,
                downloadedBytes = spec.sizeBytes,
                totalBytes = spec.sizeBytes,
            )
            Result.success(updated)
        } catch (error: Throwable) {
            val detail = RuntimeDiagnostics.safeError(error)
            mutableInstallState.value = ForgeInstallSnapshot(
                phase = ForgeInstallPhase.ERROR,
                activeTarget = targetId,
                stageLabel = "FAILED",
                fraction = 0f,
                error = detail,
            )
            Result.failure(error)
        } finally {
            busy.set(false)
        }
    }

    /** Executes `agy models` headlessly and returns all live model IDs available to the account. */
    suspend fun fetchLiveAgyModels(context: Context): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val installer = RuntimeInstaller(context)
            val runtime = installer.installedRuntime()
            val workspace = File(context.filesDir, "workspaces/antigravity-models").apply { mkdirs() }
            val outputFile = File(context.cacheDir, "agy-models-${System.nanoTime()}.log")
            val process = installer.process(
                runtime.proot,
                runtime.rootfs,
                workspace,
                mapOf("AGY_CLI_DISABLE_AUTO_UPDATE" to "true"),
                listOf(RuntimeInstaller.AGY_GUEST_PATH, "models"),
                guestWorkspacePath = "/workspace/antigravity-models",
                emulateHardLinks = false,
                outputFile = outputFile,
            )
            try {
                runCatching { process.outputStream.close() }
                val finished = withTimeoutOrNull(45_000L) {
                    while (process.isAlive) delay(80)
                    true
                } ?: false
                check(finished) { "Timed out loading Antigravity models" }
                val exit = process.waitFor()
                val text = runCatching { outputFile.readText(Charsets.UTF_8) }.getOrDefault("")
                if (antigravitySignInCheck(text, exit) == AntigravitySignInCheck.SIGNED_OUT) {
                    error("Sign in with Google first")
                }
                check(exit == 0) { text.takeLast(200).ifBlank { "agy models failed ($exit)" } }
                parseAgyModelIds(text).also { check(it.isNotEmpty()) { "No models returned" } }
            } finally {
                if (process.isAlive) process.destroyForcibly()
                outputFile.delete()
            }
        }
    }

    private suspend fun downloadOfficialAgy(
        downloads: File,
        onProgress: suspend (FastDownloadEngine.Progress) -> Unit,
    ): File {
        val officialTarGz = File(downloads, "antigravity-$AGY_MINIMUM_VERSION-linux-arm64.tar.gz")
        return FastDownloadEngine.downloadVerified(
            url = AGY_OFFICIAL_URL,
            destination = officialTarGz,
            expectedChecksum = AGY_OFFICIAL_SHA512,
            algorithm = "SHA-512",
            onProgress = onProgress,
        )
    }

    private fun extractOfficialAgyTarGz(archive: File, rootfs: File) {
        val destination = File(rootfs, "root/.local/bin/agy")
        destination.parentFile?.mkdirs()
        var found = false
        TarArchiveInputStream(
            GzipCompressorInputStream(BufferedInputStream(archive.inputStream(), 256 * 1024)),
        ).use { tar ->
            val buf = ByteArray(128 * 1024)
            var entry: TarArchiveEntry? = tar.nextEntry
            while (entry != null) {
                val name = entry.name.removePrefix("./")
                if (entry.isFile && (name == "antigravity" || name.endsWith("/antigravity"))) {
                    val staged = File(destination.parentFile, ".agy.installing")
                    FileOutputStream(staged).use { out ->
                        while (true) {
                            val n = tar.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                    }
                    Os.chmod(staged.absolutePath, 0b111101101)
                    Os.rename(staged.absolutePath, destination.absolutePath)
                    found = true
                    break
                }
                entry = tar.nextEntry
            }
        }
        check(found) { "Antigravity archive missing binary" }
        File(rootfs, ".pocket-agy-version").writeText("$AGY_MINIMUM_VERSION\n")
        check(destination.canExecute()) { "Antigravity binary not executable" }
    }

    private suspend fun obtainBundle(
        context: Context,
        bundle: ForgeBundleSpec,
        downloads: File,
        onProgress: suspend (FastDownloadEngine.Progress) -> Unit,
    ): File {
        val destination = File(downloads, bundle.fileName)
        if (destination.isFile && FastDownloadEngine.sha256(destination).equals(bundle.sha256, ignoreCase = true)) {
            onProgress(FastDownloadEngine.Progress(bundle.sizeBytes, bundle.sizeBytes, 0L))
            return destination
        }
        val assetPath = "runtime/${bundle.fileName}"
        val extractedFromAsset = runCatching {
            val part = File(downloads, "${bundle.fileName}.part")
            context.assets.open(assetPath).use { input ->
                FileOutputStream(part).use { output ->
                    val buf = ByteArray(FastDownloadEngine.BUFFER_SIZE_BYTES)
                    var copied = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        copied += n
                        onProgress(FastDownloadEngine.Progress(copied, bundle.sizeBytes, 0L))
                    }
                }
            }
            if (FastDownloadEngine.sha256(part).equals(bundle.sha256, ignoreCase = true)) {
                if (destination.exists()) destination.delete()
                check(part.renameTo(destination)) { "Could not stage asset ${bundle.fileName}" }
                true
            } else {
                part.delete()
                false
            }
        }.getOrDefault(false)

        if (extractedFromAsset) return destination

        return FastDownloadEngine.downloadVerified(
            url = releaseUrlFor(bundle),
            destination = destination,
            expectedChecksum = bundle.sha256,
            algorithm = "SHA-256",
            onProgress = onProgress,
        )
    }

    private fun installAgentFromArchive(agent: AgentKind, archive: File, rootfs: File) {
        extractZstdTar(archive, rootfs)
        when (agent) {
            AgentKind.ANTIGRAVITY -> {
                val bin = File(rootfs, "root/.local/bin/agy")
                check(bin.isFile) { "Antigravity binary missing" }
                Os.chmod(bin.absolutePath, 0b111101101)
                File(rootfs, ".pocket-agy-version").writeText("$AGY_MINIMUM_VERSION\n")
            }
            AgentKind.CLAUDE_CODE -> {
                val bin = File(rootfs, "usr/local/bin/claude")
                check(bin.isFile) { "Claude binary missing" }
                Os.chmod(bin.absolutePath, 0b111101101)
                val marker = File(rootfs, ".pocket-claude-version")
                if (marker.readTextSafe().isNullOrBlank()) marker.writeText("$CLAUDE_VERSION\n")
            }
            AgentKind.DEEPSEEK_HARNESS -> {
                val marker = File(rootfs, ".pocket-dsh-version")
                if (marker.readTextSafe().isNullOrBlank()) marker.writeText("$DSH_VERSION\n")
            }
        }
    }

    private fun specFor(agent: AgentKind): ForgeBundleSpec = when (agent) {
        AgentKind.ANTIGRAVITY -> AGY_SPEC
        AgentKind.CLAUDE_CODE -> CLAUDE_BUNDLE
        AgentKind.DEEPSEEK_HARNESS -> DSH_BUNDLE
    }

    private fun isAgentReady(state: ForgeRuntimeState, agent: AgentKind): Boolean = when (agent) {
        AgentKind.ANTIGRAVITY -> state.agyReady
        AgentKind.CLAUDE_CODE -> state.claudeReady
        AgentKind.DEEPSEEK_HARNESS -> state.dshReady
    }

    private fun extractZstdTar(archive: File, destination: File) {
        val deferredLinks = mutableListOf<Pair<File, File>>()
        val copyBuffer = ByteArray(128 * 1024)
        TarArchiveInputStream(
            ZstdCompressorInputStream(BufferedInputStream(archive.inputStream(), 256 * 1024)),
        ).use { tar ->
            var entry: TarArchiveEntry? = tar.nextEntry
            while (entry != null) {
                val cleanName = entry.name.removePrefix("./").trimStart('/')
                if (cleanName.isNotEmpty() && !isMacosMetadata(cleanName)) {
                    val target = safeTarTarget(destination, cleanName)
                    when {
                        entry.isDirectory -> target.mkdirs()
                        entry.isSymbolicLink -> {
                            target.parentFile?.mkdirs()
                            if (target.exists() || Files.isSymbolicLink(target.toPath())) {
                                target.delete()
                            }
                            Os.symlink(entry.linkName, target.absolutePath)
                        }
                        entry.isLink -> {
                            target.parentFile?.mkdirs()
                            val linkName = entry.linkName.removePrefix("./").trimStart('/')
                            val linkTarget = safeTarTarget(destination, linkName)
                            if (linkTarget.isFile) {
                                linkTarget.inputStream().use { input ->
                                    FileOutputStream(target).use { output -> input.copyTo(output, copyBuffer.size) }
                                }
                            } else {
                                deferredLinks += target to linkTarget
                            }
                        }
                        entry.isFile -> {
                            target.parentFile?.mkdirs()
                            if (Files.isSymbolicLink(target.toPath())) target.delete()
                            FileOutputStream(target).use { output ->
                                while (true) {
                                    val n = tar.read(copyBuffer)
                                    if (n < 0) break
                                    output.write(copyBuffer, 0, n)
                                }
                            }
                            runCatching { Os.chmod(target.absolutePath, entry.mode and 0b111111111) }
                        }
                    }
                }
                entry = tar.nextEntry
            }
        }
        deferredLinks.forEach { (target, linkTarget) ->
            if (linkTarget.isFile) {
                target.parentFile?.mkdirs()
                linkTarget.inputStream().use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output, copyBuffer.size) }
                }
                runCatching { Os.chmod(target.absolutePath, Os.stat(linkTarget.absolutePath).st_mode and 0b111111111) }
            }
        }
    }

    internal fun isMacosMetadata(path: String): Boolean =
        path.split('/').any { it.startsWith("._") || it == ".DS_Store" || it == "__MACOSX" }

    internal fun safeTarTarget(root: File, relativePath: String): File {
        val normalized = relativePath.replace('\\', '/').trimStart('/')
        require(normalized.isNotEmpty() && !normalized.split('/').any { it == ".." }) {
            "Unsafe archive path: $relativePath"
        }
        val rootPath = root.toPath().toAbsolutePath().normalize()
        val resolved = rootPath.resolve(normalized).normalize()
        require(resolved.startsWith(rootPath)) {
            "Archive path escaped root: $relativePath"
        }
        return resolved.toFile()
    }

    private fun ensureCompatibilityLinks(targetRootfs: File): Boolean {
        if (!targetRootfs.isDirectory) return false
        val links = mapOf("bin" to "usr/bin", "lib" to "usr/lib", "sbin" to "usr/sbin")
        return runCatching {
            links.forEach { (name, dest) ->
                val link = File(targetRootfs, name)
                val path = link.toPath()
                if (Files.isSymbolicLink(path)) {
                    if (Files.readSymbolicLink(path).toString() != dest) {
                        link.delete()
                        Os.symlink(dest, link.absolutePath)
                    }
                } else if (!link.exists()) {
                    Os.symlink(dest, link.absolutePath)
                }
            }
            File(targetRootfs, "usr/bin/env").canExecute() &&
                File(targetRootfs, "usr/bin/bash").canExecute() &&
                File(targetRootfs, "lib/ld-linux-aarch64.so.1").exists()
        }.getOrDefault(false)
    }

    private fun isValidCoreRootfs(targetRootfs: File): Boolean =
        ensureCompatibilityLinks(targetRootfs) &&
            File(targetRootfs, "usr/bin/bash").isFile &&
            File(targetRootfs, "usr/local/bin/node").isFile &&
            File(targetRootfs, "usr/bin/git").isFile &&
            File(targetRootfs, ".pocket-rootfs-version").readTextSafe() == ROOTFS_VERSION

    private fun writeResolver(rootfs: File) {
        runCatching {
            val resolv = File(rootfs, "etc/resolv.conf")
            resolv.parentFile?.mkdirs()
            resolv.writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        }
    }

    private fun File.readTextSafe(): String? = runCatching {
        if (isFile) readText(Charsets.UTF_8).trim() else null
    }.getOrNull()
}
