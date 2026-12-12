package com.plexcinema.features.settings

import com.plexcinema.core.common.AppText
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.core.common.LogEntry
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.CinemaFocusButton
import com.plexcinema.core.designsystem.preview.TvPreview
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.PlexCinemaTheme
import com.plexcinema.data.network.NetworkDiagnosticsProbe
import com.plexcinema.data.network.PlexDirectDiagnosticResult
import com.plexcinema.data.network.ProbeStatus
import com.plexcinema.data.security.SecretPersistenceValidator
import com.plexcinema.data.security.SecretValidationReport
import com.plexcinema.domain.model.AppLanguage
import com.plexcinema.domain.model.AppThemePreset
import com.plexcinema.domain.model.PlexAuthStatus
import com.plexcinema.domain.model.PlexSessionSnapshot
import com.plexcinema.domain.model.PreferredAudioLanguage
import com.plexcinema.domain.model.SeerrConnectionSnapshot
import com.plexcinema.domain.model.SeerrConnectionStatus
import com.plexcinema.domain.model.SettingsCategory
import com.plexcinema.domain.model.SettingsNavigationState
import com.plexcinema.domain.model.SettingsSubmenu
import com.plexcinema.domain.model.SubtitleSize
import com.plexcinema.domain.model.VideoQualityPreference
import com.plexcinema.domain.repository.PlaybackBackend
import com.plexcinema.domain.repository.PlexAuthRepository
import com.plexcinema.domain.repository.SeerrRepository
import com.plexcinema.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val networkProbe: NetworkDiagnosticsProbe,
    private val secretValidator: SecretPersistenceValidator,
    private val plexAuthRepository: PlexAuthRepository,
    private val playbackBackend: PlaybackBackend,
    private val seerrRepository: SeerrRepository,
    private val logger: AppLogger
) : ViewModel() {

    val unpinnedLibraryIds = settingsRepository.unpinnedLibraryIds
    val selectedThemePreset = settingsRepository.selectedThemePreset
    val preferredAudioLanguage = settingsRepository.preferredAudioLanguage
    val preferredVideoQuality = settingsRepository.preferredVideoQuality
    val autoPlayNextEpisodeEnabled = settingsRepository.autoPlayNextEpisodeEnabled
    val autoPlayCountdownSeconds = settingsRepository.autoPlayCountdownSeconds
    val autoSkipMarkersEnabled = settingsRepository.autoSkipMarkersEnabled
    val subtitleSize = settingsRepository.subtitleSize
    val appLanguage = settingsRepository.appLanguage
    val plexSession = plexAuthRepository.sessionState
    val homeSession = plexAuthRepository.homeSessionState
    val playbackDiagnostics = playbackBackend.latestDiagnostics
    val seerrConnection = seerrRepository.connection

    private val _networkResult = MutableStateFlow(PlexDirectDiagnosticResult.pending())
    val networkResult: StateFlow<PlexDirectDiagnosticResult> = _networkResult.asStateFlow()

    private val _secretReport = MutableStateFlow(SecretValidationReport.initial())
    val secretReport: StateFlow<SecretValidationReport> = _secretReport.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val _plexActionMessage = MutableStateFlow<String?>(null)
    val plexActionMessage: StateFlow<String?> = _plexActionMessage.asStateFlow()

    init {
        refreshLogs()
    }

    fun setLibraryPinned(sectionId: String, pinned: Boolean) {
        viewModelScope.launch {
            settingsRepository.setLibraryPinned(sectionId, pinned)
            logger.i("CFG", "library_pinned sectionId=$sectionId pinned=$pinned")
            refreshLogs()
        }
    }

    fun selectThemePreset(preset: AppThemePreset) {
        viewModelScope.launch {
            settingsRepository.setThemePreset(preset)
            logger.i("CFG", "theme_preset=${preset.id}")
            refreshLogs()
        }
    }

    fun selectPreferredAudioLanguage(language: PreferredAudioLanguage) {
        viewModelScope.launch {
            settingsRepository.setPreferredAudioLanguage(language)
            logger.i("CFG", "preferred_audio_language=${language.id}")
            refreshLogs()
        }
    }

    fun selectPreferredVideoQuality(quality: VideoQualityPreference) {
        viewModelScope.launch {
            settingsRepository.setPreferredVideoQuality(quality)
            logger.i("CFG", "preferred_video_quality=${quality.id}")
            refreshLogs()
        }
    }

    fun setAutoSkipMarkersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoSkipMarkersEnabled(enabled)
            logger.i("CFG", "auto_skip_markers_enabled=$enabled")
            refreshLogs()
        }
    }

    fun setAutoPlayNextEpisodeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoPlayNextEpisodeEnabled(enabled)
            logger.i("CFG", "autoplay_next_episode_enabled=$enabled")
            refreshLogs()
        }
    }

    fun setSubtitleSize(size: com.plexcinema.domain.model.SubtitleSize) {
        viewModelScope.launch { settingsRepository.setSubtitleSize(size) }
    }

    fun setAutoPlayCountdownSeconds(seconds: Int) {
        viewModelScope.launch {
            settingsRepository.setAutoPlayCountdownSeconds(seconds)
            logger.i("CFG", "autoplay_countdown_seconds=${seconds.coerceIn(1, 10)}")
            refreshLogs()
        }
    }

    fun selectAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            settingsRepository.setAppLanguage(language)
            logger.i("CFG", "app_language=${language.id}")
            refreshLogs()
        }
    }

    fun runPlexDirectProbe(host: String, portText: String) {
        val port = portText.toIntOrNull() ?: 32400
        if (host.isBlank()) return
        viewModelScope.launch {
            _networkResult.value = networkProbe.probeHttpsEndpoint(host = host, port = port)
            refreshLogs()
        }
    }

    fun writeSecretSentinel() {
        viewModelScope.launch {
            _secretReport.value = secretValidator.writeTestSentinel()
            refreshLogs()
        }
    }

    fun verifySecretAfterRestart() {
        viewModelScope.launch {
            _secretReport.value = secretValidator.verifyAfterRestart()
            refreshLogs()
        }
    }

    fun refreshLogs() {
        _logs.value = logger.snapshot().reversed()
    }

    fun connectSeerrWithEndpoint(endpoint: String) = viewModelScope.launch {
        _seerrTest.value = null
        // Saving an address drops the session, so only a changed address is saved.
        if (endpoint.isNotBlank() && endpoint.trim().trimEnd('/') != seerrRepository.connection.value.endpoint) {
            seerrRepository.configureEndpoint(endpoint.trim())
        }
        seerrRepository.connectWithPlex()
        refreshLogs()
    }

    private val _seerrTest = MutableStateFlow<SeerrTestUi?>(null)
    val seerrTest: StateFlow<SeerrTestUi?> = _seerrTest.asStateFlow()

    /** Real test of the shown address: reachable, version, session; saves nothing, signs nobody out. */
    fun testSeerrWithEndpoint(endpoint: String) = viewModelScope.launch {
        _seerrTest.value = SeerrTestUi.Running
        _seerrTest.value = when (val result = seerrRepository.testEndpoint(endpoint)) {
            is AppResult.Success -> SeerrTestUi.Ok(result.data.version, result.data.username)
            is AppResult.Error -> SeerrTestUi.Failed(result.error.message)
        }
        refreshLogs()
    }

    fun clearSeerrTest() {
        _seerrTest.value = null
    }

    val seerrEnabled = settingsRepository.seerrEnabled

    fun setSeerrEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepository.setSeerrEnabled(enabled) }

    /** Dev only: the first-run setup shows again on the next start; sign-ins stay. */
    fun resetOnboarding() = viewModelScope.launch { settingsRepository.resetOnboarding() }

    fun disconnectSeerr() = viewModelScope.launch {
        seerrRepository.disconnect()
        refreshLogs()
    }

    /** Fetches the account's servers from plex.tv (same call the sign-in uses); the list lands in plexSession. */
    fun loadPlexServers() = viewModelScope.launch {
        plexAuthRepository.discoverServers()
        refreshLogs()
    }

    /** Connects [machineIdentifier], or the preferred server of a fresh discovery when null. */
    fun connectPlexServer(machineIdentifier: String?) = viewModelScope.launch {
        _plexActionMessage.value = AppText.pick("Verbinde…", "Connecting…")
        val known = plexSession.value.availableServers
        val servers = if (machineIdentifier != null && known.any { it.machineIdentifier == machineIdentifier }) {
            known
        } else {
            when (val discovered = plexAuthRepository.discoverServers()) {
                is AppResult.Success -> discovered.data
                is AppResult.Error -> {
                    _plexActionMessage.value = discovered.error.message
                    refreshLogs()
                    return@launch
                }
            }
        }
        val target = servers.firstOrNull { it.machineIdentifier == machineIdentifier }
            ?: servers.firstOrNull { it.owned }
            ?: servers.firstOrNull()
        _plexActionMessage.value = if (target == null) {
            AppText.pick("Kein Plex-Server gefunden.", "No Plex server found.")
        } else {
            when (val connected = plexAuthRepository.selectServerAndConnect(target.machineIdentifier)) {
                is AppResult.Success -> AppText.pick("Verbunden mit ${target.name} (${connected.data.size} Mediatheken).", "Connected to ${target.name} (${connected.data.size} libraries).")
                is AppResult.Error -> connected.error.message
            }
        }
        refreshLogs()
    }

    fun disconnectPlex() = viewModelScope.launch {
        plexAuthRepository.logout()
        _plexActionMessage.value = null
        refreshLogs()
    }
}

/**
 * Settings Redesign 2.0 (Apple-like Settings UX in Velvet Gallery):
 * Schlanke, ruhige 3-Ebenen-Navigation (Übersicht → Kategorie → Untermenü)
 * mit eindeutigen Radio-/Checkbox-Indikatoren, rein visuellen Theme-Farbkacheln
 * und konsistenter D-Pad-Fokuswiederherstellung.
 */
@Composable
fun SettingsScreen(
    onOpenDeveloperDiagnostics: () -> Unit,
    onOpenPlexConnect: () -> Unit = {},
    onSecondaryStateChanged: (Boolean) -> Unit = {},
    onActiveCategoryChanged: (SettingsCategory?) -> Unit = {},
    onExitSettingsToSidebar: () -> Unit = {},
    inSidebarOverlay: Boolean = false,
    appVersionName: String = "0.9.0",
    appVersionCode: Int = 1,
    firstRowFocusRequester: FocusRequester = remember { FocusRequester() },
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val audio = rememberAudioOutputLabel()
    val unpinnedLibraryIds by viewModel.unpinnedLibraryIds.collectAsStateWithLifecycle(emptySet())
    val themePreset by viewModel.selectedThemePreset.collectAsStateWithLifecycle(AppThemePreset.VELVET_GALLERY)
    val preferredAudioLanguage by viewModel.preferredAudioLanguage.collectAsStateWithLifecycle(PreferredAudioLanguage.PLEX_DEFAULT)
    val preferredVideoQuality by viewModel.preferredVideoQuality.collectAsStateWithLifecycle(VideoQualityPreference.ORIGINAL)
    val autoPlayNextEpisodeEnabled by viewModel.autoPlayNextEpisodeEnabled.collectAsStateWithLifecycle(true)
    val autoPlayCountdownSeconds by viewModel.autoPlayCountdownSeconds.collectAsStateWithLifecycle(3)
    val autoSkipMarkersEnabled by viewModel.autoSkipMarkersEnabled.collectAsStateWithLifecycle(false)
    val subtitleSize by viewModel.subtitleSize.collectAsStateWithLifecycle(SubtitleSize.MEDIUM)
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle(AppLanguage.DE)
    val plexSession by viewModel.plexSession.collectAsStateWithLifecycle()
    val seerrConnection by viewModel.seerrConnection.collectAsStateWithLifecycle()
    val seerrEnabled by viewModel.seerrEnabled.collectAsStateWithLifecycle(initialValue = true)
    val seerrTest by viewModel.seerrTest.collectAsStateWithLifecycle()
    val plexActionMessage by viewModel.plexActionMessage.collectAsStateWithLifecycle()

    SettingsScreenContent(
        audioLabel = audio,
        unpinnedLibraryIds = unpinnedLibraryIds,
        selectedThemePreset = themePreset,
        selectedAppLanguage = appLanguage,
        preferredAudioLanguage = preferredAudioLanguage,
        preferredVideoQuality = preferredVideoQuality,
        autoPlayNextEpisodeEnabled = autoPlayNextEpisodeEnabled,
        autoPlayCountdownSeconds = autoPlayCountdownSeconds,
        autoSkipMarkersEnabled = autoSkipMarkersEnabled,
        subtitleSize = subtitleSize,
        onSelectSubtitleSize = viewModel::setSubtitleSize,
        plexSession = plexSession,
        plexActionMessage = plexActionMessage,
        seerrConnection = seerrConnection,
        inSidebarOverlay = inSidebarOverlay,
        appVersionName = appVersionName,
        appVersionCode = appVersionCode,
        firstRowFocusRequester = firstRowFocusRequester,
        onSecondaryStateChanged = onSecondaryStateChanged,
        onActiveCategoryChanged = onActiveCategoryChanged,
        onExitSettingsToSidebar = onExitSettingsToSidebar,
        onToggleLibraryPinned = { sectionId, pinned -> viewModel.setLibraryPinned(sectionId, pinned) },
        onSelectThemePreset = { preset -> viewModel.selectThemePreset(preset) },
        onSelectAppLanguage = { lang -> viewModel.selectAppLanguage(lang) },
        onSelectPreferredAudioLanguage = { lang -> viewModel.selectPreferredAudioLanguage(lang) },
        onSelectPreferredVideoQuality = { quality -> viewModel.selectPreferredVideoQuality(quality) },
        onToggleAutoPlayNextEpisode = { enabled -> viewModel.setAutoPlayNextEpisodeEnabled(enabled) },
        onSelectAutoPlayCountdownSeconds = { seconds -> viewModel.setAutoPlayCountdownSeconds(seconds) },
        onToggleAutoSkipMarkers = { enabled -> viewModel.setAutoSkipMarkersEnabled(enabled) },
        onOpenPlexConnect = onOpenPlexConnect,
        onConnectPlexServer = viewModel::connectPlexServer,
        onLoadPlexServers = viewModel::loadPlexServers,
        onDisconnectPlex = viewModel::disconnectPlex,
        onOpenDeveloperDiagnostics = onOpenDeveloperDiagnostics,
        onConnectSeerrWithEndpoint = viewModel::connectSeerrWithEndpoint,
        onTestSeerrWithEndpoint = viewModel::testSeerrWithEndpoint,
        onDisconnectSeerr = viewModel::disconnectSeerr,
        seerrEnabled = seerrEnabled,
        onSetSeerrEnabled = viewModel::setSeerrEnabled,
        seerrTest = seerrTest,
        onClearSeerrTest = viewModel::clearSeerrTest
    )
}

@Composable
fun SettingsScreenContent(
    audioLabel: String,
    unpinnedLibraryIds: Set<String> = emptySet(),
    selectedThemePreset: AppThemePreset = AppThemePreset.VELVET_GALLERY,
    selectedAppLanguage: AppLanguage = AppLanguage.DE,
    preferredAudioLanguage: PreferredAudioLanguage = PreferredAudioLanguage.PLEX_DEFAULT,
    preferredVideoQuality: VideoQualityPreference = VideoQualityPreference.ORIGINAL,
    autoPlayNextEpisodeEnabled: Boolean = true,
    autoPlayCountdownSeconds: Int = 3,
    autoSkipMarkersEnabled: Boolean = false,
    subtitleSize: SubtitleSize = SubtitleSize.MEDIUM,
    onSelectSubtitleSize: (SubtitleSize) -> Unit = {},
    plexSession: PlexSessionSnapshot = PlexSessionSnapshot(),
    plexActionMessage: String? = null,
    seerrConnection: SeerrConnectionSnapshot = SeerrConnectionSnapshot(),
    inSidebarOverlay: Boolean = false,
    appVersionName: String = "0.9.0",
    appVersionCode: Int = 1,
    firstRowFocusRequester: FocusRequester = remember { FocusRequester() },
    onSecondaryStateChanged: (Boolean) -> Unit = {},
    onActiveCategoryChanged: (SettingsCategory?) -> Unit = {},
    onExitSettingsToSidebar: () -> Unit = {},
    onToggleLibraryPinned: (sectionId: String, pinned: Boolean) -> Unit = { _, _ -> },
    onSelectThemePreset: (AppThemePreset) -> Unit = {},
    onSelectAppLanguage: (AppLanguage) -> Unit = {},
    onSelectPreferredAudioLanguage: (PreferredAudioLanguage) -> Unit = {},
    onSelectPreferredVideoQuality: (VideoQualityPreference) -> Unit = {},
    onToggleAutoPlayNextEpisode: (Boolean) -> Unit = {},
    onSelectAutoPlayCountdownSeconds: (Int) -> Unit = {},
    onToggleAutoSkipMarkers: (Boolean) -> Unit = {},
    onOpenPlexConnect: () -> Unit = {},
    onConnectPlexServer: (String?) -> Unit = {},
    onLoadPlexServers: () -> Unit = {},
    onDisconnectPlex: () -> Unit = {},
    onOpenDeveloperDiagnostics: () -> Unit,
    onConnectSeerrWithEndpoint: (String) -> Unit = {},
    onTestSeerrWithEndpoint: (String) -> Unit = {},
    onDisconnectSeerr: () -> Unit = {},
    seerrEnabled: Boolean = true,
    onSetSeerrEnabled: (Boolean) -> Unit = {},
    seerrTest: SeerrTestUi? = null,
    onClearSeerrTest: () -> Unit = {}
) {
    var navState by remember { mutableStateOf(SettingsNavigationState()) }
    val categoryFocusRequesters = remember {
        SettingsCategory.entries.associateWith { category ->
            if (category == SettingsCategory.PLAYER) firstRowFocusRequester else FocusRequester()
        }
    }
    val submenuEntryRequesters = remember {
        SettingsSubmenu.entries.associateWith { FocusRequester() }
    }
    val categoryFirstRowRequester = remember { FocusRequester() }
    val submenuFirstRowRequester = remember { FocusRequester() }

    LaunchedEffect(navState.handlesBackInternally) {
        onSecondaryStateChanged(navState.handlesBackInternally)
    }
    LaunchedEffect(navState.activeCategory) {
        onActiveCategoryChanged(navState.activeCategory)
    }
    DisposableEffect(Unit) {
        onDispose {
            onSecondaryStateChanged(false)
            onActiveCategoryChanged(null)
        }
    }

    val navigateBack: () -> Unit = {
        navState = navState.navigateBack()
    }

    BackHandler(enabled = navState.handlesBackInternally) {
        navigateBack()
    }

    LaunchedEffect(Unit) {
        if (inSidebarOverlay) {
            withFrameNanos { }
            runCatching { firstRowFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(navState.activeCategory, navState.activeSubmenu) {
        withFrameNanos { }
        val activeCategory = navState.activeCategory
        val activeSubmenu = navState.activeSubmenu
        when {
            activeCategory == null -> {
                val target = navState.lastOpenedCategory
                if (target != null) {
                    runCatching { categoryFocusRequesters[target]?.requestFocus() }
                }
            }
            activeSubmenu == null -> {
                val restoredSubmenu = navState.lastOpenedSubmenu
                if (restoredSubmenu != null && restoredSubmenu.parentCategory == activeCategory) {
                    runCatching { submenuEntryRequesters[restoredSubmenu]?.requestFocus() }
                } else {
                    runCatching { categoryFirstRowRequester.requestFocus() }
                }
            }
            else -> {
                runCatching { submenuFirstRowRequester.requestFocus() }
            }
        }
    }

    val horizontalPadding = if (inSidebarOverlay) 12.dp else 44.dp
    val topPadding = if (inSidebarOverlay) 20.dp else 28.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (inSidebarOverlay) Color.Transparent else CinemaColors.Obsidian)
            .padding(horizontal = horizontalPadding, vertical = topPadding)
    ) {
        val activeCategory = navState.activeCategory
        val activeSubmenu = navState.activeSubmenu

        when {
            activeCategory == null -> {
                SettingsOverviewPage(
                    categoryFocusRequesters = categoryFocusRequesters,
                    onSelectCategory = { navState = navState.openCategory(it) }
                )
            }
            activeSubmenu != null -> {
                SettingsSubmenuPage(
                    submenu = activeSubmenu,
                    preferredVideoQuality = preferredVideoQuality,
                    preferredAudioLanguage = preferredAudioLanguage,
                    selectedAppLanguage = selectedAppLanguage,
                    plexSession = plexSession,
                    plexActionMessage = plexActionMessage,
                    unpinnedLibraryIds = unpinnedLibraryIds,
                    seerrConnection = seerrConnection,
                    firstRowRequester = submenuFirstRowRequester,
                    onBack = navigateBack,
                    onSelectVideoQuality = onSelectPreferredVideoQuality,
                    onSelectAudioLanguage = onSelectPreferredAudioLanguage,
                    onSelectAppLanguage = onSelectAppLanguage,
                    onToggleLibraryPinned = onToggleLibraryPinned,
                    onConnectPlexServer = onConnectPlexServer,
                    onLoadPlexServers = onLoadPlexServers,
                    onDisconnectPlex = onDisconnectPlex,
                    onOpenPlexConnect = onOpenPlexConnect,
                    onConnectSeerrWithEndpoint = onConnectSeerrWithEndpoint,
                    onTestSeerrWithEndpoint = onTestSeerrWithEndpoint,
                    onDisconnectSeerr = onDisconnectSeerr,
                    seerrEnabled = seerrEnabled,
                    onSetSeerrEnabled = onSetSeerrEnabled,
                    seerrTest = seerrTest,
                    onClearSeerrTest = onClearSeerrTest
                )
            }
            else -> {
                SettingsCategoryPage(
                    category = activeCategory,
                    audioLabel = audioLabel,
                    unpinnedLibraryIds = unpinnedLibraryIds,
                    selectedThemePreset = selectedThemePreset,
                    selectedAppLanguage = selectedAppLanguage,
                    preferredAudioLanguage = preferredAudioLanguage,
                    preferredVideoQuality = preferredVideoQuality,
                    autoPlayNextEpisodeEnabled = autoPlayNextEpisodeEnabled,
                    autoPlayCountdownSeconds = autoPlayCountdownSeconds,
                    autoSkipMarkersEnabled = autoSkipMarkersEnabled,
                    subtitleSize = subtitleSize,
                    onSelectSubtitleSize = onSelectSubtitleSize,
                    plexSession = plexSession,
                    seerrConnection = seerrConnection,
                    appVersionName = appVersionName,
                    appVersionCode = appVersionCode,
                    firstRowRequester = categoryFirstRowRequester,
                    submenuEntryRequesters = submenuEntryRequesters,
                    onBack = navigateBack,
                    onOpenSubmenu = { navState = navState.openSubmenu(it) },
                    onToggleAutoPlayNextEpisode = onToggleAutoPlayNextEpisode,
                    onSelectAutoPlayCountdownSeconds = onSelectAutoPlayCountdownSeconds,
                    onToggleAutoSkipMarkers = onToggleAutoSkipMarkers,
                    onSelectThemePreset = onSelectThemePreset,
                    onOpenPlexConnect = onOpenPlexConnect,
                    onOpenDeveloperDiagnostics = onOpenDeveloperDiagnostics
                )
            }
        }
    }
}

@Composable
private fun AppleSettingsBackHeader(
    title: String,
    onBack: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val pillShape = RoundedCornerShape(10.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(if (focused) AppleFocusPillBg else Color.Transparent)
                .onFocusChanged { focused = it.isFocused }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onBack
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowBack,
                contentDescription = null,
                tint = if (focused) AppleFocusPillInk else Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = stringResource(DesignR.string.action_back),
                color = if (focused) AppleFocusPillInk else Color.White.copy(alpha = 0.55f),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
            )
        }

        Text(
            text = title,
            color = Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.3).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
    }
}

@Composable
private fun SettingsOverviewPage(
    categoryFocusRequesters: Map<SettingsCategory, FocusRequester>,
    onSelectCategory: (SettingsCategory) -> Unit
) {
    Text(
        text = stringResource(DesignR.string.settings_title),
        color = Color.White,
        fontSize = 19.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
        modifier = Modifier.padding(start = 10.dp, bottom = 14.dp)
    )

    AppleSettingsGroup {
        SettingsCategory.entries.forEachIndexed { index, category ->
            if (index > 0) {
                AppleSettingsDivider(startIndent = true)
            }
            AppleSettingsNavRow(
                title = localizedCategoryTitle(category),
                icon = categoryIcon(category),
                modifier = Modifier.focusRequester(categoryFocusRequesters.getValue(category)),
                onClick = { onSelectCategory(category) }
            )
        }
    }
}

@Composable
private fun SettingsCategoryPage(
    category: SettingsCategory,
    audioLabel: String,
    unpinnedLibraryIds: Set<String>,
    selectedThemePreset: AppThemePreset,
    selectedAppLanguage: AppLanguage,
    preferredAudioLanguage: PreferredAudioLanguage,
    preferredVideoQuality: VideoQualityPreference,
    autoPlayNextEpisodeEnabled: Boolean,
    autoPlayCountdownSeconds: Int,
    autoSkipMarkersEnabled: Boolean,
    subtitleSize: SubtitleSize,
    onSelectSubtitleSize: (SubtitleSize) -> Unit,
    plexSession: PlexSessionSnapshot,
    seerrConnection: SeerrConnectionSnapshot,
    appVersionName: String,
    appVersionCode: Int,
    firstRowRequester: FocusRequester,
    submenuEntryRequesters: Map<SettingsSubmenu, FocusRequester>,
    onBack: () -> Unit,
    onOpenSubmenu: (SettingsSubmenu) -> Unit,
    onToggleAutoPlayNextEpisode: (Boolean) -> Unit,
    onSelectAutoPlayCountdownSeconds: (Int) -> Unit,
    onToggleAutoSkipMarkers: (Boolean) -> Unit,
    onSelectThemePreset: (AppThemePreset) -> Unit,
    onOpenPlexConnect: () -> Unit,
    onOpenDeveloperDiagnostics: () -> Unit
) {
    AppleSettingsBackHeader(
        title = localizedCategoryTitle(category),
        onBack = onBack
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (category) {
            SettingsCategory.PLAYER -> {
                item {
                    val qualityRequester = submenuEntryRequesters.getValue(SettingsSubmenu.VIDEO_QUALITY)
                    AppleSettingsGroup {
                        AppleSettingsNavRow(
                            title = stringResource(DesignR.string.settings_row_video_quality),
                            value = shortVideoQualityLabel(preferredVideoQuality),
                            modifier = Modifier
                                .focusRequester(firstRowRequester)
                                .focusRequester(qualityRequester),
                            onClick = { onOpenSubmenu(SettingsSubmenu.VIDEO_QUALITY) }
                        )
                        AppleSettingsDivider()
                        AppleSettingsCheckboxRow(
                            title = stringResource(DesignR.string.settings_autoplay_title),
                            checked = autoPlayNextEpisodeEnabled,
                            onToggle = { onToggleAutoPlayNextEpisode(!autoPlayNextEpisodeEnabled) }
                        )
                        AppleSettingsValueRow(
                            title = stringResource(DesignR.string.settings_countdown_title),
                            value = "${autoPlayCountdownSeconds} s",
                            enabled = autoPlayNextEpisodeEnabled,
                            clickable = autoPlayNextEpisodeEnabled,
                            stepper = (autoPlayCountdownSeconds > 1) to (autoPlayCountdownSeconds < 10),
                            modifier = Modifier.onPreviewKeyEvent { event ->
                                if (!autoPlayNextEpisodeEnabled || event.type != KeyEventType.KeyDown) {
                                    return@onPreviewKeyEvent false
                                }
                                when (event.key) {
                                    Key.DirectionLeft -> {
                                        onSelectAutoPlayCountdownSeconds((autoPlayCountdownSeconds - 1).coerceAtLeast(1))
                                        true
                                    }
                                    Key.DirectionRight -> {
                                        onSelectAutoPlayCountdownSeconds((autoPlayCountdownSeconds + 1).coerceAtMost(10))
                                        true
                                    }
                                    else -> false
                                }
                            },
                            onClick = {
                                val next = if (autoPlayCountdownSeconds >= 10) 1 else autoPlayCountdownSeconds + 1
                                onSelectAutoPlayCountdownSeconds(next)
                            }
                        )
                    }
                }
                item {
                    AppleSettingsGroup {
                        AppleSettingsCheckboxRow(
                            title = stringResource(DesignR.string.settings_auto_skip_title),
                            checked = autoSkipMarkersEnabled,
                            onToggle = { onToggleAutoSkipMarkers(!autoSkipMarkersEnabled) }
                        )
                        AppleSettingsValueRow(
                            title = stringResource(DesignR.string.settings_subtitle_size_title),
                            value = subtitleSize.label,
                            clickable = true,
                            stepper = (subtitleSize.ordinal > 0) to (subtitleSize.ordinal < SubtitleSize.entries.lastIndex),
                            modifier = Modifier.onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                val step = when (event.key) {
                                    Key.DirectionLeft -> -1
                                    Key.DirectionRight -> 1
                                    else -> return@onPreviewKeyEvent false
                                }
                                SubtitleSize.entries.getOrNull(subtitleSize.ordinal + step)?.let(onSelectSubtitleSize)
                                true
                            },
                            onClick = { onSelectSubtitleSize(SubtitleSize.entries[(subtitleSize.ordinal + 1) % SubtitleSize.entries.size]) }
                        )
                    }
                }
            }

            SettingsCategory.AUDIO -> {
                item {
                    val audioLangRequester = submenuEntryRequesters.getValue(SettingsSubmenu.AUDIO_LANGUAGE)
                    AppleSettingsGroup {
                        AppleSettingsNavRow(
                            title = stringResource(DesignR.string.settings_row_audio_language),
                            value = localizedAudioLanguageLabel(preferredAudioLanguage),
                            modifier = Modifier
                                .focusRequester(firstRowRequester)
                                .focusRequester(audioLangRequester),
                            onClick = { onOpenSubmenu(SettingsSubmenu.AUDIO_LANGUAGE) }
                        )
                        AppleSettingsDivider()
                        AppleSettingsValueRow(
                            title = stringResource(DesignR.string.settings_audio_output),
                            value = "",
                            subtitle = audioLabel,
                            clickable = false
                        )
                    }
                }
            }

            SettingsCategory.CONNECTIONS -> {
                item {
                    val plexStatus = if (plexSession.authStatus == PlexAuthStatus.CONNECTED) {
                        plexSession.activeServer?.serverName ?: stringResource(DesignR.string.settings_status_connected)
                    } else {
                        stringResource(DesignR.string.settings_status_not_connected)
                    }
                    val seerrStatus = when (seerrConnection.status) {
                        SeerrConnectionStatus.CONNECTED -> stringResource(DesignR.string.settings_status_connected)
                        SeerrConnectionStatus.CONNECTING -> stringResource(DesignR.string.settings_status_connecting)
                        SeerrConnectionStatus.ERROR -> stringResource(DesignR.string.settings_status_error)
                        else -> stringResource(DesignR.string.settings_status_not_connected)
                    }
                    val totalLibs = plexSession.libraries.size
                    val activeLibs = plexSession.libraries.count { it.id !in unpinnedLibraryIds }
                    val librariesValue = if (totalLibs > 0) {
                        stringResource(DesignR.string.settings_libraries_active_count, activeLibs, totalLibs)
                    } else {
                        "0"
                    }

                    val plexRequester = submenuEntryRequesters.getValue(SettingsSubmenu.PLEX_CONNECTION)
                    val seerrRequester = submenuEntryRequesters.getValue(SettingsSubmenu.SEERR_CONNECTION)
                    val librariesRequester = submenuEntryRequesters.getValue(SettingsSubmenu.LIBRARIES)

                    AppleSettingsGroup {
                        AppleSettingsNavRow(
                            title = "Plex",
                            value = plexStatus,
                            modifier = Modifier
                                .focusRequester(firstRowRequester)
                                .focusRequester(plexRequester),
                            onClick = { onOpenSubmenu(SettingsSubmenu.PLEX_CONNECTION) }
                        )
                        AppleSettingsDivider()
                        AppleSettingsNavRow(
                            title = "Seerr",
                            value = seerrStatus,
                            modifier = Modifier.focusRequester(seerrRequester),
                            onClick = { onOpenSubmenu(SettingsSubmenu.SEERR_CONNECTION) }
                        )
                        AppleSettingsDivider()
                        AppleSettingsNavRow(
                            title = stringResource(DesignR.string.settings_row_libraries),
                            value = librariesValue,
                            modifier = Modifier.focusRequester(librariesRequester),
                            onClick = { onOpenSubmenu(SettingsSubmenu.LIBRARIES) }
                        )
                        AppleSettingsDivider()
                        // Plex is only ever reached over HTTPS, so this is a fact and not a choice.
                        AppleSettingsValueRow(
                            title = stringResource(DesignR.string.settings_encryption_title),
                            value = stringResource(DesignR.string.settings_encryption_value)
                        )
                    }
                }
            }

            SettingsCategory.THEME -> {
                item {
                    AppleSettingsGroup {
                        AppThemePreset.entries.forEachIndexed { index, preset ->
                            if (index > 0) AppleSettingsDivider()
                            AppleThemeRow(
                                preset = preset,
                                selected = selectedThemePreset == preset,
                                modifier = if (index == 0) Modifier.focusRequester(firstRowRequester) else Modifier,
                                onClick = { onSelectThemePreset(preset) }
                            )
                        }
                    }
                }
            }

            SettingsCategory.ABOUT -> {
                item {
                    val langRequester = submenuEntryRequesters.getValue(SettingsSubmenu.APP_LANGUAGE)
                    AppleSettingsGroup {
                        AppleSettingsNavRow(
                            title = stringResource(DesignR.string.settings_row_app_language),
                            value = selectedAppLanguage.nativeLabel,
                            modifier = Modifier
                                .focusRequester(firstRowRequester)
                                .focusRequester(langRequester),
                            onClick = { onOpenSubmenu(SettingsSubmenu.APP_LANGUAGE) }
                        )
                        AppleSettingsDivider()
                        AppleSettingsValueRow(
                            title = stringResource(DesignR.string.settings_about_app_version),
                            value = appVersionName,
                            clickable = false
                        )
                        AppleSettingsDivider()
                        AppleSettingsValueRow(
                            title = stringResource(DesignR.string.settings_about_build),
                            value = appVersionCode.toString(),
                            clickable = false
                        )
                        // Developer tooling stays out of the release build.
                        if (LocalContext.current.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                            AppleSettingsDivider()
                            AppleSettingsNavRow(
                                title = stringResource(DesignR.string.settings_diag_title),
                                onClick = onOpenDeveloperDiagnostics
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSubmenuPage(
    submenu: SettingsSubmenu,
    preferredVideoQuality: VideoQualityPreference,
    preferredAudioLanguage: PreferredAudioLanguage,
    selectedAppLanguage: AppLanguage,
    plexSession: PlexSessionSnapshot,
    plexActionMessage: String?,
    unpinnedLibraryIds: Set<String>,
    seerrConnection: SeerrConnectionSnapshot,
    firstRowRequester: FocusRequester,
    onBack: () -> Unit,
    onSelectVideoQuality: (VideoQualityPreference) -> Unit,
    onSelectAudioLanguage: (PreferredAudioLanguage) -> Unit,
    onSelectAppLanguage: (AppLanguage) -> Unit,
    onToggleLibraryPinned: (sectionId: String, pinned: Boolean) -> Unit,
    onConnectPlexServer: (String?) -> Unit,
    onLoadPlexServers: () -> Unit,
    onDisconnectPlex: () -> Unit,
    onOpenPlexConnect: () -> Unit,
    onConnectSeerrWithEndpoint: (String) -> Unit,
    onTestSeerrWithEndpoint: (String) -> Unit,
    onDisconnectSeerr: () -> Unit,
    seerrEnabled: Boolean = true,
    onSetSeerrEnabled: (Boolean) -> Unit = {},
    seerrTest: SeerrTestUi? = null,
    onClearSeerrTest: () -> Unit = {}
) {
    AppleSettingsBackHeader(
        title = localizedSubmenuTitle(submenu),
        onBack = onBack
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (submenu) {
            SettingsSubmenu.VIDEO_QUALITY -> {
                item {
                    AppleSettingsGroup {
                        VideoQualityPreference.entries.forEachIndexed { index, quality ->
                            if (index > 0) AppleSettingsDivider()
                            AppleSettingsRadioRow(
                                title = quality.displayName,
                                selected = preferredVideoQuality == quality,
                                modifier = if (index == 0) Modifier.focusRequester(firstRowRequester) else Modifier,
                                onSelect = { onSelectVideoQuality(quality) }
                            )
                        }
                    }
                }
            }

            SettingsSubmenu.AUDIO_LANGUAGE -> {
                item {
                    AppleSettingsGroup {
                        PreferredAudioLanguage.entries.forEachIndexed { index, language ->
                            if (index > 0) AppleSettingsDivider()
                            AppleSettingsRadioRow(
                                title = localizedAudioLanguageLabel(language),
                                selected = preferredAudioLanguage == language,
                                modifier = if (index == 0) Modifier.focusRequester(firstRowRequester) else Modifier,
                                onSelect = { onSelectAudioLanguage(language) }
                            )
                        }
                    }
                }
            }

            SettingsSubmenu.APP_LANGUAGE -> {
                item {
                    AppleSettingsGroup {
                        AppLanguage.entries.forEachIndexed { index, language ->
                            if (index > 0) AppleSettingsDivider()
                            AppleSettingsRadioRow(
                                title = language.nativeLabel,
                                selected = selectedAppLanguage == language,
                                modifier = if (index == 0) Modifier.focusRequester(firstRowRequester) else Modifier,
                                onSelect = { onSelectAppLanguage(language) }
                            )
                        }
                    }
                }
            }

            SettingsSubmenu.LIBRARIES -> {
                item {
                    if (plexSession.libraries.isEmpty()) {
                        AppleSettingsGroup {
                            AppleSettingsValueRow(
                                title = stringResource(DesignR.string.settings_status_not_connected),
                                value = "",
                                clickable = false
                            )
                        }
                    } else {
                        AppleSettingsGroup {
                            plexSession.libraries.forEachIndexed { index, library ->
                                if (index > 0) AppleSettingsDivider()
                                val checked = library.id !in unpinnedLibraryIds
                                AppleSettingsCheckboxRow(
                                    title = library.title,
                                    checked = checked,
                                    modifier = if (index == 0) Modifier.focusRequester(firstRowRequester) else Modifier,
                                    onToggle = { onToggleLibraryPinned(library.id, !checked) }
                                )
                            }
                        }
                    }
                }
            }

            SettingsSubmenu.PLEX_CONNECTION -> {
                item {
                    val isConnected = plexSession.authStatus == PlexAuthStatus.CONNECTED

                    val statusValue = if (isConnected) {
                        plexSession.activeServer?.serverName ?: stringResource(DesignR.string.settings_status_connected)
                    } else {
                        stringResource(DesignR.string.settings_status_not_connected)
                    }
                    val statusDetail = plexActionMessage ?: plexSession.lastError.orEmpty()
                    val servers = plexSession.availableServers
                    val activeId = plexSession.activeServer?.machineIdentifier
                    LaunchedEffect(isConnected) {
                        if (isConnected && servers.isEmpty()) onLoadPlexServers()
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppleSettingsGroup {
                            AppleSettingsValueRow(
                                title = stringResource(DesignR.string.settings_diag_conn_status),
                                value = statusValue,
                                subtitle = statusDetail,
                                clickable = false
                            )
                        }

                        if (servers.isNotEmpty()) {
                            AppleSettingsGroup {
                                servers.forEachIndexed { index, server ->
                                    if (index > 0) AppleSettingsDivider()
                                    AppleSettingsRadioRow(
                                        title = server.name,
                                        subtitle = if (server.connections.any { it.local }) {
                                            stringResource(DesignR.string.settings_plex_server_local)
                                        } else {
                                            stringResource(DesignR.string.settings_plex_server_remote)
                                        },
                                        selected = server.machineIdentifier == activeId,
                                        modifier = if (index == 0) Modifier.focusRequester(firstRowRequester) else Modifier,
                                        onSelect = {
                                            if (server.machineIdentifier != activeId) onConnectPlexServer(server.machineIdentifier)
                                        }
                                    )
                                }
                            }
                        }

                        AppleSettingsGroup {
                            AppleSettingsActionRow(
                                title = if (isConnected) {
                                    stringResource(DesignR.string.settings_plex_reconnect)
                                } else {
                                    stringResource(DesignR.string.settings_connect)
                                },
                                modifier = if (servers.isEmpty()) Modifier.focusRequester(firstRowRequester) else Modifier,
                                onClick = { onConnectPlexServer(activeId) }
                            )
                            if (isConnected) {
                                AppleSettingsDivider()
                                AppleSettingsActionRow(
                                    title = stringResource(DesignR.string.settings_seerr_disconnect),
                                    destructive = true,
                                    onClick = onDisconnectPlex
                                )
                            } else {
                                AppleSettingsDivider()
                                AppleSettingsActionRow(
                                    title = stringResource(DesignR.string.settings_plex_account_login),
                                    onClick = onOpenPlexConnect
                                )
                            }
                        }
                    }
                }
            }

            SettingsSubmenu.SEERR_CONNECTION -> {
                item {
                    var seerrScheme by remember(seerrConnection.endpoint) {
                        mutableStateOf(splitScheme(seerrConnection.endpoint).first)
                    }
                    var seerrAddress by remember(seerrConnection.endpoint) {
                        mutableStateOf(splitScheme(seerrConnection.endpoint).second)
                    }
                    val seerrEndpointInput = joinScheme(seerrScheme, seerrAddress)
                    val keyboardController = LocalSoftwareKeyboardController.current
                    val isConnected = seerrConnection.status == SeerrConnectionStatus.CONNECTED

                    val statusValue = when (seerrConnection.status) {
                        SeerrConnectionStatus.CONNECTED -> stringResource(DesignR.string.settings_status_connected)
                        SeerrConnectionStatus.CONNECTING -> stringResource(DesignR.string.settings_status_connecting)
                        SeerrConnectionStatus.ERROR -> stringResource(DesignR.string.settings_status_error)
                        else -> stringResource(DesignR.string.settings_status_not_connected)
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Spec 07 §6.5: Seerr on/off; off hides Discover and stops every Seerr request.
                        AppleSettingsGroup {
                            AppleSettingsCheckboxRow(
                                title = stringResource(DesignR.string.settings_seerr_enabled),
                                checked = seerrEnabled,
                                subtitle = if (seerrEnabled) "" else stringResource(DesignR.string.settings_seerr_enabled_hint_off),
                                modifier = Modifier.focusRequester(firstRowRequester),
                                onToggle = { onSetSeerrEnabled(!seerrEnabled) }
                            )
                        }
                        if (seerrEnabled) {
                        AppleSettingsGroup {
                            AppleSettingsValueRow(
                                title = stringResource(DesignR.string.settings_diag_conn_status),
                                value = statusValue,
                                subtitle = seerrConnection.detail.orEmpty(),
                                clickable = false
                            )
                        }

                        AppleSettingsGroup {
                            AppleSchemePickerRow(
                                title = stringResource(DesignR.string.settings_url_scheme),
                                scheme = seerrScheme,
                                onSelect = { seerrScheme = it; onClearSeerrTest() }
                            )
                            AppleSettingsDivider()
                            AppleSettingsTextFieldRow(
                                title = stringResource(DesignR.string.settings_seerr_host_title),
                                value = seerrAddress,
                                onValueChange = { seerrAddress = it; onClearSeerrTest() },
                                placeholder = "seerr.example.com"
                            )
                        }

                        AppleSettingsGroup {
                            if (isConnected) {
                                AppleSettingsActionRow(
                                    title = stringResource(DesignR.string.settings_seerr_disconnect),
                                    destructive = true,
                                    onClick = onDisconnectSeerr
                                )
                            } else {
                                AppleSettingsActionRow(
                                    title = stringResource(DesignR.string.settings_seerr_connect_plex),
                                    onClick = { onConnectSeerrWithEndpoint(seerrEndpointInput) }
                                )
                            }
                            AppleSettingsDivider()
                            AppleSettingsActionRow(
                                title = stringResource(DesignR.string.settings_seerr_test),
                                onClick = { onTestSeerrWithEndpoint(seerrEndpointInput) }
                            )
                        }
                        seerrTest?.let { SeerrTestLine(it) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun localizedCategoryTitle(category: SettingsCategory): String = when (category) {
    SettingsCategory.PLAYER -> stringResource(DesignR.string.settings_cat_player)
    SettingsCategory.AUDIO -> stringResource(DesignR.string.settings_cat_audio)
    SettingsCategory.CONNECTIONS -> stringResource(DesignR.string.settings_cat_connections)
    SettingsCategory.THEME -> stringResource(DesignR.string.settings_cat_theme)
    SettingsCategory.ABOUT -> stringResource(DesignR.string.settings_cat_about_short)
}

@Composable
private fun localizedSubmenuTitle(submenu: SettingsSubmenu): String = when (submenu) {
    SettingsSubmenu.VIDEO_QUALITY -> stringResource(DesignR.string.settings_row_video_quality)
    SettingsSubmenu.AUDIO_LANGUAGE -> stringResource(DesignR.string.settings_row_audio_language)
    SettingsSubmenu.PLEX_CONNECTION -> "Plex"
    SettingsSubmenu.SEERR_CONNECTION -> "Seerr"
    SettingsSubmenu.LIBRARIES -> stringResource(DesignR.string.settings_row_libraries)
    SettingsSubmenu.APP_LANGUAGE -> stringResource(DesignR.string.settings_row_app_language)
}

private fun categoryIcon(category: SettingsCategory): ImageVector = when (category) {
    SettingsCategory.PLAYER -> Icons.Rounded.PlayArrow
    SettingsCategory.AUDIO -> Icons.Rounded.Audiotrack
    SettingsCategory.CONNECTIONS -> Icons.Rounded.Settings
    SettingsCategory.THEME -> Icons.Rounded.AutoAwesome
    SettingsCategory.ABOUT -> Icons.Rounded.Info
}

@Composable
private fun localizedAudioLanguageLabel(language: PreferredAudioLanguage): String = when (language) {
    PreferredAudioLanguage.PLEX_DEFAULT -> stringResource(DesignR.string.settings_audio_lang_plex_default)
    PreferredAudioLanguage.GERMAN -> stringResource(DesignR.string.settings_audio_lang_german)
    PreferredAudioLanguage.ENGLISH -> stringResource(DesignR.string.settings_audio_lang_english)
    PreferredAudioLanguage.ORIGINAL -> stringResource(DesignR.string.settings_audio_lang_original)
}

private fun shortVideoQualityLabel(quality: VideoQualityPreference): String = when (quality) {
    VideoQualityPreference.ORIGINAL -> "Original"
    VideoQualityPreference.P1080_12M -> "1080p"
    VideoQualityPreference.P720_8M -> "720p · 8M"
    VideoQualityPreference.P720_4M -> "720p · 4M"
    VideoQualityPreference.P480_2M -> "480p"
}

@TvPreview
@Composable
private fun SettingsScreenPreview() {
    PlexCinemaTheme {
        SettingsScreenContent(
            audioLabel = "DD+ / Atmos",
            inSidebarOverlay = true,
            onOpenDeveloperDiagnostics = {}
        )
    }
}

/**
 * Separater Entwicklerdiagnose-Bereich (ADR-010) im aufgeräumten Apple-tvOS-Rauchglas-Stil:
 * 100 % echte Live-Daten (Gerät, PMS, Plex Home, Seerr, M6.2 Playback, ADR-005 Netzwerk,
 * ADR-006 Keystore, redigierter Log-Ringpuffer) und volle Fire-TV-D-Pad-Bedienbarkeit.
 */
@Composable
fun DeveloperDiagnosticsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val plexSession by viewModel.plexSession.collectAsStateWithLifecycle()
    val homeSession by viewModel.homeSession.collectAsStateWithLifecycle()
    val seerrConnection by viewModel.seerrConnection.collectAsStateWithLifecycle()
    val net by viewModel.networkResult.collectAsStateWithLifecycle()
    val sec by viewModel.secretReport.collectAsStateWithLifecycle()
    val playbackDiag by viewModel.playbackDiagnostics.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()

    val activeServer = plexSession.activeServer
    val parsedHostPort = remember(activeServer?.activeBaseUrl) {
        val raw = activeServer?.activeBaseUrl.orEmpty()
        val parsed = runCatching { android.net.Uri.parse(raw) }.getOrNull()
        val host = parsed?.host.orEmpty()
        val port = parsed?.port?.takeIf { it > 0 }?.toString() ?: "32400"
        host to port
    }
    var hostInput by remember(parsedHostPort.first) { mutableStateOf(parsedHostPort.first) }
    var portInput by remember(parsedHostPort.second) { mutableStateOf(parsedHostPort.second) }
    var hostEditMode by remember { mutableStateOf(false) }
    var portEditMode by remember { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current

    val initialFocus = remember { FocusRequester() }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    BackHandler { onBack() }

    LaunchedEffect(Unit) {
        viewModel.refreshLogs()
        withFrameNanos { }
        runCatching { initialFocus.requestFocus() }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0E))
            .padding(horizontal = 40.dp, vertical = 24.dp),
        contentPadding = PaddingValues(bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header + D-Pad-Schnellaktionsleiste
        // Spec 07: lets the first-run setup be tested on a set-up device without losing any sign-in.
        item {
            var resetDone by remember { mutableStateOf(false) }
            AppleSettingsGroup {
                AppleSettingsActionRow(
                    title = stringResource(if (resetDone) DesignR.string.dev_onboarding_reset_done else DesignR.string.dev_onboarding_reset),
                    onClick = { viewModel.resetOnboarding(); resetDone = true }
                )
            }
            Text(
                text = stringResource(DesignR.string.dev_onboarding_reset_hint),
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 10.dp, top = 6.dp)
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(DesignR.string.settings_diag_title),
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.4).sp
                    )
                    Text(
                        text = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})",
                        color = Color.White.copy(alpha = 0.50f),
                        fontSize = 12.sp
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DiagPillButton(
                        label = stringResource(DesignR.string.action_back),
                        leadingIcon = Icons.Rounded.ArrowBack,
                        modifier = Modifier.focusRequester(initialFocus),
                        onClick = onBack
                    )
                    DiagPillButton(
                        label = stringResource(DesignR.string.diag_check_dns),
                        onClick = { viewModel.runPlexDirectProbe(hostInput, portInput) }
                    )
                    DiagPillButton(
                        label = stringResource(DesignR.string.diag_check_keystore),
                        onClick = viewModel::verifySecretAfterRestart
                    )
                    DiagPillButton(
                        label = stringResource(DesignR.string.diag_refresh_logs),
                        onClick = viewModel::refreshLogs
                    )
                }
            }
        }

        // 2-Spalten-Live-Übersicht: Aktive Sitzung + Playback/PMS
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                DiagGlassSection(
                    title = stringResource(DesignR.string.diag_live_session),
                    modifier = Modifier.weight(1f)
                ) {
                    val serverSummary = if (activeServer != null) {
                        val flags = buildList {
                            if (activeServer.isHttps) add("TLS")
                            if (activeServer.isPlexDirect) add("plex.direct")
                            if (activeServer.isLocal) add("LAN")
                        }.joinToString(" · ")
                        "${activeServer.serverName} (${activeServer.version ?: "?"}) · $flags"
                    } else {
                        stringResource(DesignR.string.diag_not_connected)
                    }
                    val activeUser = homeSession.activeUser
                    val userSummary = if (activeUser != null) {
                        val role = when {
                            activeUser.isAdmin -> "Admin"
                            activeUser.isGuest -> stringResource(DesignR.string.diag_role_guest)
                            activeUser.isRestricted -> stringResource(DesignR.string.diag_role_managed)
                            else -> stringResource(DesignR.string.diag_role_member)
                        }
                        val autoTag = if (homeSession.isAutoLoginEnabledForActiveUser) "Auto-Login" else stringResource(DesignR.string.diag_manual)
                        "${activeUser.displayName} ($role · $autoTag)"
                    } else {
                        stringResource(DesignR.string.diag_no_home_profile)
                    }
                    val seerrSummary = buildString {
                        append(seerrConnection.status.name)
                        if (seerrConnection.endpoint.isNotBlank()) append(" · ${seerrConnection.endpoint}")
                        if (!seerrConnection.serverVersion.isNullOrBlank()) append(" (v${seerrConnection.serverVersion})")
                    }

                    DiagKeyValueRow("Plex Server", serverSummary)
                    DiagDivider()
                    DiagKeyValueRow("Server-Host", parsedHostPort.first.ifBlank { "—" })
                    DiagDivider()
                    DiagKeyValueRow("Plex Home", userSummary)
                    DiagDivider()
                    DiagKeyValueRow(stringResource(DesignR.string.diag_libraries), stringResource(DesignR.string.diag_libraries_active, plexSession.libraries.size))
                    DiagDivider()
                    DiagKeyValueRow("Seerr", seerrSummary)
                }

                DiagGlassSection(
                    title = stringResource(DesignR.string.diag_playback_title),
                    modifier = Modifier.weight(1f)
                ) {
                    val diag = playbackDiag
                    if (diag == null) {
                        Text(
                            text = stringResource(DesignR.string.diag_no_session),
                            color = Color.White.copy(alpha = 0.50f),
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    } else {
                        val srv = diag.serverSession
                        val verifiedModeText = srv?.verifiedMode?.name?.replace('_', ' ') ?: stringResource(DesignR.string.diag_not_determined)
                        val transcodingText = when {
                            srv == null -> stringResource(DesignR.string.diag_not_determined)
                            srv.isTranscoding -> stringResource(DesignR.string.diag_transcoding_yes, srv.transcodeReason ?: "PMS")
                            else -> stringResource(DesignR.string.diag_transcoding_no)
                        }
                        DiagKeyValueRow(stringResource(DesignR.string.diag_title), "${diag.title} (#${diag.ratingKey})")
                        DiagDivider()
                        DiagKeyValueRow(stringResource(DesignR.string.diag_mode), "${diag.plannedMode.name.replace('_', ' ')} → $verifiedModeText", valueColor = CinemaColors.Amber)
                        DiagDivider()
                        DiagKeyValueRow("Transcoding", transcodingText)
                        DiagDivider()
                        DiagKeyValueRow("Video", "${srv?.videoCodec ?: "—"} (${srv?.videoDecision ?: "?"}) · ${diag.videoDecoderName ?: "—"}")
                        DiagDivider()
                        DiagKeyValueRow("Audio", "${srv?.audioCodec ?: "—"} (${srv?.audioDecision ?: "?"}) · ${diag.audioDecoderName ?: "—"}")
                        DiagDivider()
                        DiagKeyValueRow("Sync / Drops", "${diag.startPositionMs / 1000L}s · ${diag.lastSyncEvent} · Drops: ${diag.droppedFrames}")
                        if (!diag.lastErrorSummary.isNullOrBlank()) {
                            DiagDivider()
                            DiagKeyValueRow(stringResource(DesignR.string.diag_error), diag.lastErrorSummary!!, valueColor = CinemaColors.MissingCrimson)
                        }
                    }
                }
            }
        }

        // ADR-005 Netzwerk-Prüfung (vorbelegt mit echtem PMS-Host, D-Pad-Edit-Guard)
        item {
            DiagGlassSection(title = stringResource(DesignR.string.diag_network_title)) {
                DiagDivider()
                DiagKeyValueRow("DNS", "${statusTag(net.dns.status)} — ${net.dns.detail}", statusColor(net.dns.status))
                DiagDivider()
                DiagKeyValueRow("TCP", "${statusTag(net.tcp.status)} — ${net.tcp.detail}", statusColor(net.tcp.status))
                DiagDivider()
                DiagKeyValueRow("TLS", "${statusTag(net.tls.status)} — ${net.tls.detail}", statusColor(net.tls.status))
                DiagDivider()
                DiagKeyValueRow("HTTPS", "${statusTag(net.https.status)} — ${net.https.detail}", statusColor(net.https.status))

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = hostInput,
                        onValueChange = { hostInput = it },
                        readOnly = !hostEditMode,
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        label = {
                            Text(
                                text = if (hostEditMode) stringResource(DesignR.string.diag_host_editing) else stringResource(DesignR.string.diag_host_edit_hint),
                                fontSize = 11.sp
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.White.copy(alpha = 0.80f),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                            focusedContainerColor = Color.White.copy(alpha = 0.08f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.03f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White.copy(alpha = 0.88f),
                            focusedLabelColor = Color.White.copy(alpha = 0.85f),
                            unfocusedLabelColor = Color.White.copy(alpha = 0.48f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged {
                                if (!it.isFocused) {
                                    hostEditMode = false
                                    keyboardController?.hide()
                                }
                            }
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (keyEvent.key) {
                                    Key.DirectionCenter, Key.Enter -> {
                                        if (!hostEditMode) {
                                            hostEditMode = true
                                            keyboardController?.show()
                                            true
                                        } else false
                                    }
                                    Key.Back, Key.Escape -> {
                                        if (hostEditMode) {
                                            hostEditMode = false
                                            keyboardController?.hide()
                                            true
                                        } else false
                                    }
                                    else -> false
                                }
                            }
                    )
                    OutlinedTextField(
                        value = portInput,
                        onValueChange = { portInput = it },
                        readOnly = !portEditMode,
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        label = { Text(if (portEditMode) "Port*" else "Port", fontSize = 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.White.copy(alpha = 0.80f),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                            focusedContainerColor = Color.White.copy(alpha = 0.08f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.03f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White.copy(alpha = 0.88f),
                            focusedLabelColor = Color.White.copy(alpha = 0.85f),
                            unfocusedLabelColor = Color.White.copy(alpha = 0.48f)
                        ),
                        modifier = Modifier
                            .weight(0.24f)
                            .onFocusChanged {
                                if (!it.isFocused) {
                                    portEditMode = false
                                    keyboardController?.hide()
                                }
                            }
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (keyEvent.key) {
                                    Key.DirectionCenter, Key.Enter -> {
                                        if (!portEditMode) {
                                            portEditMode = true
                                            keyboardController?.show()
                                            true
                                        } else false
                                    }
                                    Key.Back, Key.Escape -> {
                                        if (portEditMode) {
                                            portEditMode = false
                                            keyboardController?.hide()
                                            true
                                        } else false
                                    }
                                    else -> false
                                }
                            }
                    )
                    DiagPillButton(
                        label = stringResource(DesignR.string.diag_start_probe),
                        onClick = { viewModel.runPlexDirectProbe(hostInput, portInput) }
                    )
                }
            }
        }

        // ADR-006 Keystore & Redaction
        item {
            DiagGlassSection(title = "Secret Storage & Redaction (ADR-006)") {
                DiagKeyValueRow("AES-GCM Roundtrip", boolTag(sec.aesGcmRoundtripOk), boolColor(sec.aesGcmRoundtripOk))
                DiagDivider()
                DiagKeyValueRow(stringResource(DesignR.string.diag_persistence), boolTag(sec.persistenceAfterRestartOk), boolColor(sec.persistenceAfterRestartOk))
                DiagDivider()
                DiagKeyValueRow("Redaction Header", boolTag(sec.headerRedactionOk), boolColor(sec.headerRedactionOk))
                DiagDivider()
                DiagKeyValueRow(stringResource(DesignR.string.diag_redaction_query), boolTag(sec.queryRedactionOk), boolColor(sec.queryRedactionOk))
                if (sec.detail.isNotBlank()) {
                    DiagDivider()
                    DiagKeyValueRow("Status", sec.detail, valueColor = CinemaColors.Amber)
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DiagPillButton(label = stringResource(DesignR.string.diag_write_sentinel), onClick = viewModel::writeSecretSentinel)
                    DiagPillButton(label = stringResource(DesignR.string.diag_verify_after_restart), onClick = viewModel::verifySecretAfterRestart)
                }
            }
        }

        // Redigierter Log-Ringpuffer
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(DesignR.string.diag_log_buffer, logs.size),
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                DiagPillButton(
                    label = stringResource(DesignR.string.connect_refresh),
                    onClick = viewModel::refreshLogs
                )
            }
        }
        item {
            DiagGlassSection(title = null) {
                if (logs.isEmpty()) {
                    Text(
                        text = stringResource(DesignR.string.diag_no_logs),
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 12.sp
                    )
                } else {
                    logs.take(35).forEachIndexed { idx, entry ->
                        if (idx > 0) DiagDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "${entry.level}/${entry.tag}",
                                color = Color.White.copy(alpha = 0.45f),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.fillMaxWidth(0.16f)
                            )
                            Text(
                                text = entry.message,
                                color = Color.White.copy(alpha = 0.80f),
                                fontSize = 11.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagGlassSection(
    title: String?,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF15151B))
            .border(0.6.dp, Color.White.copy(alpha = 0.09f), shape)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        content()
    }
}

@Composable
private fun DiagKeyValueRow(
    label: String,
    value: String,
    valueColor: Color = Color.White.copy(alpha = 0.86f)
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.50f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.fillMaxWidth(0.32f)
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun DiagDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(Color.White.copy(alpha = 0.06f))
    )
}

@Composable
private fun DiagPillButton(
    label: String,
    leadingIcon: ImageVector? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (focused) AppleFocusPillBg else Color.White.copy(alpha = 0.09f))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (focused) AppleFocusPillInk else Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(15.dp)
            )
        }
        Text(
            text = label,
            color = if (focused) AppleFocusPillInk else Color.White.copy(alpha = 0.90f),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
        )
    }
}

@Composable
private fun statusTag(status: ProbeStatus): String = when (status) {
    ProbeStatus.PENDING -> stringResource(DesignR.string.diag_pending)
    ProbeStatus.SUCCESS -> stringResource(DesignR.string.diag_success)
    ProbeStatus.FAILED -> stringResource(DesignR.string.diag_failed)
}

@Composable
private fun statusColor(status: ProbeStatus): Color = when (status) {
    ProbeStatus.PENDING -> Color.White.copy(alpha = 0.50f)
    ProbeStatus.SUCCESS -> CinemaColors.AvailableGreen
    ProbeStatus.FAILED -> CinemaColors.MissingCrimson
}

@Composable
private fun boolTag(value: Boolean?): String = when (value) {
    true -> stringResource(DesignR.string.diag_success)
    false -> stringResource(DesignR.string.diag_failed)
    null -> stringResource(DesignR.string.diag_pending)
}

@Composable
private fun boolColor(value: Boolean?): Color = when (value) {
    true -> CinemaColors.AvailableGreen
    false -> CinemaColors.MissingCrimson
    null -> Color.White.copy(alpha = 0.50f)
}

sealed interface SeerrTestUi {
    data object Running : SeerrTestUi
    data class Ok(val version: String, val username: String?) : SeerrTestUi
    data class Failed(val message: String) : SeerrTestUi
}

/** Result line of „Verbindung testen“ under the action group: dot + text, like the status lines elsewhere. */
@Composable
private fun SeerrTestLine(test: SeerrTestUi) {
    val (dot, text) = when (test) {
        SeerrTestUi.Running -> CinemaColors.ProcessingAmber to stringResource(DesignR.string.settings_seerr_test_running)
        is SeerrTestUi.Ok -> CinemaColors.AvailableGreen to (
            test.username?.let { stringResource(DesignR.string.settings_seerr_test_ok_user, test.version, it) }
                ?: stringResource(DesignR.string.settings_seerr_test_ok, test.version)
            )
        is SeerrTestUi.Failed -> CinemaColors.MissingCrimson to test.message
    }
    Row(
        modifier = Modifier.padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
        Text(text = text, color = Color.White.copy(alpha = 0.72f), fontSize = 11.5.sp)
    }
}
