package com.plexcinema.features.settings

import com.plexcinema.core.designsystem.components.focusRing
import com.plexcinema.core.common.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.plexcinema.core.designsystem.R as DesignR
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.plexcinema.core.common.AppResult
import com.plexcinema.core.designsystem.components.CinemaPillButton
import com.plexcinema.core.designsystem.components.PlexflixBrandMark
import com.plexcinema.core.designsystem.components.PlexflixWordmarkLogo
import com.plexcinema.core.designsystem.components.QrCodeBox
import com.plexcinema.core.designsystem.preview.TvPreview
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.PlexCinemaTheme
import com.plexcinema.domain.model.PlexAuthStatus
import com.plexcinema.domain.model.PlexConnectionCandidate
import com.plexcinema.domain.model.PlexLibrarySection
import com.plexcinema.domain.model.PlexPinPollResult
import com.plexcinema.domain.model.PlexPinSession
import com.plexcinema.domain.model.PlexServerInfo
import com.plexcinema.domain.model.PlexServerStatus
import com.plexcinema.domain.model.PlexSessionSnapshot
import com.plexcinema.domain.repository.PlexAuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class ConnectFlowLocalState(
    val isBusy: Boolean = false,
    val activePin: PlexPinSession? = null,
    val remainingSeconds: Int = 0,
    val needsServerSelection: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class PlexConnectUiState(
    val isBusy: Boolean = false,
    val pinCode: String? = null,
    val pinLinkUrl: String? = null,
    val remainingSeconds: Int = 0,
    val needsServerSelection: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val session: PlexSessionSnapshot = PlexSessionSnapshot()
)

@HiltViewModel
class PlexConnectViewModel @Inject constructor(
    private val plexAuthRepository: PlexAuthRepository
) : ViewModel() {

    private val localState = MutableStateFlow(ConnectFlowLocalState())
    private var pollingJob: Job? = null
    private var countdownJob: Job? = null

    val uiState: StateFlow<PlexConnectUiState> = combine(
        plexAuthRepository.sessionState,
        localState
    ) { session, local ->
        PlexConnectUiState(
            isBusy = local.isBusy,
            pinCode = local.activePin?.code,
            pinLinkUrl = local.activePin?.linkUrl,
            remainingSeconds = local.remainingSeconds,
            needsServerSelection = local.needsServerSelection,
            statusMessage = local.statusMessage,
            errorMessage = local.errorMessage ?: session.lastError,
            session = session
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlexConnectUiState(session = plexAuthRepository.sessionState.value)
    )

    fun startPinLogin() {
        stopPinJobs()
        localState.update {
            it.copy(
                isBusy = true,
                activePin = null,
                needsServerSelection = false,
                statusMessage = AppText.pick("Erzeuge sicheren PIN-Code über clients.plex.tv …", "Creating a secure PIN code via clients.plex.tv …"),
                errorMessage = null
            )
        }
        viewModelScope.launch {
            when (val res = plexAuthRepository.startPinLogin()) {
                is AppResult.Success -> {
                    val pin = res.data
                    localState.update {
                        it.copy(
                            isBusy = false,
                            activePin = pin,
                            remainingSeconds = pin.expiresInSeconds.coerceAtLeast(1),
                            statusMessage = AppText.pick("Warte auf Freigabe über plex.tv/link …", "Waiting for approval at plex.tv/link …"),
                            errorMessage = null
                        )
                    }
                    startCountdown(pin)
                    startPolling(pin)
                }
                is AppResult.Error -> {
                    localState.update {
                        it.copy(
                            isBusy = false,
                            activePin = null,
                            statusMessage = null,
                            errorMessage = res.error.message
                        )
                    }
                }
            }
        }
    }

    fun cancelPinLogin() {
        stopPinJobs()
        localState.update {
            it.copy(
                isBusy = false,
                activePin = null,
                remainingSeconds = 0,
                statusMessage = null,
                errorMessage = null
            )
        }
    }

    fun discoverAndPickServer() {
        viewModelScope.launch {
            localState.update {
                it.copy(
                    isBusy = true,
                    statusMessage = AppText.pick("Suche verfügbare Plex Media Server …", "Looking for available Plex Media Servers …"),
                    errorMessage = null
                )
            }
            when (val res = plexAuthRepository.discoverServers()) {
                is AppResult.Success -> {
                    val servers = res.data
                    when {
                        servers.isEmpty() -> {
                            localState.update {
                                it.copy(
                                    isBusy = false,
                                    needsServerSelection = false,
                                    statusMessage = null,
                                    errorMessage = AppText.pick("Kein Plex Media Server im Konto gefunden.", "No Plex Media Server found in the account.")
                                )
                            }
                        }
                        servers.size == 1 && !localState.value.needsServerSelection -> {
                            connectServerInternal(servers.first().machineIdentifier)
                        }
                        else -> {
                            localState.update {
                                it.copy(
                                    isBusy = false,
                                    needsServerSelection = true,
                                    statusMessage = AppText.pick("Bitte Plex Media Server auswählen.", "Please choose a Plex Media Server."),
                                    errorMessage = null
                                )
                            }
                        }
                    }
                }
                is AppResult.Error -> {
                    localState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = null,
                            errorMessage = res.error.message
                        )
                    }
                }
            }
        }
    }

    fun showServerPicker() {
        localState.update {
            it.copy(
                needsServerSelection = true,
                statusMessage = AppText.pick("Lade Server-Liste …", "Loading server list …"),
                errorMessage = null
            )
        }
        discoverAndPickServer()
    }

    fun selectServer(machineIdentifier: String) {
        viewModelScope.launch {
            connectServerInternal(machineIdentifier)
        }
    }

    fun refreshLibraries() {
        viewModelScope.launch {
            localState.update {
                it.copy(
                    isBusy = true,
                    statusMessage = AppText.pick("Aktualisiere Plex-Bibliotheken …", "Refreshing Plex libraries …"),
                    errorMessage = null
                )
            }
            when (val res = plexAuthRepository.refreshLibraries()) {
                is AppResult.Success -> {
                    localState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = AppText.pick("${res.data.size} Bibliotheken synchronisiert.", "${res.data.size} libraries synced."),
                            errorMessage = null
                        )
                    }
                }
                is AppResult.Error -> {
                    localState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = null,
                            errorMessage = res.error.message
                        )
                    }
                }
            }
        }
    }

    fun logout() {
        stopPinJobs()
        viewModelScope.launch {
            localState.update {
                it.copy(
                    isBusy = true,
                    activePin = null,
                    needsServerSelection = false,
                    statusMessage = AppText.pick("Entferne Sitzung und kryptografische Schlüssel …", "Removing session and cryptographic keys …"),
                    errorMessage = null
                )
            }
            plexAuthRepository.logout()
            localState.value = ConnectFlowLocalState(
                statusMessage = AppText.pick("Erfolgreich abgemeldet.", "Signed out.")
            )
        }
    }

    private fun startCountdown(pin: PlexPinSession) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            while (isActive) {
                val remainingMs = (pin.expiresAtEpochMs - System.currentTimeMillis()).coerceAtLeast(0L)
                val sec = (remainingMs / 1000L).toInt()
                localState.update { it.copy(remainingSeconds = sec) }
                if (sec <= 0) break
                delay(1_000L)
            }
        }
    }

    private fun startPolling(pin: PlexPinSession) {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            var failures = 0
            while (isActive) {
                delay(if (failures == 0) 4_000L else backoffDelayMs(failures))
                if (System.currentTimeMillis() >= pin.expiresAtEpochMs) {
                    localState.update {
                        it.copy(
                            activePin = null,
                            remainingSeconds = 0,
                            statusMessage = null,
                            errorMessage = AppText.pick("PIN abgelaufen. Bitte einen neuen Code anfordern.", "PIN expired. Please request a new code.")
                        )
                    }
                    stopPinJobs()
                    break
                }
                    when (val pollRes = plexAuthRepository.pollPinStatus(pin)) {
                    is AppResult.Success -> {
                        failures = 0
                        when (pollRes.data) {
                            PlexPinPollResult.Pending -> Unit
                            PlexPinPollResult.Expired -> {
                                stopPinJobs()
                                localState.update {
                                    it.copy(
                                        activePin = null,
                                        remainingSeconds = 0,
                                        statusMessage = null,
                                        errorMessage = AppText.pick("PIN abgelaufen. Bitte einen neuen Code anfordern.", "PIN expired. Please request a new code.")
                                    )
                                }
                                break
                            }
                            is PlexPinPollResult.Authorized -> {
                                countdownJob?.cancel()
                                countdownJob = null
                                pollingJob = null
                                localState.update {
                                    it.copy(
                                        isBusy = true,
                                        activePin = null,
                                        remainingSeconds = 0,
                                        statusMessage = AppText.pick("Anmeldung bestätigt. Suche Plex Media Server …", "Sign-in confirmed. Looking for Plex Media Servers …"),
                                        errorMessage = null
                                    )
                                }
                                viewModelScope.launch {
                                    discoverAfterAuthorization()
                                }
                                break
                            }
                        }
                    }
                    is AppResult.Error -> {
                        failures += 1
                        val waitSec = backoffDelayMs(failures) / 1000
                        val prefix = if (pollRes.error.message.contains("429")) {
                            AppText.pick("Plex Rate-Limit", "Plex rate limit")
                        } else {
                            AppText.pick("Verbindung unterbrochen", "Connection interrupted")
                        }
                        localState.update {
                            it.copy(
                                statusMessage = AppText.pick("$prefix – neuer Versuch in ${waitSec}s …", "$prefix – retrying in ${waitSec}s …")
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun discoverAfterAuthorization() {
        when (val res = plexAuthRepository.discoverServers()) {
            is AppResult.Success -> {
                val servers = res.data
                when {
                    servers.isEmpty() -> {
                        localState.update {
                            it.copy(
                                isBusy = false,
                                needsServerSelection = false,
                                statusMessage = null,
                                errorMessage = AppText.pick("Konto angemeldet, aber kein Plex Media Server gefunden.", "Account signed in, but no Plex Media Server found.")
                            )
                        }
                    }
                    servers.size == 1 -> {
                        connectServerInternal(servers.first().machineIdentifier)
                    }
                    else -> {
                        localState.update {
                            it.copy(
                                isBusy = false,
                                needsServerSelection = true,
                                statusMessage = AppText.pick("${servers.size} Server gefunden – bitte wählen.", "${servers.size} servers found – please choose."),
                                errorMessage = null
                            )
                        }
                    }
                }
            }
            is AppResult.Error -> {
                localState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = null,
                        errorMessage = res.error.message
                    )
                }
            }
        }
    }

    private suspend fun connectServerInternal(machineIdentifier: String) {
        localState.update {
            it.copy(
                isBusy = true,
                statusMessage = AppText.pick("Verbinde verschlüsselt mit Plex Media Server …", "Connecting encrypted to the Plex Media Server …"),
                errorMessage = null
            )
        }
        when (val res = plexAuthRepository.selectServerAndConnect(machineIdentifier)) {
            is AppResult.Success -> {
                localState.update {
                    it.copy(
                        isBusy = false,
                        needsServerSelection = false,
                        statusMessage = AppText.pick("Verbunden · ${res.data.size} Bibliotheken geladen.", "Connected · ${res.data.size} libraries loaded."),
                        errorMessage = null
                    )
                }
            }
            is AppResult.Error -> {
                localState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = null,
                        errorMessage = res.error.message
                    )
                }
            }
        }
    }

    private fun stopPinJobs() {
        pollingJob?.cancel()
        pollingJob = null
        countdownJob?.cancel()
        countdownJob = null
    }

    private fun backoffDelayMs(failures: Int): Long {
        if (failures <= 0) return 4_000L
        val shift = (failures - 1).coerceAtMost(3)
        return (4_000L * (1L shl shift)).coerceAtMost(30_000L)
    }

    override fun onCleared() {
        stopPinJobs()
        super.onCleared()
    }
}

@Composable
fun PlexConnectScreen(
    onBack: () -> Unit,
    onOpenLibrary: () -> Unit,
    isMandatoryOnboarding: Boolean = false,
    viewModel: PlexConnectViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    PlexConnectScreenContent(
        state = state,
        isMandatoryOnboarding = isMandatoryOnboarding,
        onBack = onBack,
        onStartPinLogin = viewModel::startPinLogin,
        onCancelPinLogin = viewModel::cancelPinLogin,
        onDiscoverServers = viewModel::discoverAndPickServer,
        onShowServerPicker = viewModel::showServerPicker,
        onSelectServer = viewModel::selectServer,
        onRefreshLibraries = viewModel::refreshLibraries,
        onOpenLibrary = onOpenLibrary,
        onLogout = viewModel::logout
    )
}

@Composable
fun PlexConnectScreenContent(
    state: PlexConnectUiState,
    isMandatoryOnboarding: Boolean = false,
    onBack: () -> Unit,
    onStartPinLogin: () -> Unit,
    onCancelPinLogin: () -> Unit,
    onDiscoverServers: () -> Unit,
    onShowServerPicker: () -> Unit,
    onSelectServer: (String) -> Unit,
    onRefreshLibraries: () -> Unit,
    onOpenLibrary: () -> Unit,
    onLogout: () -> Unit
) {
    val primaryFocus = remember { FocusRequester() }
    LaunchedEffect(state.pinCode, state.session.authStatus, state.needsServerSelection) {
        runCatching { primaryFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF1A0A10), CinemaColors.Obsidian)
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 44.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item(key = "connect_header", contentType = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        PlexflixWordmarkLogo(modifier = Modifier.height(28.dp))
                        Column {
                            Text(
                                text = if (isMandatoryOnboarding) stringResource(DesignR.string.connect_kicker_onboarding) else stringResource(DesignR.string.connect_kicker),
                                color = CinemaColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp
                            )
                            Text(
                                text = if (isMandatoryOnboarding) stringResource(DesignR.string.connect_title_onboarding) else stringResource(DesignR.string.connect_title),
                                color = CinemaColors.TextPrimary,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    if (!isMandatoryOnboarding) {
                        CinemaPillButton(
                            label = stringResource(DesignR.string.connect_back_to_settings),
                            leadingIcon = Icons.Rounded.ArrowBack,
                            onClick = onBack
                        )
                    }
                }
            }

            if (state.statusMessage != null || state.errorMessage != null) {
                item(key = "connect_banner", contentType = "banner") {
                    StatusBanner(
                        statusMessage = state.statusMessage,
                        errorMessage = state.errorMessage
                    )
                }
            }

            when {
                state.pinCode != null && state.pinLinkUrl != null -> {
                    item(key = "state_pin", contentType = "pin_card") {
                        PinLoginPanel(
                            code = state.pinCode,
                            linkUrl = state.pinLinkUrl,
                            remainingSeconds = state.remainingSeconds,
                            primaryFocus = primaryFocus,
                            onCancel = onCancelPinLogin,
                            onRestart = onStartPinLogin
                        )
                    }
                }

                state.session.authStatus == PlexAuthStatus.CONNECTED &&
                    (state.needsServerSelection || (state.session.activeServer == null && state.session.availableServers.isNotEmpty())) -> {
                    item(key = "state_server_picker", contentType = "server_picker") {
                        ServerPickerPanel(
                            username = state.session.username,
                            servers = state.session.availableServers,
                            activeMachineId = state.session.activeServer?.machineIdentifier,
                            primaryFocus = primaryFocus,
                            onSelectServer = onSelectServer,
                            onRefreshServers = onDiscoverServers,
                            onLogout = onLogout
                        )
                    }
                }

                state.session.authStatus == PlexAuthStatus.CONNECTED && state.session.activeServer != null -> {
                    val activeServer = state.session.activeServer
                    if (activeServer != null) {
                        item(key = "state_connected", contentType = "connected_panel") {
                            ConnectedServerPanel(
                                username = state.session.username,
                                server = activeServer,
                                libraries = state.session.libraries,
                                canSwitchServer = state.session.availableServers.size > 1,
                                isBusy = state.isBusy,
                                primaryFocus = primaryFocus,
                                onRefreshLibraries = onRefreshLibraries,
                                onSwitchServer = onShowServerPicker,
                                onOpenLibrary = onOpenLibrary,
                                onLogout = onLogout
                            )
                        }
                    }
                }

                state.session.authStatus == PlexAuthStatus.CONNECTED -> {
                    item(key = "state_connected_no_server", contentType = "connected_no_server") {
                        ConnectedWithoutServerPanel(
                            username = state.session.username,
                            isBusy = state.isBusy,
                            primaryFocus = primaryFocus,
                            onDiscoverServers = onDiscoverServers,
                            onLogout = onLogout
                        )
                    }
                }

                else -> {
                    item(key = "state_disconnected", contentType = "disconnected_panel") {
                        DisconnectedConnectPanel(
                            isBusy = state.isBusy,
                            primaryFocus = primaryFocus,
                            onStartPinLogin = onStartPinLogin
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(
    statusMessage: String?,
    errorMessage: String?
) {
    val isError = !errorMessage.isNullOrBlank()
    val text = if (isError) errorMessage.orEmpty() else statusMessage.orEmpty()
    val accent = if (isError) CinemaColors.MissingCrimson else CinemaColors.Amber

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isError) Color(0xFF220D14) else CinemaColors.SurfaceDark)
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (isError) stringResource(DesignR.string.connect_notice) else stringResource(DesignR.string.connect_status),
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp
        )
        Text(
            text = text,
            color = CinemaColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun DisconnectedConnectPanel(
    isBusy: Boolean,
    primaryFocus: FocusRequester,
    onStartPinLogin: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CinemaColors.SurfaceDark)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .padding(32.dp),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1.25f),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PlexflixBrandMark(modifier = Modifier.size(22.dp))
                Text(
                    text = stringResource(DesignR.string.connect_not_connected),
                    color = CinemaColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
            }
            Text(
                text = stringResource(DesignR.string.connect_headline),
                color = CinemaColors.TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = stringResource(DesignR.string.connect_body),
                color = CinemaColors.TextMuted,
                fontSize = 15.sp,
                lineHeight = 22.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            CinemaPillButton(
                label = if (isBusy) stringResource(DesignR.string.connect_pin_requesting) else stringResource(DesignR.string.connect_with_plex),
                primary = true,
                leadingIcon = if (isBusy) null else Icons.Rounded.PlayArrow,
                modifier = Modifier.focusRequester(primaryFocus),
                onClick = { if (!isBusy) onStartPinLogin() }
            )
        }

        Column(
            modifier = Modifier
                .weight(1.1f)
                .clip(RoundedCornerShape(12.dp))
                .background(CinemaColors.SurfaceElevated)
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(DesignR.string.connect_security_heading),
                color = CinemaColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp
            )
            SecurityFactRow("Transport", "HTTPS via plex.direct (TLS 1.3)")
            SecurityFactRow(stringResource(DesignR.string.connect_fact_token), "Android Keystore AES-256-GCM")
            SecurityFactRow(stringResource(DesignR.string.connect_fact_auth), "Plex v2 PIN + Ed25519 deviceJWT")
        }
    }
}

@Composable
private fun PinLoginPanel(
    code: String,
    linkUrl: String,
    remainingSeconds: Int,
    primaryFocus: FocusRequester,
    onCancel: () -> Unit,
    onRestart: () -> Unit
) {
    val spacedCode = remember(code) { code.toCharArray().joinToString(" ") }
    val minutes = remainingSeconds / 60
    val seconds = remainingSeconds % 60
    val countdownLabel = "%02d:%02d".format(minutes, seconds)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CinemaColors.SurfaceDark)
            .border(1.dp, CinemaColors.Crimson.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(32.dp),
        horizontalArrangement = Arrangement.spacedBy(36.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1.3f),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(DesignR.string.connect_step1),
                color = CinemaColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            Text(
                text = stringResource(DesignR.string.connect_open_on),
                color = CinemaColors.TextMuted,
                fontSize = 16.sp
            )
            Text(
                text = linkUrl,
                color = CinemaColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(CinemaColors.SurfaceElevated)
                    .border(1.dp, CinemaColors.CrimsonBright.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 28.dp, vertical = 18.dp)
            ) {
                Text(
                    text = spacedCode,
                    color = CinemaColors.TextPrimary,
                    fontSize = 44.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 6.sp
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(DesignR.string.connect_valid_for, countdownLabel),
                    color = if (remainingSeconds <= 60) CinemaColors.MissingCrimson else CinemaColors.Amber,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(DesignR.string.connect_auto_check),
                    color = CinemaColors.TextMuted,
                    fontSize = 14.sp
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                CinemaPillButton(
                    label = stringResource(DesignR.string.action_cancel),
                    modifier = Modifier.focusRequester(primaryFocus),
                    onClick = onCancel
                )
                CinemaPillButton(
                    label = stringResource(DesignR.string.connect_new_code),
                    primary = true,
                    onClick = onRestart
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(CinemaColors.SurfaceElevated)
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                .padding(22.dp)
        ) {
            QrCodeBox(content = linkUrl, size = 196.dp)
            Text(
                text = stringResource(DesignR.string.connect_scan_qr),
                color = CinemaColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = stringResource(DesignR.string.connect_then_enter),
                color = CinemaColors.TextMuted,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun ServerPickerPanel(
    username: String?,
    servers: List<PlexServerInfo>,
    activeMachineId: String?,
    primaryFocus: FocusRequester,
    onSelectServer: (String) -> Unit,
    onRefreshServers: () -> Unit,
    onLogout: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CinemaColors.SurfaceDark)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = stringResource(DesignR.string.connect_choose_server),
                    color = CinemaColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = if (!username.isNullOrBlank()) stringResource(DesignR.string.connect_account, username) else stringResource(DesignR.string.connect_available_servers),
                    color = CinemaColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CinemaPillButton(label = stringResource(DesignR.string.connect_reload_servers), onClick = onRefreshServers)
                CinemaPillButton(label = stringResource(DesignR.string.connect_sign_out), onClick = onLogout)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            servers.forEachIndexed { index, server ->
                ServerCandidateRow(
                    server = server,
                    isSelected = server.machineIdentifier == activeMachineId,
                    modifier = if (index == 0) Modifier.focusRequester(primaryFocus) else Modifier,
                    onClick = { onSelectServer(server.machineIdentifier) }
                )
            }
        }
    }
}

@Composable
private fun ServerCandidateRow(
    server: PlexServerInfo,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale = if (focused) 1.015f else 1f
    val httpsCount = server.connections.count { it.protocol.equals("https", ignoreCase = true) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .focusRing(visible = focused, color = CinemaColors.FocusRing, shape = RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) CinemaColors.SurfaceElevated else Color(0xFF15141C))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 22.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = server.name + server.connections.firstOrNull { it.local }?.let { "  ·  LAN ${it.address}" }.orEmpty(),
                color = CinemaColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(DesignR.string.connect_server_meta, server.productVersion ?: stringResource(DesignR.string.connect_unknown), if (server.owned) stringResource(DesignR.string.connect_own_server) else stringResource(DesignR.string.connect_shared_server), httpsCount),
                color = CinemaColors.TextMuted,
                fontSize = 13.sp
            )
        }
        Text(
            text = if (isSelected) stringResource(DesignR.string.connect_active) else stringResource(DesignR.string.action_connect),
            color = if (isSelected) CinemaColors.AvailableGreen else CinemaColors.CrimsonBright,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ConnectedWithoutServerPanel(
    username: String?,
    isBusy: Boolean,
    primaryFocus: FocusRequester,
    onDiscoverServers: () -> Unit,
    onLogout: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CinemaColors.SurfaceDark)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = stringResource(DesignR.string.connect_signed_in_no_server),
            color = CinemaColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = if (!username.isNullOrBlank()) stringResource(DesignR.string.connect_signed_in_as, username) else stringResource(DesignR.string.connect_account_active),
            color = CinemaColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            CinemaPillButton(
                label = if (isBusy) stringResource(DesignR.string.connect_searching_servers) else stringResource(DesignR.string.connect_search_servers),
                primary = true,
                modifier = Modifier.focusRequester(primaryFocus),
                onClick = { if (!isBusy) onDiscoverServers() }
            )
            CinemaPillButton(label = stringResource(DesignR.string.connect_sign_out), onClick = onLogout)
        }
    }
}

@Composable
private fun ConnectedServerPanel(
    username: String?,
    server: PlexServerStatus,
    libraries: List<PlexLibrarySection>,
    canSwitchServer: Boolean,
    isBusy: Boolean,
    primaryFocus: FocusRequester,
    onRefreshLibraries: () -> Unit,
    onSwitchServer: () -> Unit,
    onOpenLibrary: () -> Unit,
    onLogout: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CinemaColors.SurfaceDark)
                .border(1.dp, CinemaColors.AvailableGreen.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .padding(26.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(DesignR.string.connect_connected),
                        color = CinemaColors.AvailableGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp
                    )
                    if (!username.isNullOrBlank()) {
                        Text(
                            text = stringResource(DesignR.string.connect_account_inline, username),
                            color = CinemaColors.TextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
                Text(
                    text = server.serverName,
                    color = CinemaColors.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = listOfNotNull(
                        server.version?.let { "PMS $it" },
                        if (server.isHttps) stringResource(DesignR.string.connect_tls_active) else "HTTP",
                        if (server.isPlexDirect) "plex.direct" else null,
                        if (server.isLocal) stringResource(DesignR.string.connect_local_lan) else stringResource(DesignR.string.connect_remote)
                    ).joinToString("  ·  "),
                    color = CinemaColors.TextMuted,
                    fontSize = 14.sp
                )
                Text(
                    text = server.activeBaseUrl,
                    color = CinemaColors.TextSecondary,
                    fontSize = 12.sp
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CinemaPillButton(
                        label = stringResource(DesignR.string.connect_open_library),
                        primary = true,
                        modifier = Modifier.focusRequester(primaryFocus),
                        onClick = onOpenLibrary
                    )
                    CinemaPillButton(
                        label = if (isBusy) stringResource(DesignR.string.connect_syncing) else stringResource(DesignR.string.connect_refresh),
                        onClick = { if (!isBusy) onRefreshLibraries() }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (canSwitchServer) {
                        CinemaPillButton(label = stringResource(DesignR.string.connect_switch_server), onClick = onSwitchServer)
                    }
                    CinemaPillButton(label = stringResource(DesignR.string.connect_sign_out), onClick = onLogout)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(DesignR.string.connect_libraries, libraries.size),
                color = CinemaColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            if (libraries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CinemaColors.SurfaceDark)
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                        .padding(20.dp)
                ) {
                    Text(
                        text = stringResource(DesignR.string.connect_no_libraries),
                        color = CinemaColors.TextMuted,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(end = 16.dp)
                ) {
                    items(
                        items = libraries,
                        key = { it.id },
                        contentType = { "plex_library_card" }
                    ) { section ->
                        PlexLibraryCard(section = section, onClick = onOpenLibrary)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlexLibraryCard(
    section: PlexLibrarySection,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale = if (focused) 1.04f else 1f
    val typeLabel = when (section.type.lowercase()) {
        "movie" -> "FILME"
        "show" -> "SERIEN"
        "photo" -> "FOTOS"
        else -> section.type.uppercase()
    }

    Column(
        modifier = Modifier
            .width(240.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .focusRing(visible = focused, color = CinemaColors.FocusRing, shape = RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) CinemaColors.SurfaceElevated else CinemaColors.SurfaceDark)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = typeLabel,
            color = CinemaColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.2.sp
        )
        Text(
            text = section.title,
            color = CinemaColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Section #${section.id}" + (section.language?.let { " · $it" } ?: ""),
            color = CinemaColors.TextMuted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun SecurityFactRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = CinemaColors.TextMuted, fontSize = 13.sp)
        Text(
            text = value,
            color = CinemaColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@TvPreview
@Composable
private fun PlexConnectDisconnectedPreview() {
    PlexCinemaTheme {
        PlexConnectScreenContent(
            state = PlexConnectUiState(),
            onBack = {},
            onStartPinLogin = {},
            onCancelPinLogin = {},
            onDiscoverServers = {},
            onShowServerPicker = {},
            onSelectServer = {},
            onRefreshLibraries = {},
            onOpenLibrary = {},
            onLogout = {}
        )
    }
}

@TvPreview
@Composable
private fun PlexConnectPinPreview() {
    PlexCinemaTheme {
        PlexConnectScreenContent(
            state = PlexConnectUiState(
                pinCode = "A7K9",
                pinLinkUrl = "https://plex.tv/link",
                remainingSeconds = 872,
                statusMessage = AppText.pick("Warte auf Freigabe über plex.tv/link …", "Waiting for approval at plex.tv/link …")
            ),
            onBack = {},
            onStartPinLogin = {},
            onCancelPinLogin = {},
            onDiscoverServers = {},
            onShowServerPicker = {},
            onSelectServer = {},
            onRefreshLibraries = {},
            onOpenLibrary = {},
            onLogout = {}
        )
    }
}

@TvPreview
@Composable
private fun PlexConnectConnectedPreview() {
    PlexCinemaTheme {
        PlexConnectScreenContent(
            state = PlexConnectUiState(
                statusMessage = "Verbunden · 3 Bibliotheken geladen.",
                session = PlexSessionSnapshot(
                    authStatus = PlexAuthStatus.CONNECTED,
                    username = "homelab_po",
                    activeServer = PlexServerStatus(
                        serverName = "Unraid-PMS",
                        machineIdentifier = "server-1",
                        version = "1.41.5.9522",
                        activeBaseUrl = "https://192-168-1-10.example.plex.direct:32400",
                        isHttps = true,
                        isPlexDirect = true,
                        isLocal = true
                    ),
                    availableServers = listOf(
                        PlexServerInfo(
                            machineIdentifier = "server-1",
                            name = "Unraid-PMS",
                            productVersion = "1.41.5.9522",
                            owned = true,
                            connections = listOf(
                                PlexConnectionCandidate(
                                    uri = "https://192-168-1-10.example.plex.direct:32400",
                                    protocol = "https",
                                    address = "192.168.1.10",
                                    port = 32400,
                                    local = true,
                                    relay = false,
                                    isPlexDirect = true
                                )
                            )
                        )
                    ),
                    libraries = listOf(
                        PlexLibrarySection(id = "1", title = "Filme 4K", type = "movie", language = "de-DE"),
                        PlexLibrarySection(id = "2", title = "Serien", type = "show", language = "de-DE"),
                        PlexLibrarySection(id = "3", title = "Dokumentationen", type = "movie", language = "en-US")
                    )
                )
            ),
            onBack = {},
            onStartPinLogin = {},
            onCancelPinLogin = {},
            onDiscoverServers = {},
            onShowServerPicker = {},
            onSelectServer = {},
            onRefreshLibraries = {},
            onOpenLibrary = {},
            onLogout = {}
        )
    }
}
