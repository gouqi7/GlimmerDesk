package app.screenclock.domain.ai

import app.screenclock.data.ai.AiHttpTransport
import app.screenclock.data.ai.CliProxyAuthException
import app.screenclock.data.ai.CliProxyClient
import app.screenclock.data.ai.parseCliProxyUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AiBalanceTest {
    @Test
    fun normalizesManagementUrlsFromWebUiOrBareHost() {
        assertEquals(
            "http://192.168.1.10:8317",
            normalizeManagementBaseUrl("http://192.168.1.10:8317/management.html"),
        )
        assertEquals(
            "http://192.168.1.10:8317",
            normalizeManagementBaseUrl("192.168.1.10:8317/management/"),
        )
        assertEquals(
            "https://proxy.example.com",
            normalizeManagementBaseUrl("https://proxy.example.com/v8/management/usage"),
        )
        assertEquals(
            "https://proxy.example.com/sub",
            normalizeManagementBaseUrl("https://proxy.example.com/sub/management.html"),
        )
        assertNull(normalizeManagementBaseUrl(""))
        assertNull(normalizeManagementBaseUrl("ftp://192.168.1.10:8317"))
    }

    @Test
    fun formatsTokensAndParsesQuotaShorthand() {
        assertEquals("0", formatTokenCount(0))
        assertEquals("842", formatTokenCount(842))
        assertEquals("12.3K", formatTokenCount(12_300))
        assertEquals("2.50M", formatTokenCount(2_500_000))
        assertEquals("1.20B", formatTokenCount(1_200_000_000))

        assertEquals(2_000_000L, parseQuotaInput("2000000"))
        assertEquals(2_000_000L, parseQuotaInput("2,000,000"))
        assertEquals(2_500_000L, parseQuotaInput("2.5M"))
        assertEquals(500_000L, parseQuotaInput("500k"))
        assertEquals(1_000_000_000L, parseQuotaInput("1B"))
        assertNull(parseQuotaInput(""))
        assertNull(parseQuotaInput("abc"))
    }

    @Test
    fun parsesEnvelopedUsageWithHourlyCurveAndQuotaFallback() {
        val body = """
            {
              "data": {
                "total_tokens": 420000,
                "total_requests": 128,
                "tokens_by_hour": [
                  {"hour": "08:00", "total_tokens": 12000},
                  {"hour": "09:00", "total_tokens": 35000},
                  {"hour": "10:00", "total_tokens": 28000}
                ]
              }
            }
        """.trimIndent()
        val snap = parseCliProxyUsage(body, quotaOverride = 2_000_000L, fetchedAtEpochMillis = 1234L)
        assertNotNull(snap)
        assertEquals(420_000L, snap!!.totalTokens)
        assertEquals(1_580_000L, snap.remainingTokens)
        assertEquals(128L, snap.totalRequests)
        assertEquals(listOf(12_000L, 35_000L, 28_000L), snap.hourlyTokens)
        assertEquals(1234L, snap.fetchedAtEpochMillis)
    }

    @Test
    fun clientFallsBackFromV8ToV0AndSurfacesAuthFailure() {
        val requested = mutableListOf<String>()
        val fallbackClient = CliProxyClient(
            transport = AiHttpTransport { url, _ ->
                requested += url
                if (url.contains("/v8/")) {
                    404 to "not found"
                } else {
                    200 to """{"total_tokens": 1500, "remaining_tokens": 8500, "total_requests": 7, "tokens_by_hour": [300, 500, 700]}"""
                }
            },
        )
        val snap = fallbackClient.fetchUsage("http://192.168.1.8:8317/management.html", "secret", null, 999L)
        assertEquals(
            listOf(
                "http://192.168.1.8:8317/v8/management/usage",
                "http://192.168.1.8:8317/v0/management/usage",
            ),
            requested,
        )
        assertEquals(8_500L, snap.remainingTokens)
        assertEquals(listOf(300L, 500L, 700L), snap.hourlyTokens)

        val authClient = CliProxyClient(transport = AiHttpTransport { _, _ -> 401 to "unauthorized" })
        try {
            authClient.fetchUsage("http://192.168.1.8:8317", "wrong", null, 999L)
            fail("Expected CliProxyAuthException")
        } catch (expected: CliProxyAuthException) {
            assertTrue(expected.message!!.contains("401"))
        }
    }
}
