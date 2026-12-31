package com.jarves.mh.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForgeUsageMonitorTest {
    @Test
    fun detectsQuotaAndCreditExhaustionErrors() {
        assertTrue(ForgeUsageMonitor.isQuotaOrCreditFailure("Your Antigravity account is out of credits."))
        assertTrue(ForgeUsageMonitor.isQuotaOrCreditFailure("HTTP 429 RESOURCE_EXHAUSTED: quota exceeded"))
        assertTrue(ForgeUsageMonitor.isQuotaOrCreditFailure("Rate limit reached, try again later"))
        assertFalse(ForgeUsageMonitor.isQuotaOrCreditFailure("Connection verified"))
        assertFalse(ForgeUsageMonitor.isQuotaOrCreditFailure("Quota remaining: 82%"))
        assertFalse(ForgeUsageMonitor.isQuotaOrCreditFailure("Latency 429ms"))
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

    @Test
    fun parsesStructuredUsageJsonWithBucketsAndResetCountdown() {
        val now = java.time.Instant.parse("2026-12-31T10:00:00Z").toEpochMilli()
        val json = """
            {
              "plan": "Google AI Pro",
              "account": "dev@example.com",
              "buckets": [
                {"label": "Gemini 5h", "window": "5h", "remaining_fraction": 0.82, "reset_time": "2026-12-31T13:14:00Z"},
                {"label": "Gemini Weekly", "window": "weekly", "remaining_percent": 12, "reset_time": "2027-01-05T12:00:00Z"}
              ]
            }
        """.trimIndent()
        val report = ForgeUsageMonitor.parseAgyUsageJson(json, nowMillis = now)
        assertNotNull(report)
        assertEquals(AgyQuotaHealth.LOW, report!!.health)
        assertEquals("Google AI Pro", report.planLabel)
        assertEquals("dev@example.com", report.accountEmail)
        assertEquals(2, report.buckets.size)
        assertEquals(82, report.buckets[0].remainingPercent)
        assertEquals("3h 14m", report.buckets[0].resetInLabel)
        assertEquals(12, report.buckets[1].remainingPercent)
        assertEquals("Weekly", report.buckets[1].windowLabel)
    }

    @Test
    fun parsesSlashUsageWrappedResponseAndRejectsModelListOnlyOutput() {
        val wrapped = """
            {"result":{"response":"Gemini 5h: 74% remaining (resets in 2h 10m)\nClaude Weekly: 90% remaining"}}
        """.trimIndent()
        val report = ForgeUsageMonitor.parseAgyUsageJson(wrapped)
        assertNotNull(report)
        assertEquals(2, report!!.buckets.size)
        assertEquals(74, report.buckets[0].remainingPercent)
        assertEquals("2h 10m", report.buckets[0].resetInLabel)

        val modelsOnly = "* gemini-4-argon-high\n* claude-sonnet-4-6"
        assertNull(ForgeUsageMonitor.parseAgyUsageJson(modelsOnly))
    }
}
