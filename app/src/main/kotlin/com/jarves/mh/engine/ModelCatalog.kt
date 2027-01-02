package com.jarves.mh.engine

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import com.jarves.mh.model.LocalModelSpec
import com.jarves.mh.model.ModelTier
import com.jarves.mh.model.RamFit
import java.io.File
import java.util.Locale

/**
 * Curated ungated Apache-2.0 LiteRT-LM models tuned for 6 GB+ Android phones (e.g. iQOO Z10x).
 * Zero Hugging Face token required for direct 1-tap downloads, plus arbitrary local `.litertlm` imports.
 */
object ModelCatalog {
    val builtInModels: List<LocalModelSpec> = listOf(
        LocalModelSpec(
            id = "qwen35-0.8b-turbo",
            name = "Qwen 3.5 0.8B",
            subtitle = "Ultra-fast replies · lowest RAM · ideal for rapid training",
            fileName = "Qwen3.5-0.8B_mixed48_h1024.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/Qwen3.5-0.8B/resolve/main/Qwen3.5-0.8B_mixed48_h1024.litertlm",
            expectedSizeBytes = 515_000_000L,
            minRamGb = 4,
            recommendedRamGb = 6,
            tier = ModelTier.TURBO,
            supportsVision = false,
            defaultContextTokens = 2048,
        ),
        LocalModelSpec(
            id = "qwen25-1.5b-balanced",
            name = "Qwen 2.5 1.5B",
            subtitle = "Smarter daily routines, instructions & study help",
            fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            expectedSizeBytes = 1_597_931_520L,
            minRamGb = 6,
            recommendedRamGb = 6,
            tier = ModelTier.BALANCED,
            supportsVision = false,
            defaultContextTokens = 4096,
        ),
        LocalModelSpec(
            id = "gemma4-e2b-vision",
            name = "Gemma 4 E2B",
            subtitle = "Flagship multimodal (Text + Camera/Photos) · Apache 2.0",
            fileName = "gemma-4-E2B-it.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
            expectedSizeBytes = 2_680_000_000L,
            minRamGb = 6,
            recommendedRamGb = 8,
            tier = ModelTier.MULTIMODAL,
            supportsVision = true,
            defaultContextTokens = 2048,
        ),
    )

    fun modelsDir(context: Context): File = File(context.filesDir, "models").apply { mkdirs() }

    fun fileFor(context: Context, spec: LocalModelSpec): File =
        spec.customAbsolutePath?.let(::File) ?: File(modelsDir(context), spec.fileName)

    fun isInstalled(context: Context, spec: LocalModelSpec): Boolean {
        val file = fileFor(context, spec)
        if (!file.isFile) return false
        val minBytes = if (spec.isCustomImport) 1_024L else (spec.expectedSizeBytes * 0.70).toLong().coerceAtLeast(10_000_000L)
        return file.length() >= minBytes
    }

    /** Discovers any custom `.litertlm` models imported into app-private `files/models/`. */
    fun discoverAllModels(context: Context): List<LocalModelSpec> {
        val builtInNames = builtInModels.mapTo(mutableSetOf()) { it.fileName }
        val customFiles = modelsDir(context)
            .listFiles { file -> file.isFile && file.name.endsWith(".litertlm", ignoreCase = true) && file.name !in builtInNames }
            .orEmpty()
            .sortedBy { it.name.lowercase(Locale.US) }

        val customSpecs = customFiles.map { file ->
            LocalModelSpec(
                id = "custom:${file.name}",
                name = file.name.removeSuffix(".litertlm").take(32),
                subtitle = "Imported local file · ${formatBytes(file.length())}",
                fileName = file.name,
                downloadUrl = "",
                expectedSizeBytes = file.length(),
                minRamGb = 4,
                recommendedRamGb = 6,
                tier = ModelTier.CUSTOM,
                supportsVision = file.name.contains("gemma-4", ignoreCase = true) || file.name.contains("vl", ignoreCase = true),
                defaultContextTokens = 2048,
                isCustomImport = true,
                customAbsolutePath = file.absolutePath,
            )
        }
        return builtInModels + customSpecs
    }

    fun evaluateRamFit(spec: LocalModelSpec, totalRamGb: Int): RamFit = when {
        totalRamGb >= spec.recommendedRamGb -> RamFit.OPTIMAL
        totalRamGb >= spec.minRamGb -> RamFit.TIGHT
        else -> RamFit.HEAVY
    }

    fun recommendedDefaultForRam(totalRamGb: Int): LocalModelSpec = when {
        totalRamGb >= 8 -> builtInModels.first { it.id == "gemma4-e2b-vision" }
        else -> builtInModels.first { it.id == "qwen35-0.8b-turbo" }
    }

    fun deviceTotalRamGb(context: Context): Int = runCatching {
        val am = context.getSystemService(ActivityManager::class.java) ?: return@runCatching 6
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        ((info.totalMem + 512L * 1024L * 1024L) / (1024L * 1024L * 1024L)).toInt().coerceAtLeast(2)
    }.getOrDefault(6)

    fun availableStorageBytes(context: Context): Long = runCatching {
        StatFs(context.filesDir.absolutePath).availableBytes
    }.getOrDefault(0L)

    fun formatBytes(bytes: Long): String {
        val v = bytes.coerceAtLeast(0L)
        return when {
            v >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", v / 1_073_741_824.0)
            v >= 1_048_576L -> String.format(Locale.US, "%.1f MB", v / 1_048_576.0)
            v >= 1_024L -> String.format(Locale.US, "%.0f KB", v / 1_024.0)
            else -> "$v B"
        }
    }
}
