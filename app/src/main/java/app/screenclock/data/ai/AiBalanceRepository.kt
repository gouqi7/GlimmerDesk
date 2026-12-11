package app.screenclock.data.ai

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.screenclock.data.settings.clockSettingsStore
import app.screenclock.domain.ai.AiBalancePreferences
import app.screenclock.domain.ai.AiUsageSnapshot
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val AiEnabledKey = booleanPreferencesKey("ai_balance_enabled")
private val AiBaseUrlKey = stringPreferencesKey("ai_balance_base_url")
private val AiPasswordKey = stringPreferencesKey("ai_balance_password")
private val AiQuotaKey = longPreferencesKey("ai_balance_quota")
private val AiTotalTokensKey = longPreferencesKey("ai_balance_total_tokens")
private val AiRemainingTokensKey = longPreferencesKey("ai_balance_remaining_tokens")
private val AiTotalRequestsKey = longPreferencesKey("ai_balance_total_requests")
private val AiHourlySeriesKey = stringPreferencesKey("ai_balance_hourly_series")
private val AiFetchedAtKey = longPreferencesKey("ai_balance_fetched_at")

interface AiBalanceStore {
    val preferences: Flow<AiBalancePreferences>
    suspend fun setEnabled(enabled: Boolean)
    suspend fun saveConnection(baseUrl: String, password: String, quota: Long?)
    suspend fun saveSnapshot(snapshot: AiUsageSnapshot)
    suspend fun clearConnection()
}

/**
 * Persists CLI Proxy API Management Center credentials and latest usage snapshot inside
 * the cloud-backup-excluded `clock_settings` DataStore.
 */
class AiBalanceRepository(private val context: Context) : AiBalanceStore {
    override val preferences: Flow<AiBalancePreferences> = context.clockSettingsStore.data
        .map { it.toAiBalancePreferences() }
        .distinctUntilChanged()
        .catch { error ->
            if (error is IOException) emit(AiBalancePreferences()) else throw error
        }

    override suspend fun setEnabled(enabled: Boolean) {
        context.clockSettingsStore.edit { it[AiEnabledKey] = enabled }
    }

    override suspend fun saveConnection(baseUrl: String, password: String, quota: Long?) {
        context.clockSettingsStore.edit { prefs ->
            prefs[AiBaseUrlKey] = baseUrl.trim()
            prefs[AiPasswordKey] = password.trim()
            if (quota != null && quota > 0L) {
                prefs[AiQuotaKey] = quota
            } else {
                prefs.remove(AiQuotaKey)
            }
        }
    }

    override suspend fun saveSnapshot(snapshot: AiUsageSnapshot) {
        context.clockSettingsStore.edit { prefs ->
            prefs[AiTotalTokensKey] = snapshot.totalTokens
            if (snapshot.remainingTokens != null) {
                prefs[AiRemainingTokensKey] = snapshot.remainingTokens
            } else {
                prefs.remove(AiRemainingTokensKey)
            }
            prefs[AiTotalRequestsKey] = snapshot.totalRequests
            prefs[AiHourlySeriesKey] = snapshot.hourlyTokens.joinToString(",")
            prefs[AiFetchedAtKey] = snapshot.fetchedAtEpochMillis
        }
    }

    override suspend fun clearConnection() {
        context.clockSettingsStore.edit { prefs ->
            prefs.remove(AiBaseUrlKey)
            prefs.remove(AiPasswordKey)
            prefs.remove(AiQuotaKey)
            prefs.remove(AiTotalTokensKey)
            prefs.remove(AiRemainingTokensKey)
            prefs.remove(AiTotalRequestsKey)
            prefs.remove(AiHourlySeriesKey)
            prefs.remove(AiFetchedAtKey)
        }
    }
}

internal fun Preferences.toAiBalancePreferences(): AiBalancePreferences {
    val fetchedAt = this[AiFetchedAtKey]
    val totalTokens = this[AiTotalTokensKey]
    val cache = if (fetchedAt != null && totalTokens != null) {
        val series = this[AiHourlySeriesKey]
            ?.split(',')
            ?.mapNotNull { it.toLongOrNull()?.coerceAtLeast(0L) }
            .orEmpty()
        AiUsageSnapshot(
            totalTokens = totalTokens,
            remainingTokens = this[AiRemainingTokensKey],
            totalRequests = this[AiTotalRequestsKey] ?: 0L,
            hourlyTokens = series,
            fetchedAtEpochMillis = fetchedAt,
        )
    } else {
        null
    }
    return AiBalancePreferences(
        enabled = this[AiEnabledKey] ?: false,
        baseUrl = this[AiBaseUrlKey].orEmpty(),
        password = this[AiPasswordKey].orEmpty(),
        tokenQuota = this[AiQuotaKey],
        cache = cache,
    )
}
