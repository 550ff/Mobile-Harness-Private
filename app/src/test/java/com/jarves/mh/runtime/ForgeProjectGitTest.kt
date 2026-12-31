package com.jarves.mh.runtime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ForgeProjectGitTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun parsesPorcelainV1ZRecordsAndIgnoresIncompleteTail() {
        val raw = " M app/Main.kt\u0000" +
            "A  new file.kt\u0000" +
            "?? untracked.txt\u0000" +
            "UU conflict.kt\u0000" +
            "!! ignored.log\u0000" +
            " M incomplete"
        val entries = ForgeProjectGit.parseGitStatusPorcelain(raw)
        assertEquals(4, entries.size)
        assertEquals("conflict.kt", entries[0].path)
        assertTrue(entries[0].conflicted)
        assertEquals("!", entries[0].badge)

        assertEquals("new file.kt", entries[1].path)
        assertTrue(entries[1].staged)
        assertEquals("A", entries[1].badge)

        assertEquals("app/Main.kt", entries[2].path)
        assertTrue(entries[2].modified)
        assertEquals("M", entries[2].badge)

        assertEquals("untracked.txt", entries[3].path)
        assertTrue(entries[3].untracked)
        assertEquals("?", entries[3].badge)
    }

    @Test
    fun extractsOriginUrlAndShortRepoLabel() {
        val config = """
            [core]
                bare = false
            [remote "upstream"]
                url = https://github.com/techjarves/Mobile-Harness.git
            [remote "origin"]
                url = https://github.com/550ff/Mobile-Harness-Private.git
                fetch = +refs/heads/*:refs/remotes/origin/*
        """.trimIndent()
        val url = ForgeProjectGit.parseGitRemoteUrl(config)
        assertEquals("https://github.com/550ff/Mobile-Harness-Private.git", url)
        assertEquals("550ff/Mobile-Harness-Private", ForgeProjectGit.shortRepoLabel(url!!))
        assertEquals("550ff/repo", ForgeProjectGit.shortRepoLabel("git@github.com:550ff/repo.git"))
        assertNull(ForgeProjectGit.parseGitRemoteUrl("[core]\n bare = false"))
    }

    @Test
    fun validatesHttpsGitUrls() {
        assertEquals(
            "https://github.com/550ff/Mobile-Harness-Private.git",
            ForgeProjectGit.validateHttpsGitUrl(" https://github.com/550ff/Mobile-Harness-Private.git "),
        )
        assertThrows(IllegalArgumentException::class.java) {
            ForgeProjectGit.validateHttpsGitUrl("http://github.com/550ff/repo.git")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ForgeProjectGit.validateHttpsGitUrl("https://localhost/owner/repo.git")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ForgeProjectGit.validateHttpsGitUrl("https://user:pass@github.com/owner/repo.git")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ForgeProjectGit.validateHttpsGitUrl("https://github.com/only-owner")
        }
    }

    @Test
    fun commitPushScriptQuotesMessageSafelyAndPushes() {
        assumeTrue(File("/usr/bin/git").canExecute() && File("/bin/bash").canExecute())
        val remote = temp.newFolder("remote.git")
        exec(remote, "git", "init", "--bare", "-q")
        val work = temp.newFolder("work")
        exec(work, "git", "init", "-q")
        exec(work, "git", "remote", "add", "origin", remote.absolutePath)
        File(work, "readme.txt").writeText("hello")

        val msg = "feat: it's \"quoted\" \$(touch pwned)"
        val script = File(temp.root, "commit.sh").apply {
            writeText(ForgeProjectGit.createGitCommitPushScript(msg, "/nonexistent/gh"))
        }
        val env = mapOf("HOME" to temp.root.absolutePath, "GIT_CONFIG_NOSYSTEM" to "1")
        val (exit, out) = exec(work, "/bin/bash", script.absolutePath, env = env)
        assertEquals(out, 0, exit)
        val (_, log) = exec(remote, "git", "log", "--all", "--format=%s")
        assertEquals(msg, log.trim())
    }

    private fun exec(dir: File, vararg cmd: String, env: Map<String, String> = emptyMap()): Pair<Int, String> {
        val proc = ProcessBuilder(*cmd)
            .directory(dir)
            .redirectErrorStream(true)
            .apply { environment().putAll(env) }
            .start()
        val out = proc.inputStream.bufferedReader().readText()
        return proc.waitFor() to out
    }
}
