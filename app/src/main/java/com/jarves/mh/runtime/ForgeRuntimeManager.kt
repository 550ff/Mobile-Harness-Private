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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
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
    val claudeReady: Boolean = false,
    val dshReady: Boolean = false,
    val freeStorageBytes: Long = 0L,
)

/**
 * Reliable, high-speed runtime & agent installer that fixes the broken `forceEmbedded`
 * online-APK bug for Antigravity CLI, downloads Core + Agent bundles in parallel with
 * HTTP Range resume, verifies SHA-256/SHA-512 checksums, and writes markers compatible
 * with [RuntimeInstaller].
 */
internal object ForgeRuntimeManager {
    private const val RELEASE_BASE =
        "https://github.com/techjarves/Mobile-Harness/releases/download/runtime-2026.09.4"
    private const val ROOTFS_VERSION = "ubuntu-20.04.5-arm64"
    private const val CORE_TOOLS_VERSION = "core-bundle-2026.09.5"
    private const val LEGACY_CORE_TOOLS_VERSION = "core-bundle-2026.09.4"
    private const val AGY_VERSION = "1.1.27"
    private const val AGY_OFFICIAL_URL =
        "https://storage.googleapis.com/antigravity-public/antigravity-cli/1.1.27-5211191891591168/linux-arm/cli_linux_arm64.tar.gz"
    private const val AGY_OFFICIAL_SHA512 =
        "ed45f6930785aa4b42f14e07ace1c9d91a94fb76e760f54acbd7d3d3951e1f957fd456a0dae2a3124dd9a3b689bf7afb7c9303a3e4ba95037fc10063424d9bf9"
    private const val CLAUDE_VERSION = "2.1.316"
    private const val DSH_VERSION = "2026.09.1"

    val CORE_BUNDLE = ForgeBundleSpec(
        id = "core",
        label = "CORE",
        fileName = "pocketdev-core-arm64-2026.09.5.tar.zst",
        sha256 = "df0cf7251c74f82d424231e3804114a4ca66b16130eea9abab11e220dc7ac012",
        sizeBytes = 72_185_773L,
    )

    val AGY_BUNDLE = ForgeBundleSpec(
        id = "agy",
        label = "ANTIGRAVITY",
        fileName = "pocketdev-agy-arm64-2026.09.1.tar.zst",
        sha256 = "a659ab9188956fc4721ca86fb21b5118e0e489f47a5e02ae6b4f2fb423659d78",
        sizeBytes = 41_870_025L,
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

        val agyOk = coreOk &&
            File(rootfs, "root/.local/bin/agy").canExecute() &&
            !File(rootfs, ".pocket-agy-version").readTextSafe().isNullOrBlank()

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

    /**
     * Installs Core (if needed) and the selected coding agent in parallel download streams
     * for maximum speed, then extracts sequentially into the PRoot rootfs.
     */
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
            val agentBundle = bundleFor(agent)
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
            var coreDownloaded = 0L
            var agentDownloaded = 0L
            var coreSpeed = 0L
            var agentSpeed = 0L

            fun emitDownload(stage: String) {
                val sum = (coreDownloaded + agentDownloaded).coerceAtMost(totalBytes)
                val ratio = if (totalBytes > 0L) (sum.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                mutableInstallState.value = ForgeInstallSnapshot(
                    phase = ForgeInstallPhase.DOWNLOADING,
                    activeTarget = targetId,
                    stageLabel = stage,
                    fraction = (ratio * 0.80f).coerceIn(0f, 0.80f),
                    downloadedBytes = sum,
                    totalBytes = totalBytes,
                    bytesPerSecond = coreSpeed + agentSpeed,
                )
            }

            emitDownload(if (needCore && needAgent) "CORE + ${agentBundle.label}" else if (needCore) "CORE" else agentBundle.label)

            // Download Core and Agent concurrently to maximize bandwidth utilization.
            val (coreArchive, agentArchive) = coroutineScope {
                val coreJob = if (needCore) {
                    async {
                        obtainBundle(appContext, CORE_BUNDLE, downloads) { p ->
                            coreDownloaded = p.downloadedBytes
                            coreSpeed = p.bytesPerSecond
                            emitDownload(if (needAgent) "CORE + ${agentBundle.label}" else "CORE")
                        }
                    }
                } else {
                    null
                }
                val agentJob = if (needAgent) {
                    async {
                        obtainBundle(appContext, agentBundle, downloads) { p ->
                            agentDownloaded = p.downloadedBytes
                            agentSpeed = p.bytesPerSecond
                            emitDownload(if (needCore) "CORE + ${agentBundle.label}" else agentBundle.label)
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
                    stageLabel = "UNPACK CORE",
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

            if (agentArchive != null) {
                mutableInstallState.value = ForgeInstallSnapshot(
                    phase = ForgeInstallPhase.EXTRACTING,
                    activeTarget = targetId,
                    stageLabel = "UNPACK ${agentBundle.label}",
                    fraction = 0.93f,
                    downloadedBytes = totalBytes,
                    totalBytes = totalBytes,
                )
                installAgentFromArchive(agent, agentArchive, rootfs)
                if (agentArchive.parentFile == downloads) agentArchive.delete()
            } else if (needAgent && agent == AgentKind.ANTIGRAVITY) {
                // Should never hit here, kept safe.
                error("Antigravity archive missing")
            }

            writeResolver(rootfs)
            val updated = inspect(appContext)
            check(updated.coreReady) { "Core runtime verification failed" }
            check(isAgentReady(updated, agent)) { "${agentBundle.label} binary verification failed" }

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

    /** Installs a single agent directly (safe for online APKs — never crashes on missing asset). */
    suspend fun installSingleAgent(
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
        val bundle = bundleFor(agent)
        val targetId = agent.stableId
        try {
            val current = inspect(appContext)
            if (!current.coreReady) {
                busy.set(false)
                return@withContext setupCoreAndAgent(appContext, agent)
            }
            if (isAgentReady(current, agent)) {
                mutableInstallState.value = ForgeInstallSnapshot(
                    phase = ForgeInstallPhase.DONE,
                    activeTarget = targetId,
                    stageLabel = "READY",
                    fraction = 1f,
                )
                return@withContext Result.success(current)
            }

            if (agent == AgentKind.ANTIGRAVITY) {
                val installed = installAntigravityResilient(appContext, rootfs, downloads) { p ->
                    val ratio = if (p.totalBytes > 0L) (p.downloadedBytes.toFloat() / p.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                    mutableInstallState.value = ForgeInstallSnapshot(
                        phase = ForgeInstallPhase.DOWNLOADING,
                        activeTarget = targetId,
                        stageLabel = "ANTIGRAVITY",
                        fraction = (ratio * 0.85f).coerceIn(0f, 0.85f),
                        downloadedBytes = p.downloadedBytes,
                        totalBytes = if (p.totalBytes > 0L) p.totalBytes else AGY_BUNDLE.sizeBytes,
                        bytesPerSecond = p.bytesPerSecond,
                    )
                }
                check(installed) { "Antigravity install incomplete" }
            } else {
                val archive = obtainBundle(appContext, bundle, downloads) { p ->
                    val ratio = if (p.totalBytes > 0L) (p.downloadedBytes.toFloat() / p.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                    mutableInstallState.value = ForgeInstallSnapshot(
                        phase = ForgeInstallPhase.DOWNLOADING,
                        activeTarget = targetId,
                        stageLabel = bundle.label,
                        fraction = (ratio * 0.85f).coerceIn(0f, 0.85f),
                        downloadedBytes = p.downloadedBytes,
                        totalBytes = if (p.totalBytes > 0L) p.totalBytes else bundle.sizeBytes,
                        bytesPerSecond = p.bytesPerSecond,
                    )
                }
                mutableInstallState.value = ForgeInstallSnapshot(
                    phase = ForgeInstallPhase.EXTRACTING,
                    activeTarget = targetId,
                    stageLabel = "UNPACK ${bundle.label}",
                    fraction = 0.92f,
                    downloadedBytes = bundle.sizeBytes,
                    totalBytes = bundle.sizeBytes,
                )
                installAgentFromArchive(agent, archive, rootfs)
                if (archive.parentFile == downloads) archive.delete()
            }

            val updated = inspect(appContext)
            check(isAgentReady(updated, agent)) { "${bundle.label} binary not executable" }
            mutableInstallState.value = ForgeInstallSnapshot(
                phase = ForgeInstallPhase.DONE,
                activeTarget = targetId,
                stageLabel = "READY",
                fraction = 1f,
                downloadedBytes = bundle.sizeBytes,
                totalBytes = bundle.sizeBytes,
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

    private suspend fun installAntigravityResilient(
        context: Context,
        rootfs: File,
        downloads: File,
        onProgress: suspend (FastDownloadEngine.Progress) -> Unit,
    ): Boolean {
        val primaryError = runCatching {
            val archive = obtainBundle(context, AGY_BUNDLE, downloads, onProgress)
            mutableInstallState.value = ForgeInstallSnapshot(
                phase = ForgeInstallPhase.EXTRACTING,
                activeTarget = AgentKind.ANTIGRAVITY.stableId,
                stageLabel = "UNPACK AGY",
                fraction = 0.92f,
                downloadedBytes = AGY_BUNDLE.sizeBytes,
                totalBytes = AGY_BUNDLE.sizeBytes,
            )
            installAgentFromArchive(AgentKind.ANTIGRAVITY, archive, rootfs)
            if (archive.parentFile == downloads) archive.delete()
        }.exceptionOrNull()

        if (primaryError == null && File(rootfs, "root/.local/bin/agy").canExecute()) {
            return true
        }

        // Fallback: fetch directly from Google's official Antigravity ARM64 tarball (SHA-512 verified).
        val officialTarGz = File(downloads, "antigravity-official-${AGY_VERSION}.tar.gz")
        FastDownloadEngine.downloadVerified(
            url = AGY_OFFICIAL_URL,
            destination = officialTarGz,
            expectedChecksum = AGY_OFFICIAL_SHA512,
            algorithm = "SHA-512",
            onProgress = onProgress,
        )
        mutableInstallState.value = ForgeInstallSnapshot(
            phase = ForgeInstallPhase.EXTRACTING,
            activeTarget = AgentKind.ANTIGRAVITY.stableId,
            stageLabel = "UNPACK AGY",
            fraction = 0.93f,
        )
        val destination = File(rootfs, "root/.local/bin/agy")
        destination.parentFile?.mkdirs()
        var found = false
        TarArchiveInputStream(
            GzipCompressorInputStream(BufferedInputStream(officialTarGz.inputStream(), 256 * 1024)),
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
        officialTarGz.delete()
        check(found) { "Official Antigravity archive missing binary" }
        File(rootfs, ".pocket-agy-version").writeText("$AGY_VERSION\n")
        return destination.canExecute()
    }

    /**
     * Checks bundled APK assets only as a fast optional hit (never crashes online APKs),
     * otherwise fetches via [FastDownloadEngine] from the public runtime release URL.
     */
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
                check(bin.isFile) { "Antigravity binary missing after extraction" }
                Os.chmod(bin.absolutePath, 0b111101101)
                val marker = File(rootfs, ".pocket-agy-version")
                if (marker.readTextSafe().isNullOrBlank()) marker.writeText("$AGY_VERSION\n")
            }
            AgentKind.CLAUDE_CODE -> {
                val bin = File(rootfs, "usr/local/bin/claude")
                check(bin.isFile) { "Claude binary missing after extraction" }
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

    private fun bundleFor(agent: AgentKind): ForgeBundleSpec = when (agent) {
        AgentKind.ANTIGRAVITY -> AGY_BUNDLE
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
        val rootCanonical = root.canonicalFile.path + File.separator
        val candidate = File(root, normalized)
        val parentCanonical = candidate.parentFile?.canonicalFile?.path ?: root.canonicalFile.path
        require(parentCanonical == root.canonicalFile.path || (parentCanonical + File.separator).startsWith(rootCanonical)) {
            "Archive path escaped root: $relativePath"
        }
        return candidate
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
