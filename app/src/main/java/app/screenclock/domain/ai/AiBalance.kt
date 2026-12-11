package app.screenclock.domain.ai

import java.net.URI
import kotlin.math.abs

const val AI_BALANCE_REFRESH_MILLIS: Long = 5L * 60L * 1000L

/** Cached snapshot fetched from CLI Proxy API Management Center. */
data class AiUsageSnapshot(
    val totalTokens: Long,
    val remainingTokens: Long?,
    val totalRequests: Long,
    /** Ordered consumption curve points (oldest -> newest, typically hourly token usage). */
    val hourlyTokens: List<Long>,
    val fetchedAtEpochMillis: Long,
)

/** Persisted user configuration and cached usage for the AI Balance desk widget. */
data class AiBalancePreferences(
    val enabled: Boolean = false,
    val baseUrl: String = "",
    val password: String = "",
    /** Optional cycle token quota used to compute remaining tokens if the backend omits a limit. */
    val tokenQuota: Long? = null,
    val cache: AiUsageSnapshot? = null,
) {
    val isConfigured: Boolean
        get() = normalizeManagementBaseUrl(baseUrl) != null && password.isNotBlank()
}

/**
 * Normalizes a CLI Proxy API Management Center URL entered by the user.
 * Accepts full UI links such as `http://192.168.1.10:8317/management.html`, bare hosts like
 * `192.168.1.10:8317`, or HTTPS reverse-proxy URLs, returning a clean origin/base prefix.
 */
fun normalizeManagementBaseUrl(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val withScheme = if (trimmed.contains("://")) trimmed else "http://$trimmed"
    val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme != "http" && scheme != "https") return null
    val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
    val portPart = if (uri.port > 0) ":${uri.port}" else ""
    var path = uri.path.orEmpty().trimEnd('/')
    val stripSuffixes = listOf(
        "/management.html",
        "/management",
        "/v8/management/usage",
        "/v8/management",
        "/v0/management/usage",
        "/v0/management",
    )
    for (suffix in stripSuffixes) {
        if (path.endsWith(suffix, ignoreCase = true)) {
            path = path.dropLast(suffix.length).trimEnd('/')
            break
        }
    }
    return "$scheme://$host$portPart$path"
}

/** Compact human-readable token formatter (e.g., 1.25M, 854.2K, 980). */
fun formatTokenCount(tokens: Long): String {
    val absVal = abs(tokens)
    val sign = if (tokens < 0) "-" else ""
    return when {
        absVal >= 1_000_000_000L -> "${sign}${"%.2f".format(absVal / 1_000_000_000.0)}B"
        absVal >= 1_000_000L -> "${sign}${"%.2f".format(absVal / 1_000_000.0)}M"
        absVal >= 10_000L -> "${sign}${"%.1f".format(absVal / 1_000.0)}K"
        absVal >= 1_000L -> "${sign}${"%.2f".format(absVal / 1_000.0)}K"
        else -> "$tokens"
    }
}

fun parseQuotaInput(raw: String): Long? {
    val cleaned = raw.trim().replace(",", "").replace("_", "")
    if (cleaned.isEmpty()) return null
    val last = cleaned.lastOrNull()?.uppercaseChar()
    val multiplier = when (last) {
        'K' -> 1_000.0
        'M' -> 1_000_000.0
        'B' -> 1_000_000_000.0
        else -> null
    }
    val numPart = if (multiplier != null) cleaned.dropLast(1) else cleaned
    val value = numPart.toDoubleOrNull() ?: return null
    if (!value.isFinite() || value <= 0.0) return null
    return (value * (multiplier ?: 1.0)).toLong().coerceAtLeast(1L)
}
