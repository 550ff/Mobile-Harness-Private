package com.jarves.mh.runtime

import android.content.Context
import android.net.Uri
import com.jarves.mh.model.Project
import java.io.File
import java.net.URI
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay

internal data class ForgeQuickGitMeta(
    val isRepo: Boolean = false,
    val branch: String? = null,
    val remoteUrl: String? = null,
    val shortRemote: String? = null,
)

internal data class ForgeGitEntry(
    val path: String,
    val index: Char,
    val workTree: Char,
) {
    val untracked: Boolean get() = index == '?' && workTree == '?'
    val conflicted: Boolean get() = index == 'U' || workTree == 'U' ||
        (index == workTree && (index == 'A' || index == 'D'))
    val staged: Boolean get() = !untracked && !conflicted && index != ' '
    val modified: Boolean get() = !untracked && !conflicted && workTree != ' '

    val badge: String get() = when {
        conflicted -> "!"
        untracked -> "?"
        index == 'D' || workTree == 'D' -> "D"
        index == 'A' -> "A"
        staged && modified -> "S/M"
        staged -> "S"
        else -> "M"
    }
}

internal data class ForgeGitStatus(
    val isRepo: Boolean = false,
    val branch: String? = null,
    val remoteUrl: String? = null,
    val shortRemote: String? = null,
    val entries: List<ForgeGitEntry> = emptyList(),
    val ghAuthenticated: Boolean = false,
    val rawError: String? = null,
)

internal data class ForgeGitDiff(
    val path: String,
    val staged: String = "",
    val working: String = "",
    val truncated: Boolean = false,
)

/**
 * Self-contained Git & shared-workspace archive manager for Forge Studio.
 * All Git operations run with `emulateHardLinks = false` so Git quarantine
 * hard-link moves succeed reliably inside PRoot on Android.
 */
internal object ForgeProjectGit {
    private const val MAX_OUTPUT_BYTES = 256 * 1024
    private const val MAX_DIFF_BYTES = 64 * 1024
    private val SKIP_EXPORT_DIRS = setOf("node_modules", ".gradle", "build", "__pycache__", ".venv", "venv")

    fun projectRoot(filesDir: File, project: Project): File =
        ForgeWorkspaceIntel.resolveProjectRoot(filesDir, project.id, project.rootPath)

    fun guestRoot(project: Project): String {
        val sub = project.rootPath.trim().trim('/')
        return if (sub.isEmpty()) "/workspace/${project.slug}" else "/workspace/${project.slug}/$sub"
    }

    /** Zero-subprocess read of `.git/HEAD` and `.git/config` for instant project list rendering. */
    fun inspectQuick(workspaceDir: File): ForgeQuickGitMeta {
        val gitDir = File(workspaceDir, ".git")
        if (!gitDir.exists()) return ForgeQuickGitMeta()
        val headFile = File(gitDir, "HEAD")
        val branch = if (headFile.isFile) {
            runCatching { ForgeWorkspaceIntel.parseGitHead(headFile.readText(Charsets.UTF_8)) }.getOrNull()
        } else {
            null
        }
        val configFile = File(gitDir, "config")
        val remoteUrl = if (configFile.isFile) {
            runCatching { parseGitRemoteUrl(configFile.readText(Charsets.UTF_8)) }.getOrNull()
        } else {
            null
        }
        return ForgeQuickGitMeta(
            isRepo = true,
            branch = branch,
            remoteUrl = remoteUrl,
            shortRemote = remoteUrl?.let(::shortRepoLabel),
        )
    }

    internal fun parseGitRemoteUrl(configText: String): String? {
        var inOrigin = false
        for (rawLine in configText.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith('[') && line.endsWith(']')) {
                inOrigin = line.equals("[remote \"origin\"]", ignoreCase = true)
                continue
            }
            if (inOrigin && line.startsWith("url", ignoreCase = true) && '=' in line) {
                val key = line.substringBefore('=').trim()
                if (key.equals("url", ignoreCase = true)) {
                    return line.substringAfter('=').trim().takeIf(String::isNotEmpty)
                }
            }
        }
        return null
    }

    internal fun shortRepoLabel(remoteUrl: String): String {
        val cleaned = remoteUrl.trim().trimEnd('/').removeSuffix(".git")
        return when {
            cleaned.startsWith("https://github.com/", ignoreCase = true) ->
                cleaned.substringAfter("github.com/").ifBlank { cleaned }
            cleaned.startsWith("http://github.com/", ignoreCase = true) ->
                cleaned.substringAfter("github.com/").ifBlank { cleaned }
            cleaned.startsWith("git@github.com:", ignoreCase = true) ->
                cleaned.substringAfter("git@github.com:").ifBlank { cleaned }
            else -> cleaned.substringAfterLast('/').ifBlank { cleaned }
        }
    }

    internal fun validateHttpsGitUrl(raw: String): String {
        val clean = raw.trim()
        val uri = URI(clean)
        require(uri.scheme.equals("https", ignoreCase = true)) { "Use an HTTPS Git URL" }
        require(uri.userInfo == null && uri.fragment == null && !uri.host.isNullOrBlank()) {
            "Enter a valid HTTPS Git URL"
        }
        require(uri.host !in setOf("localhost", "127.0.0.1", "::1")) {
            "Local Git URLs are not supported"
        }
        require(uri.path.count { it == '/' } >= 2) { "Include owner/repo in the URL" }
        return uri.toASCIIString()
    }

    internal fun parseGitStatusPorcelain(output: String): List<ForgeGitEntry> {
        val list = mutableListOf<ForgeGitEntry>()
        var cursor = 0
        while (cursor < output.length) {
            val end = output.indexOf('\u0000', cursor)
            if (end < 0) break
            val record = output.substring(cursor, end)
            if (record.length >= 4 && record[2] == ' ' && !record.startsWith("!!")) {
                list += ForgeGitEntry(
                    path = record.substring(3),
                    index = record[0],
                    workTree = record[1],
                )
            }
            cursor = end + 1
        }
        return list.sortedWith(compareBy({ !it.conflicted }, { !it.staged }, { it.path }))
    }

    internal fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    internal fun createGitCommitPushScript(message: String, ghPath: String): String {
        val safeMsg = shellQuote(message.trim().ifBlank { "Update from Forge Studio" })
        return """
            set -u
            gh=${'$'}{MH_GH:-$ghPath}
            if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
              echo "Not a Git repository."
              exit 1
            fi
            login=""
            if [ -x "${'$'}gh" ] && "${'$'}gh" auth status >/dev/null 2>&1; then
              "${'$'}gh" auth setup-git >/dev/null 2>&1 || true
              login=${'$'}("${'$'}gh" api user --jq .login 2>/dev/null || true)
            fi
            git config user.name >/dev/null 2>&1 || git config user.name "${'$'}{login:-Forge Studio}"
            git config user.email >/dev/null 2>&1 || git config user.email "${'$'}{login:-forge-studio}@users.noreply.github.com"
            git add -A || exit 1
            if git diff --cached --quiet; then
              echo "Nothing new to commit."
            else
              git commit -m $safeMsg || exit 1
            fi
            if ! git remote get-url origin >/dev/null 2>&1; then
              echo "No origin remote configured."
              exit 2
            fi
            GIT_TERMINAL_PROMPT=0 git push -u origin HEAD
        """.trimIndent() + "\n"
    }

    suspend fun status(context: Context, project: Project): Result<ForgeGitStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val root = projectRoot(context.filesDir, project)
            val quick = inspectQuick(root)
            if (!quick.isRepo) return@runCatching ForgeGitStatus(isRepo = false)
            val res = runGit(
                context = context,
                workspace = root,
                guestPath = guestRoot(project),
                args = listOf(
                    "status", "--porcelain=v1", "-z", "--no-renames",
                    "--untracked-files=all", "--ignore-submodules=all",
                ),
                timeoutMs = 15_000L,
                maxBytes = MAX_OUTPUT_BYTES,
            )
            if (res.exit != 0) {
                return@runCatching ForgeGitStatus(
                    isRepo = true,
                    branch = quick.branch,
                    remoteUrl = quick.remoteUrl,
                    shortRemote = quick.shortRemote,
                    rawError = res.output.trim().take(200).ifBlank { "git status failed (${res.exit})" },
                )
            }
            val ghReady = runCatching {
                RuntimeInstaller(context).isGitHubCliInstalled()
            }.getOrDefault(false)
            ForgeGitStatus(
                isRepo = true,
                branch = quick.branch,
                remoteUrl = quick.remoteUrl,
                shortRemote = quick.shortRemote,
                entries = parseGitStatusPorcelain(res.output),
                ghAuthenticated = ghReady,
            )
        }
    }

    suspend fun diff(context: Context, project: Project, entry: ForgeGitEntry): Result<ForgeGitDiff> =
        withContext(Dispatchers.IO) {
            runCatching {
                val root = projectRoot(context.filesDir, project)
                val guest = guestRoot(project)
                val baseArgs = listOf("diff", "--no-color", "--no-ext-diff", "--no-textconv")
                val staged = if (entry.staged) {
                    runGit(context, root, guest, baseArgs + listOf("--cached", "--", entry.path), 12_000L, MAX_DIFF_BYTES)
                } else {
                    CmdOutput(0, "")
                }
                val working = when {
                    entry.untracked -> runGit(
                        context, root, guest,
                        baseArgs + listOf("--no-index", "--", "/dev/null", entry.path),
                        12_000L, MAX_DIFF_BYTES, allowedExits = setOf(0, 1),
                    )
                    entry.modified || entry.conflicted -> runGit(
                        context, root, guest,
                        baseArgs + listOf("--", entry.path),
                        12_000L, MAX_DIFF_BYTES,
                    )
                    else -> CmdOutput(0, "")
                }
                ForgeGitDiff(
                    path = entry.path,
                    staged = staged.output,
                    working = working.output,
                    truncated = staged.truncated || working.truncated,
                )
            }
        }

    suspend fun initRepo(context: Context, project: Project): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val root = projectRoot(context.filesDir, project)
            val res = runShell(
                context, root, guestRoot(project),
                "git init -b main 2>/dev/null || git init",
                timeoutMs = 15_000L,
            )
            check(res.exit == 0) { res.output.trim().ifBlank { "git init failed (${res.exit})" } }
            res.output.trim().ifBlank { "Git initialized on main" }
        }
    }

    suspend fun pull(context: Context, project: Project): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val root = projectRoot(context.filesDir, project)
            val gh = RuntimeInstaller.GITHUB_CLI_GUEST_PATH
            val script = """
                set -u
                if [ -x "$gh" ] && "$gh" auth status >/dev/null 2>&1; then
                  "$gh" auth setup-git >/dev/null 2>&1 || true
                fi
                GIT_TERMINAL_PROMPT=0 git pull --ff-only
            """.trimIndent()
            val res = runShell(context, root, guestRoot(project), script, timeoutMs = 45_000L)
            check(res.exit == 0) { res.output.trim().takeLast(320).ifBlank { "Pull failed (${res.exit})" } }
            res.output.trim().takeLast(320).ifBlank { "Up to date" }
        }
    }

    suspend fun commitAndPush(
        context: Context,
        project: Project,
        message: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val root = projectRoot(context.filesDir, project)
            val script = createGitCommitPushScript(message, RuntimeInstaller.GITHUB_CLI_GUEST_PATH)
            val res = runShell(context, root, guestRoot(project), script, timeoutMs = 60_000L)
            check(res.exit == 0) { res.output.trim().takeLast(400).ifBlank { "Commit/push failed (${res.exit})" } }
            res.output.trim().takeLast(320).ifBlank { "Pushed" }
        }
    }

    suspend fun setRemoteAndPush(
        context: Context,
        project: Project,
        remoteUrl: String,
        commitMessage: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safeUrl = validateHttpsGitUrl(remoteUrl)
            val root = projectRoot(context.filesDir, project)
            val quotedUrl = shellQuote(safeUrl)
            val pushScript = createGitCommitPushScript(commitMessage, RuntimeInstaller.GITHUB_CLI_GUEST_PATH)
            val script = """
                set -u
                if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
                  git init -b main 2>/dev/null || git init
                fi
                if git remote get-url origin >/dev/null 2>&1; then
                  git remote set-url origin $quotedUrl || exit 1
                else
                  git remote add origin $quotedUrl || exit 1
                fi
                $pushScript
            """.trimIndent()
            val res = runShell(context, root, guestRoot(project), script, timeoutMs = 60_000L)
            check(res.exit == 0) { res.output.trim().takeLast(400).ifBlank { "Link & push failed (${res.exit})" } }
            res.output.trim().takeLast(320).ifBlank { "Linked & pushed" }
        }
    }

    suspend fun exportProjectZip(
        context: Context,
        project: Project,
        destinationUri: Uri,
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val root = projectRoot(context.filesDir, project)
            require(root.isDirectory) { "Workspace folder not found" }
            val stream = context.contentResolver.openOutputStream(destinationUri)
                ?: error("Could not open export file")
            var count = 0
            stream.buffered().use { out ->
                ZipOutputStream(out).use { zip ->
                    val prefix = project.slug.ifBlank { "project" }
                    root.walkTopDown()
                        .onEnter { dir -> dir == root || dir.name !in SKIP_EXPORT_DIRS }
                        .filter { it.isFile }
                        .forEach { file ->
                            val rel = file.relativeTo(root).invariantSeparatorsPath
                            zip.putNextEntry(ZipEntry("$prefix/$rel"))
                            file.inputStream().buffered().use { input -> input.copyTo(zip) }
                            zip.closeEntry()
                            count++
                        }
                }
            }
            count
        }
    }

    private data class CmdOutput(val exit: Int, val output: String, val truncated: Boolean = false)

    private suspend fun runGit(
        context: Context,
        workspace: File,
        guestPath: String,
        args: List<String>,
        timeoutMs: Long,
        maxBytes: Int,
        allowedExits: Set<Int> = setOf(0),
    ): CmdOutput {
        val installer = RuntimeInstaller(context)
        val runtime = installer.installedRuntime()
        val log = File.createTempFile("forge-git-", ".log", context.cacheDir)
        try {
            val process = installer.process(
                runtime.proot,
                runtime.rootfs,
                workspace,
                mapOf(
                    "GIT_TERMINAL_PROMPT" to "0",
                    "GIT_OPTIONAL_LOCKS" to "0",
                ),
                listOf("/usr/bin/git", "--literal-pathspecs", "-c", "core.fsmonitor=false") + args,
                guestWorkspacePath = guestPath,
                emulateHardLinks = false,
                outputFile = log,
            )
            try {
                runCatching { process.outputStream.close() }
                val done = withTimeoutOrNull(timeoutMs) {
                    while (process.isAlive && log.length() <= maxBytes) delay(40)
                    true
                } ?: false
                if (!done) {
                    process.destroyForcibly()
                    return CmdOutput(124, "Git command timed out", false)
                }
                val truncated = log.length() > maxBytes
                if (truncated && process.isAlive) process.destroyForcibly()
                val exit = if (truncated) 0 else process.waitFor()
                val text = readBounded(log, maxBytes)
                if (!truncated && exit !in allowedExits) {
                    return CmdOutput(exit, text, false)
                }
                return CmdOutput(exit, text, truncated)
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        } finally {
            log.delete()
        }
    }

    private suspend fun runShell(
        context: Context,
        workspace: File,
        guestPath: String,
        script: String,
        timeoutMs: Long,
    ): CmdOutput {
        val installer = RuntimeInstaller(context)
        val runtime = installer.installedRuntime()
        val log = File.createTempFile("forge-git-sh-", ".log", context.cacheDir)
        try {
            val process = installer.process(
                runtime.proot,
                runtime.rootfs,
                workspace,
                mapOf("GIT_TERMINAL_PROMPT" to "0"),
                listOf("/usr/bin/env", "bash", "-lc", script),
                guestWorkspacePath = guestPath,
                emulateHardLinks = false,
                outputFile = log,
            )
            try {
                runCatching { process.outputStream.close() }
                val done = withTimeoutOrNull(timeoutMs) {
                    while (process.isAlive) delay(60)
                    true
                } ?: false
                if (!done) {
                    process.destroyForcibly()
                    return CmdOutput(124, "Git command timed out", false)
                }
                val exit = process.waitFor()
                val text = readBounded(log, MAX_OUTPUT_BYTES)
                return CmdOutput(exit, text, log.length() > MAX_OUTPUT_BYTES)
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        } finally {
            log.delete()
        }
    }

    private fun readBounded(file: File, limit: Int): String = runCatching {
        if (!file.isFile) return@runCatching ""
        file.inputStream().use { input ->
            val buf = ByteArray(minOf(file.length(), limit.toLong()).toInt())
            var read = 0
            while (read < buf.size) {
                val n = input.read(buf, read, buf.size - read)
                if (n < 0) break
                read += n
            }
            buf.decodeToString(0, read)
        }
    }.getOrDefault("")
}
