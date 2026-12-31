package com.jarves.mh.runtime

import com.jarves.mh.model.DevStack
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ForgeAutoEnvironmentTest {
    @Test
    fun detectsNativeAndroidPromptsAndSkipsExplicitPwaOrWeb() {
        val nativePlan = ForgeAutoEnvironment.detectPromptRequirements(
            "Build me a daily checklist app called Cadence with smooth 120Hz animations",
        )
        assertEquals(DevStack.ANDROID, nativePlan.requiredStack)

        val apkPlan = ForgeAutoEnvironment.detectPromptRequirements(
            "Create a Kotlin Jetpack Compose APK for tracking workouts",
        )
        assertEquals(DevStack.ANDROID, apkPlan.requiredStack)

        val pwaPlan = ForgeAutoEnvironment.detectPromptRequirements(
            "Build a lightweight offline PWA checklist web app using HTML CSS JS",
        )
        assertNull(pwaPlan.requiredStack)
    }

    @Test
    fun detectsPythonPromptRequirements() {
        val plan = ForgeAutoEnvironment.detectPromptRequirements(
            "Create a FastAPI Python backend with SQLite",
        )
        assertEquals(DevStack.PYTHON, plan.requiredStack)
    }

    @Test
    fun findsWebPreviewRootForStaticOrNestedPwaWorkspaces() {
        val root = Files.createTempDirectory("forge-web-preview-test").toFile()
        try {
            assertNull(ForgeAutoEnvironment.findWebPreviewRoot(root))

            val dist = File(root, "dist").apply { mkdirs() }
            File(dist, "index.html").writeText("<!doctype html>")
            assertEquals(dist, ForgeAutoEnvironment.findWebPreviewRoot(root))

            File(root, "index.html").writeText("<!doctype html>")
            assertEquals(root, ForgeAutoEnvironment.findWebPreviewRoot(root))
        } finally {
            root.deleteRecursively()
        }
    }
}
