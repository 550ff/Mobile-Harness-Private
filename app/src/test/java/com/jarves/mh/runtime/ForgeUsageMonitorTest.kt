package com.jarves.mh.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForgeUsageMonitorTest {
    @Test
    fun detectsQuotaAndCreditExhaustionErrors() {
        assertTrue(ForgeUsageMonitor.isQuotaOrCreditFailure("Your Antigravity account is out of credits."))
        assertTrue(ForgeUsageMonitor.isQuotaOrCreditFailure("HTTP 429 RESOURCE_EXHAUSTED: quota exceeded"))
        assertTrue(ForgeUsageMonitor.isQuotaOrCreditFailure("Rate limit reached, try again later"))
        assertFalse(ForgeUsageMonitor.isQuotaOrCreditFailure("Connection verified"))
        assertFalse(ForgeUsageMonitor.isQuotaOrCreditFailure(null))
    }

    @Test
    fun formatsTokenCountsCleanly() {
        assertEquals("0", ForgeUsageMonitor.formatTokenCount(0))
        assertEquals("842", ForgeUsageMonitor.formatTokenCount(842))
        assertEquals("12.4k", ForgeUsageMonitor.formatTokenCount(12_400))
        assertEquals("1.5M", ForgeUsageMonitor.formatTokenCount(1_500_000))
    }

    @Test
    fun parsesActiveStatusAndModelsOutput() {
        val raw = """
            Account: dev@example.com
            Plan: Google AI Pro
            Quota remaining: 82% (resets in 4h)
            * gemini-4-argon-high
            * claude-sonnet-4-6
        """.trimIndent()
        val report = ForgeUsageMonitor.parseAgyStatusOutput(raw, exitCode = 0)
        assertEquals(AgyQuotaHealth.ACTIVE, report.health)
        assertEquals("dev@example.com", report.accountEmail)
        assertEquals("Plan: Google AI Pro", report.planLabel)
        assertTrue(report.quotaSummary?.contains("82%") == true)
        assertEquals(2, report.modelsAvailable)
    }

    @Test
    fun parsesLowAndExhaustedQuotaHealth() {
        val low = ForgeUsageMonitor.parseAgyStatusOutput("Quota remaining: 8%\n* gemini-4-argon", exitCode = 0)
        assertEquals(AgyQuotaHealth.LOW, low.health)

        val exhausted = ForgeUsageMonitor.parseAgyStatusOutput("Error: out of credits on Google AI", exitCode = 1)
        assertEquals(AgyQuotaHealth.EXHAUSTED, exhausted.health)

        val signedOut = ForgeUsageMonitor.parseAgyStatusOutput("Please sign in first", exitCode = 1)
        assertEquals(AgyQuotaHealth.SIGNED_OUT, signedOut.health)
    }
}
