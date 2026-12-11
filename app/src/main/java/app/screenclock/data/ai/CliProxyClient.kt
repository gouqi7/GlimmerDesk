package app.screenclock.data.ai

import app.screenclock.data.weather.JsonValue
import app.screenclock.data.weather.num
import app.screenclock.data.weather.parseJson
import app.screenclock.domain.ai.AiUsageSnapshot
import app.screenclock.domain.ai.normalizeManagementBaseUrl
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val CONNECT_TIMEOUT_MS = 8_000
private const val READ_TIMEOUT_MS = 12_000
private const val MAX_BODY_BYTES = 512 * 1024

class CliProxyAuthException : IOException("登录密码错误或未授权（HTTP 401/403）")

fun interface AiHttpTransport {
    /** Returns Pair(httpStatusCode, responseBody). */
    fun get(url: String, password: String): Pair<Int, String>
}

class HttpAiTransport : AiHttpTransport {
    override fun get(url: String, password: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            requestMethod = "GET"
            useCaches = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $password")
            setRequestProperty("X-Management-Key", password)
            setRequestProperty("User-Agent", "GlimmerDesk/0.3.0")
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = if (stream != null) readBounded(stream) else ""
            return code to body
        } finally {
            conn.disconnect()
        }
    }

    private fun readBounded(stream: java.io.InputStream): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        stream.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_BODY_BYTES) throw IOException("响应内容过大")
                out.write(buf, 0, n)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }
}

/**
 * Queries CLI Proxy API Management Center (`/v8/management/usage`, with automatic fallback to `/v0/management/usage`).
 */
class CliProxyClient(
    private val transport: AiHttpTransport = HttpAiTransport(),
) {
    fun fetchUsage(
        rawBaseUrl: String,
        password: String,
        quotaOverride: Long?,
        nowEpochMillis: Long,
    ): AiUsageSnapshot {
        val base = normalizeManagementBaseUrl(rawBaseUrl)
            ?: throw IOException("管理页面网址格式无效")
        if (password.isBlank()) throw IOException("请输入管理登录密码")

        val endpoints = listOf("$base/v8/management/usage", "$base/v0/management/usage")
        var lastError: IOException? = null
        for (url in endpoints) {
            val (code, body) = transport.get(url, password)
            when (code) {
                HttpURLConnection.HTTP_OK -> {
                    val parsed = parseCliProxyUsage(body, quotaOverride, nowEpochMillis)
                    if (parsed != null) return parsed
                    lastError = IOException("无法解析管理中心返回的用量数据")
                }
                HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_FORBIDDEN -> {
                    throw CliProxyAuthException()
                }
                HttpURLConnection.HTTP_NOT_FOUND -> {
                    lastError = IOException("未找到用量接口（HTTP 404）")
                }
                else -> {
                    lastError = IOException("管理中心返回错误（HTTP $code）")
                }
            }
        }
        throw lastError ?: IOException("无法连接管理中心")
    }
}

/**
 * Parses CLI Proxy API Management Center usage JSON responses.
 * Supports both `{ data: { ... } }` envelopes and flat top-level payloads,
 * extracting remaining tokens (or computing from quota), total tokens, requests, and hourly curves.
 */
internal fun parseCliProxyUsage(
    body: String,
    quotaOverride: Long?,
    fetchedAtEpochMillis: Long,
): AiUsageSnapshot? {
    val root = parseJson(body) as? JsonValue.Obj ?: return null
    val data = (root.fields["data"] as? JsonValue.Obj)
        ?: (root.fields["usage"] as? JsonValue.Obj)
        ?: root

    val promptTokens = data.longVal("prompt_tokens", "input_tokens") ?: 0L
    val completionTokens = data.longVal("completion_tokens", "output_tokens") ?: 0L
    val totalTokens = data.longVal("total_tokens", "used_tokens", "tokens")
        ?: (promptTokens + completionTokens).takeIf { it > 0L }
    val totalRequests = data.longVal("total_requests", "requests", "request_count") ?: 0L

    val explicitRemaining = data.longVal("remaining_tokens", "quota_remaining", "balance_tokens", "remaining")
    val serverLimit = data.longVal("token_limit", "quota_limit", "quota", "total_quota", "limit")
    val effectiveLimit = serverLimit ?: quotaOverride

    val hourly = parseHourlySeries(data)
    val resolvedTotal = totalTokens ?: hourly.sum().takeIf { hourly.isNotEmpty() } ?: return null
    val resolvedRemaining = explicitRemaining
        ?: effectiveLimit?.let { (it - resolvedTotal).coerceAtLeast(0L) }

    return AiUsageSnapshot(
        totalTokens = resolvedTotal.coerceAtLeast(0L),
        remainingTokens = resolvedRemaining,
        totalRequests = totalRequests.coerceAtLeast(0L),
        hourlyTokens = hourly.takeLast(24),
        fetchedAtEpochMillis = fetchedAtEpochMillis,
    )
}

private fun parseHourlySeries(data: JsonValue.Obj): List<Long> {
    val candidateKeys = listOf("tokens_by_hour", "usage_by_hour", "hourly", "series", "history", "tokens_by_day")
    val array = candidateKeys.firstNotNullOfOrNull { key ->
        data.fields[key] as? JsonValue.Arr
    } ?: return emptyList()

    return array.items.mapNotNull { item ->
        when (item) {
            is JsonValue.Num -> item.value.toLong().coerceAtLeast(0L)
            is JsonValue.Obj -> {
                item.longVal("total_tokens", "tokens", "value", "used_tokens")
                    ?: run {
                        val p = item.longVal("prompt_tokens", "input_tokens") ?: 0L
                        val c = item.longVal("completion_tokens", "output_tokens") ?: 0L
                        (p + c).coerceAtLeast(0L)
                    }
            }
            else -> null
        }
    }
}

private fun JsonValue.Obj.longVal(vararg keys: String): Long? {
    for (key in keys) {
        val n = num(key)
        if (n != null && n.isFinite()) return n.toLong()
    }
    return null
}
