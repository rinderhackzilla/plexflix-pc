package com.plexcinema.features.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.PlexPinPollResult
import com.plexcinema.domain.model.PlexPinSession
import com.plexcinema.domain.model.PlexServerInfo
import com.plexcinema.domain.model.SeerrConnectionStatus
import com.plexcinema.domain.model.SeerrSessionProblem
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.PlexAuthRepository
import com.plexcinema.domain.repository.SeerrRepository
import com.plexcinema.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Sub-states of the Plex step (spec 07 §5, rows 2a … 2·ServerDown). */
sealed interface PlexPhase {
    data object Idle : PlexPhase
    data object Requesting : PlexPhase
    data class Code(val pin: PlexPinSession, val remainingSeconds: Int, val retry: PlexRetry? = null) : PlexPhase
    data class Searching(val username: String?) : PlexPhase
    data class Connecting(val serverName: String) : PlexPhase
    data class Choose(val servers: List<PlexServerInfo>) : PlexPhase
    data object Connected : PlexPhase
    data object Cancelled : PlexPhase
    data object Expired : PlexPhase
    data object Offline : PlexPhase
    data class NoServer(val username: String?) : PlexPhase
    data class ServerDown(val serverName: String, val canChoose: Boolean) : PlexPhase
}

data class PlexRetry(val seconds: Int, val rateLimited: Boolean)

enum class SeerrSetupError { UNREACHABLE, FAILED, NO_ACCESS, NOT_CONFIGURED, INVALID_URL }

sealed interface SeerrPhase {
    data object Idle : SeerrPhase
    data object Connecting : SeerrPhase
    data class Connected(val username: String?) : SeerrPhase
    data class Error(val kind: SeerrSetupError) : SeerrPhase
}

/**
 * First-run setup (docs/design/07-first-run-onboarding.md). Which step shows is decided by
 * OnboardingStepPolicy in MainActivity; this view model runs the steps and writes the flags.
 * Plex sign-in uses only the existing PIN flow, Seerr only connectWithPlex().
 */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val plexAuthRepository: PlexAuthRepository,
    private val seerrRepository: SeerrRepository,
    private val settingsRepository: SettingsRepository,
    private val mediaRepository: MediaRepository
) : ViewModel() {

    private val _plex = MutableStateFlow<PlexPhase>(PlexPhase.Idle)
    val plex: StateFlow<PlexPhase> = _plex.asStateFlow()

    /** True after the server connected in this run: 2e „Plex ist verbunden“ shows until „Weiter“. */
    private val _plexConfirmPending = MutableStateFlow(false)
    val plexConfirmPending: StateFlow<Boolean> = _plexConfirmPending.asStateFlow()

    private val _seerr = MutableStateFlow<SeerrPhase>(SeerrPhase.Idle)
    val seerr: StateFlow<SeerrPhase> = _seerr.asStateFlow()

    val seerrEnabled: StateFlow<Boolean> =
        settingsRepository.seerrEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val seerrConnection = seerrRepository.connection
    val plexSession = plexAuthRepository.sessionState

    private val _posters = MutableStateFlow<List<MediaItem>>(emptyList())
    val posters: StateFlow<List<MediaItem>> = _posters.asStateFlow()

    private var pinJob: Job? = null
    private var knownServers: List<PlexServerInfo> = emptyList()

    // ---- 1 · Welcome ----

    fun startSetup() = viewModelScope.launch { settingsRepository.setOnboardingWelcomePassed(true) }

    // ---- 2 · Plex ----

    /** Entry into the Plex step: resume a stored PIN, or continue after a sign-in without server, or ask for a code. */
    fun enterPlex() {
        if (_plex.value != PlexPhase.Idle) return
        viewModelScope.launch {
            val session = plexAuthRepository.sessionState.value
            val pending = plexAuthRepository.pendingPinSession()
            when {
                session.authStatus == com.plexcinema.domain.model.PlexAuthStatus.CONNECTED && session.activeServer == null ->
                    searchServers(session.username)
                pending != null && pending.expiresAtEpochMs - System.currentTimeMillis() > 15_000L -> runPin(pending)
                else -> requestPin()
            }
        }
    }

    fun requestPin() {
        pinJob?.cancel()
        _plex.value = PlexPhase.Requesting
        pinJob = viewModelScope.launch {
            when (val res = plexAuthRepository.startPinLogin()) {
                is AppResult.Success -> runPin(res.data)
                is AppResult.Error -> _plex.value = PlexPhase.Offline
            }
        }
    }

    /** Countdown and polling in one loop: one tick a second, a poll every 4 s (backoff after errors, as before). */
    private fun runPin(pin: PlexPinSession) {
        pinJob?.cancel()
        pinJob = viewModelScope.launch {
            var failures = 0
            var nextPollAt = System.currentTimeMillis() + POLL_MS
            while (isActive) {
                val now = System.currentTimeMillis()
                val remaining = ((pin.expiresAtEpochMs - now) / 1000L).toInt()
                if (remaining <= 0) {
                    plexAuthRepository.clearPendingPin()
                    _plex.value = PlexPhase.Expired
                    return@launch
                }
                val current = _plex.value as? PlexPhase.Code
                _plex.value = PlexPhase.Code(pin, remaining, current?.retry?.let {
                    it.copy(seconds = ((nextPollAt - now) / 1000L).toInt().coerceAtLeast(1))
                })
                if (now >= nextPollAt) {
                    when (val res = plexAuthRepository.pollPinStatus(pin)) {
                        is AppResult.Success -> when (val data = res.data) {
                            PlexPinPollResult.Pending -> {
                                failures = 0
                                _plex.value = PlexPhase.Code(pin, remaining)
                                nextPollAt = System.currentTimeMillis() + POLL_MS
                            }
                            PlexPinPollResult.Expired -> {
                                _plex.value = PlexPhase.Expired
                                return@launch
                            }
                            is PlexPinPollResult.Authorized -> {
                                searchServers(data.username)
                                return@launch
                            }
                        }
                        is AppResult.Error -> {
                            failures += 1
                            val wait = backoffMs(failures)
                            nextPollAt = System.currentTimeMillis() + wait
                            _plex.value = PlexPhase.Code(
                                pin, remaining,
                                PlexRetry((wait / 1000L).toInt(), rateLimited = res.error.message.contains("429"))
                            )
                        }
                    }
                }
                delay(1_000L)
            }
        }
    }

    fun cancelPin() {
        pinJob?.cancel()
        viewModelScope.launch { plexAuthRepository.clearPendingPin() }
        _plex.value = PlexPhase.Cancelled
    }

    /** BACK out of the Plex step: stop everything, go back to Welcome. Token and server stay. */
    fun leavePlex() {
        pinJob?.cancel()
        _plex.value = PlexPhase.Idle
        _plexConfirmPending.value = false
        viewModelScope.launch {
            plexAuthRepository.clearPendingPin()
            settingsRepository.setOnboardingWelcomePassed(false)
        }
    }

    fun searchAgain() = viewModelScope.launch { searchServers(plexAuthRepository.sessionState.value.username) }

    private suspend fun searchServers(username: String?) {
        _plex.value = PlexPhase.Searching(username)
        when (val res = plexAuthRepository.discoverServers()) {
            is AppResult.Error -> _plex.value = PlexPhase.Offline
            is AppResult.Success -> {
                // Servers on the home network first (spec 07 §5, 2d start focus).
                knownServers = res.data.sortedByDescending { s -> s.connections.any { it.local && !it.relay } }
                when (knownServers.size) {
                    0 -> _plex.value = PlexPhase.NoServer(username)
                    1 -> connect(knownServers.first())
                    else -> _plex.value = PlexPhase.Choose(knownServers)
                }
            }
        }
    }

    fun selectServer(server: PlexServerInfo) = viewModelScope.launch { connect(server) }

    fun chooseOtherServer() {
        _plex.value = PlexPhase.Choose(knownServers)
    }

    fun retryServer(serverName: String) {
        val server = knownServers.firstOrNull { it.name == serverName }
        if (server == null) searchAgain() else selectServer(server)
    }

    private suspend fun connect(server: PlexServerInfo) {
        _plex.value = PlexPhase.Connecting(server.name)
        when (plexAuthRepository.selectServerAndConnect(server.machineIdentifier)) {
            is AppResult.Success -> {
                _plexConfirmPending.value = true
                _plex.value = PlexPhase.Connected
            }
            is AppResult.Error -> _plex.value = PlexPhase.ServerDown(server.name, canChoose = knownServers.size > 1)
        }
    }

    fun useOtherAccount() {
        pinJob?.cancel()
        _plexConfirmPending.value = false
        viewModelScope.launch {
            plexAuthRepository.logout()
            requestPin()
        }
    }

    fun confirmPlex() {
        _plexConfirmPending.value = false
    }

    /** BACK from Seerr: show 2e again (spec 07 §5, row 3). */
    fun backToPlexConfirm() {
        _plex.value = PlexPhase.Connected
        _plexConfirmPending.value = true
        _seerr.value = SeerrPhase.Idle
    }

    // ---- 3 · Seerr ----

    fun toggleSeerr() = viewModelScope.launch {
        _seerr.value = SeerrPhase.Idle
        settingsRepository.setSeerrEnabled(!seerrEnabled.value)
    }

    fun clearSeerrError() {
        if (_seerr.value is SeerrPhase.Error) _seerr.value = SeerrPhase.Idle
    }

    /** „Seerr verbinden“ (or „Weiter“ with Seerr off). [address] is what the address field shows. */
    fun continueSeerr(address: String) = viewModelScope.launch {
        if (!seerrEnabled.value) {
            settingsRepository.setOnboardingSeerrDecided(true)
            return@launch
        }
        val trimmed = address.trim().trimEnd('/')
        val current = seerrRepository.connection.value
        if (trimmed.isBlank()) {
            _seerr.value = SeerrPhase.Error(SeerrSetupError.NOT_CONFIGURED)
            return@launch
        }
        if (current.status == SeerrConnectionStatus.CONNECTED && trimmed == current.endpoint) {
            settingsRepository.setOnboardingSeerrDecided(true)
            return@launch
        }
        _seerr.value = SeerrPhase.Connecting
        if (trimmed != current.endpoint && seerrRepository.configureEndpoint(trimmed) is AppResult.Error) {
            _seerr.value = SeerrPhase.Error(SeerrSetupError.INVALID_URL)
            return@launch
        }
        when (val res = seerrRepository.connectWithPlex()) {
            is AppResult.Success -> {
                _seerr.value = SeerrPhase.Connected(res.data.username)
                delay(900L)
                settingsRepository.setOnboardingSeerrDecided(true)
            }
            is AppResult.Error -> _seerr.value = SeerrPhase.Error(
                when (seerrRepository.connection.value.problem) {
                    SeerrSessionProblem.UNREACHABLE -> SeerrSetupError.UNREACHABLE
                    SeerrSessionProblem.NO_PERMISSION -> SeerrSetupError.NO_ACCESS
                    else -> SeerrSetupError.FAILED
                }
            )
        }
    }

    fun skipSeerr() = viewModelScope.launch {
        _seerr.value = SeerrPhase.Idle
        settingsRepository.setSeerrEnabled(false)
        settingsRepository.setOnboardingSeerrDecided(true)
    }

    // ---- 4 · Done ----

    /** The poster wall shows the library's own newest titles; the same call warms Home's cache. */
    fun loadPosters() {
        if (_posters.value.isNotEmpty()) return
        viewModelScope.launch {
            val items = (mediaRepository.getRecentlyAdded() as? AppResult.Success)?.data.orEmpty()
            _posters.value = items.filter { it.posterUrl != null }.take(27)
        }
    }

    fun backFromDone() = viewModelScope.launch {
        _seerr.value = SeerrPhase.Idle
        settingsRepository.setOnboardingSeerrDecided(false)
    }

    fun finish() = viewModelScope.launch { settingsRepository.setOnboardingCompleted(true) }

    override fun onCleared() {
        pinJob?.cancel()
    }

    private fun backoffMs(failures: Int): Long {
        if (failures <= 0) return POLL_MS
        val shift = (failures - 1).coerceAtMost(3)
        return (POLL_MS * (1L shl shift)).coerceAtMost(30_000L)
    }

    private companion object {
        const val POLL_MS = 4_000L
    }
}
