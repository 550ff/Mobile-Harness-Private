package com.jarves.mh.runtime

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ForgeRuntimeManagerTest {
    @Test
    fun rejectsTraversalAndAcceptsNormalRelativePaths() {
        val root = Files.createTempDirectory("forge-tar-safe").toFile()
        try {
            val ok = ForgeRuntimeManager.safeTarTarget(root, "root/.local/bin/agy")
            assertTrue(ok.path.endsWith("root/.local/bin/agy"))

            assertThrows(IllegalArgumentException::class.java) {
                ForgeRuntimeManager.safeTarTarget(root, "../escape")
            }
            assertThrows(IllegalArgumentException::class.java) {
                ForgeRuntimeManager.safeTarTarget(root, "usr/../../escape")
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun allowsChildPathsUnderGuestAbsoluteSymlinkDirectories() {
        val root = Files.createTempDirectory("forge-tar-symlink").toFile()
        try {
            // Simulates Ubuntu's `/var/run -> /run` guest-absolute symlink without breaking extraction.
            val varDir = File(root, "var").apply { mkdirs() }
            Files.createSymbolicLink(File(varDir, "run").toPath(), File("/run").toPath())
            val resolved = ForgeRuntimeManager.safeTarTarget(root, "var/run/lock")
            assertTrue(resolved.toPath().startsWith(root.toPath().toAbsolutePath().normalize()))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun filtersMacosMetadataArtifacts() {
        assertTrue(ForgeRuntimeManager.isMacosMetadata("root/._agy"))
        assertTrue(ForgeRuntimeManager.isMacosMetadata("__MACOSX/file"))
        assertTrue(ForgeRuntimeManager.isMacosMetadata("sub/.DS_Store"))
        assertFalse(ForgeRuntimeManager.isMacosMetadata("root/.local/bin/agy"))
    }

    @Test
    fun computesSha512DigestCorrectly() {
        val file = Files.createTempFile("sha512-test", ".bin").toFile()
        try {
            val data = "forge-studio-checksum-test".toByteArray(Charsets.UTF_8)
            file.writeBytes(data)
            val expected = MessageDigest.getInstance("SHA-512")
                .digest(data)
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            assertEquals(expected, FastDownloadEngine.digest(file, "SHA-512"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun bundleSpecsPointToValidReleaseArtifacts() {
        val agyUrl = ForgeRuntimeManager.releaseUrlFor(ForgeRuntimeManager.AGY_BUNDLE)
        assertTrue(agyUrl.endsWith("/pocketdev-agy-arm64-2026.09.1.tar.zst"))
        assertEquals(64, ForgeRuntimeManager.CORE_BUNDLE.sha256.length)
        assertEquals(64, ForgeRuntimeManager.AGY_BUNDLE.sha256.length)
        assertEquals(64, ForgeRuntimeManager.CLAUDE_BUNDLE.sha256.length)
    }
}
