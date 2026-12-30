package com.jarves.mh.runtime

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForgeWorkspaceIntelTest {
    @Test
    fun parsesGitHeadBranchAndDetachedSha() {
        assertEquals("main", ForgeWorkspaceIntel.parseGitHead("ref: refs/heads/main\n"))
        assertEquals("rebuild/forge-mono", ForgeWorkspaceIntel.parseGitHead("ref: refs/heads/rebuild/forge-mono"))
        assertEquals("0e426e2", ForgeWorkspaceIntel.parseGitHead("0e426e2087fd3b95b2750d49357f1dd4eb2f51d5\n"))
        assertNull(ForgeWorkspaceIntel.parseGitHead("   "))
    }

    @Test
    fun parsesOpenAiAndArrayModelCatalogs() {
        val openAi = """{"data":[{"id":"claude-sonnet-4-5"},{"id":"claude-haiku-4-5"},{"id":"claude-sonnet-4-5"},{"id":""}]}"""
        assertEquals(listOf("claude-haiku-4-5", "claude-sonnet-4-5"), ForgeWorkspaceIntel.parseModelIds(openAi))
        assertEquals(listOf("llama-3.3"), ForgeWorkspaceIntel.parseModelIds("""[{"id":"llama-3.3"}]"""))
        assertTrue(ForgeWorkspaceIntel.parseModelIds("{not-json").isEmpty())
    }

    @Test
    fun formatsByteSizesCleanly() {
        assertEquals("0 B", ForgeWorkspaceIntel.formatBytes(0))
        assertEquals("512 B", ForgeWorkspaceIntel.formatBytes(512))
        assertEquals("2.0 KB", ForgeWorkspaceIntel.formatBytes(2_048))
        assertEquals("1.5 MB", ForgeWorkspaceIntel.formatBytes(1_572_864))
    }

    @Test
    fun inspectsAndroidWorkspaceAndSkipsIgnoredDirectories() {
        val root = Files.createTempDirectory("forge-intel-test").toFile()
        try {
            File(root, "settings.gradle.kts").writeText("rootProject.name = \"Demo\"")
            File(root, "app/src/main/AndroidManifest.xml").apply {
                parentFile?.mkdirs()
                writeText("<manifest/>")
            }
            File(root, ".git/HEAD").apply {
                parentFile?.mkdirs()
                writeText("ref: refs/heads/feat/mono-ui\n")
            }
            File(root, "node_modules/ignored.js").apply {
                parentFile?.mkdirs()
                writeText("console.log('skip')")
            }

            val intel = ForgeWorkspaceIntel.inspectWorkspace(root, "p1")
            assertEquals("ANDROID", intel.stackLabel)
            assertEquals("feat/mono-ui", intel.gitBranch)
            assertEquals(2, intel.fileCount)
            assertFalse(intel.truncated)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsTraversalOutsideAllowedGatewayLogs() {
        assertTrue(ForgeWorkspaceIntel.isValidLogName("server.log"))
        assertTrue(ForgeWorkspaceIntel.isValidLogName("install.log"))
        assertFalse(ForgeWorkspaceIntel.isValidLogName("../data/freeapi.db"))
        assertFalse(ForgeWorkspaceIntel.isValidLogName("other.log"))
    }
}
