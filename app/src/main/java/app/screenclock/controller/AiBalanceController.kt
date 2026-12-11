package app.screenclock.controller

import app.screenclock.data.ai.AiBalanceStore
import app.screenclock.data.ai.CliProxyAuthException
import app.screenclock.data.ai.CliProxyClient
import app.screenclock.domain.ai.AI_BALANCE_REFRESH_MILLIS
import app.screenclock.domain.ai.AiBalancePreferences
import app.screenclock.domain.ai.normalizeManagementBaseUrl
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AiBalanceNotice {
    None,
    InvalidUrl,
    NeedPassword,
    AuthFailed,
    Unavailable,
    Success,
}

data class AiBalancePanel(
    val busy: Boolean = false,
    val notice: AiBalanceNotice = AiBalanceNotice.None,
    val detail: String? = null,
)

/**
 * Manages CLI Proxy API Management Center credentials, periodic foreground polling,
 * and on-demand connection tests without blocking the UI thread.
 */
class AiBalanceController(
    private val scope: CoroutineScope,
    private val store: AiBalanceStore,
    private val client: CliProxyClient = CliProxyClient(),
    private val time: ClockTime = SystemClockTime,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    val prefs: StateFlow<AiBalancePreferences> = store.preferences
        .stateIn(scope, SharingStarted.Eagerly, AiBalancePreferences())

    private val panelState = MutableStateFlow(AiBalancePanel())
    val panel: StateFlow<AiBalancePanel> = panelState.asStateFlow()

    private var foreground = false
    private var inFlight = false

    fun setForeground(visible: Boolean) {
        foreground = visible
        if (visible) refreshIfNeeded()
    }

    fun setEnabled(enabled: Boolean) {
        scope.launchPersisting { store.setEnabled(enabled) }
        if (enabled) refreshIfNeeded(force = true)
    }

    fun saveAndRefresh(rawUrl: String, rawPassword: String, quota: Long?) {
        val normalized = normalizeManagementBaseUrl(rawUrl)
        if (normalized == null) {
            panelState.value = AiBalancePanel(busy = false, notice = AiBalanceNotice.InvalidUrl)
            return
        }
        val password = rawPassword.trim()
        if (password.isEmpty()) {
            panelState.value = AiBalancePanel(busy = false, notice = AiBalanceNotice.NeedPassword)
            return
        }
        scope.launch {
            store.saveConnection(normalized, password, quota)
            fetchNow(normalized, password, quota, reportSuccess = true)
        }
    }

    fun clear() {
        scope.launchPersisting { store.clearConnection() }
        panelState.value = AiBalancePanel()
    }

    fun refreshIfNeeded(force: Boolean = false) {
        val current = prefs.value
        if (!current.enabled || !current.isConfigured) return
        if (!force && !foreground) return
        val last = current.cache?.fetchedAtEpochMillis ?: 0L
        if (!force && (time.nowMillis() - last) < AI_BALANCE_REFRESH_MILLIS) return
        scope.launch {
            fetchNow(current.baseUrl, current.password, current.tokenQuota, reportSuccess = force)
        }
    }

    private suspend fun fetchNow(
        baseUrl: String,
        password: String,
        quota: Long?,
        reportSuccess: Boolean,
    ) {
        if (inFlight) return
        inFlight = true
        panelState.value = panelState.value.copy(busy = true, notice = AiBalanceNotice.None, detail = null)
        try {
            val snapshot = withContext(io) {
                client.fetchUsage(
                    rawBaseUrl = baseUrl,
                    password = password,
                    quotaOverride = quota,
                    nowEpochMillis = time.nowMillis(),
                )
            }
            store.saveSnapshot(snapshot)
            panelState.value = AiBalancePanel(
                busy = false,
                notice = if (reportSuccess) AiBalanceNotice.Success else AiBalanceNotice.None,
            )
        } catch (_: CliProxyAuthException) {
            panelState.value = AiBalancePanel(busy = false, notice = AiBalanceNotice.AuthFailed)
        } catch (error: IOException) {
            panelState.value = AiBalancePanel(
                busy = false,
                notice = AiBalanceNotice.Unavailable,
                detail = error.message,
            )
        } finally {
            inFlight = false
        }
    }
}
