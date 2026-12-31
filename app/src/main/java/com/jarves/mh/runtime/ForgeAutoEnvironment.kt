package com.jarves.mh.runtime

import com.jarves.mh.model.DevStack
import java.io.File
import java.util.Locale

internal data class PromptEnvPlan(
    val requiredStack: DevStack? = null,
    val label: String? = null,
    val reason: String? = null,
)

/**
 * Automatically detects which runtime toolchain a prompt or workspace needs so users
 * never get stuck with a PWA fallback when asking for a native Android APK or Python app.
 */
internal object ForgeAutoEnvironment {
    private val explicitWebKeywords = listOf(
        "website", "web app", "webapp", "landing page", "static site",
        "html", "css", "javascript", "typescript", "react", "next.js",
        "nextjs", "vite", "vue", "svelte", "pwa", "progressive web app",
        "browser game", "single page app", "spa", "portfolio site",
    )

    private val strongAndroidKeywords = listOf(
        "android app", "native android", "apk", "jetpack compose", "compose ui",
        "kotlin app", "android studio", "gradle", "material3", "material 3",
        "activity", "recyclerview", "room database", "play store",
    )

    private val genericMobileAppKeywords = listOf(
        "build an app", "build me an app", "create an app", "create me an app",
        "make an app", "make me an app", "mobile app", "phone app",
        "checklist app", "todo app", "to-do app", "notes app", "tracker app",
        "calculator app", "timer app", "habit app", "fitness app", "game app",
    )

    private val pythonKeywords = listOf(
        "python", "fastapi", "flask", "django", "pytest", "pandas",
        "numpy", "matplotlib", "streamlit", "pip install", "venv",
        "scraper", "telegram bot", "discord.py",
    )

    fun detectPromptRequirements(
        prompt: String,
        workspaceDir: File? = null,
    ): PromptEnvPlan {
        val text = prompt.lowercase(Locale.US).trim()
        if (text.isEmpty()) return PromptEnvPlan()

        val wantsWebOnly = explicitWebKeywords.any { it in text }
        val strongAndroid = strongAndroidKeywords.any { it in text }
        val genericApp = genericMobileAppKeywords.any { it in text }
        val workspaceIsAndroid = workspaceDir != null && hasAndroidGradleProject(workspaceDir)

        if (strongAndroid || workspaceIsAndroid || (genericApp && !wantsWebOnly)) {
            return PromptEnvPlan(
                requiredStack = DevStack.ANDROID,
                label = "Android SDK",
                reason = "JDK 17, SDK 36 & Gradle for native APK builds",
            )
        }

        val wantsPython = pythonKeywords.any { it in text }
        val workspaceIsPython = workspaceDir != null && hasPythonProject(workspaceDir)
        if (!wantsWebOnly && (wantsPython || workspaceIsPython)) {
            return PromptEnvPlan(
                requiredStack = DevStack.PYTHON,
                label = "Python",
                reason = "Python 3, pip & venv runtime",
            )
        }

        return PromptEnvPlan()
    }

    /**
     * Returns the directory containing an `index.html` entry point so static web / PWA
     * builds (like Cadence) can be launched instantly in the built-in preview server.
     */
    fun findWebPreviewRoot(workspaceDir: File?): File? {
        if (workspaceDir == null || !workspaceDir.isDirectory) return null
        val preferred = listOf("", "dist", "build", "public", "out", "web")
        preferred.forEach { rel ->
            val candidate = if (rel.isEmpty()) workspaceDir else File(workspaceDir, rel)
            if (File(candidate, "index.html").isFile) return candidate
        }
        val skip = setOf(".git", "node_modules", ".gradle", "__pycache__", ".venv")
        val childDirs = workspaceDir.listFiles().orEmpty()
            .filter { it.isDirectory && it.name !in skip }
            .sortedBy { it.name.lowercase(Locale.US) }
        for (dir in childDirs) {
            if (File(dir, "index.html").isFile) return dir
            val dist = File(dir, "dist")
            if (File(dist, "index.html").isFile) return dist
        }
        return null
    }

    private fun hasAndroidGradleProject(root: File): Boolean {
        if (!root.isDirectory) return false
        val hasSettings = listOf("settings.gradle", "settings.gradle.kts")
            .any { File(root, it).isFile }
        val hasManifest = File(root, "app/src/main/AndroidManifest.xml").isFile ||
            File(root, "src/main/AndroidManifest.xml").isFile
        return hasSettings && hasManifest
    }

    private fun hasPythonProject(root: File): Boolean {
        if (!root.isDirectory) return false
        return File(root, "requirements.txt").isFile ||
            File(root, "pyproject.toml").isFile ||
            root.listFiles().orEmpty().any { it.isFile && it.extension.equals("py", ignoreCase = true) }
    }
}
