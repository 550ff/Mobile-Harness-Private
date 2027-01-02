package com.jarves.mh.engine

import com.jarves.mh.model.RamFit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogTest {

    @Test
    fun recommendsTurboModelForSixGbDeviceLikeIqooZ10x() {
        val default6gb = ModelCatalog.recommendedDefaultForRam(totalRamGb = 6)
        assertEquals("qwen35-0.8b-turbo", default6gb.id)

        val default8gb = ModelCatalog.recommendedDefaultForRam(totalRamGb = 8)
        assertEquals("gemma4-e2b-vision", default8gb.id)
    }

    @Test
    fun evaluatesRamFitAccurately() {
        val turbo = ModelCatalog.builtInModels.first { it.id == "qwen35-0.8b-turbo" }
        val gemma4 = ModelCatalog.builtInModels.first { it.id == "gemma4-e2b-vision" }

        assertEquals(RamFit.OPTIMAL, ModelCatalog.evaluateRamFit(turbo, 6))
        assertEquals(RamFit.TIGHT, ModelCatalog.evaluateRamFit(gemma4, 6))
        assertEquals(RamFit.OPTIMAL, ModelCatalog.evaluateRamFit(gemma4, 8))
    }

    @Test
    fun builtInModelsUseHttpsUngatedUrls() {
        ModelCatalog.builtInModels.forEach { spec ->
            assertTrue(spec.downloadUrl.startsWith("https://huggingface.co/litert-community/"))
            assertTrue(spec.fileName.endsWith(".litertlm"))
        }
    }

    @Test
    fun formatsBytesCleanly() {
        assertEquals("512 B", ModelCatalog.formatBytes(512))
        assertEquals("512 KB", ModelCatalog.formatBytes(512 * 1024L))
        assertEquals("1.50 GB", ModelCatalog.formatBytes((1.5 * 1024 * 1024 * 1024).toLong()))
    }
}
