package com.plexcinema

import com.plexcinema.core.common.AppText
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.plexcinema.core.common.AppResult
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.PlexCinemaTheme
import com.plexcinema.data.network.NetworkDiagnosticsProbe
import com.plexcinema.data.security.SecretPersistenceValidator
import com.plexcinema.domain.model.AppThemePreset
import com.plexcinema.domain.model.HomeLoadState
import com.plexcinema.domain.model.PlexAuthStatus
import com.plexcinema.domain.model.StartupReadinessPolicy
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.PlexAuthRepository
import com.plexcinema.domain.repository.SettingsRepository
import com.plexcinema.features.settings.PlexProfileSelectionScreen
import com.plexcinema.domain.model.PlexHomeSessionStatus
import com.plexcinema.domain.repository.SeerrRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var secretValidator: SecretPersistenceValidator

    @Inject
    lateinit var networkProbe: NetworkDiagnosticsProbe

    @Inject
    lateinit var plexAuthRepository: PlexAuthRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var mediaRepository: MediaRepository

    @Inject
    lateinit var seerrRepository: SeerrRepository

    @Inject
    lateinit var cardTitleLogos: com.plexcinema.domain.usecase.CardTitleLogos

    private val debugPlayRatingKey = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleDebugDiagnosticIntent(intent)
        setContent {
            val activeThemePreset by settingsRepository.selectedThemePreset
                .collectAsStateWithLifecycle(initialValue = AppThemePreset.VELVET_GALLERY)
            val activeLanguage by settingsRepository.appLanguage
                .collectAsStateWithLifecycle(initialValue = com.plexcinema.domain.model.AppLanguage.DE)
            val localizedResourcesContext = remember(this, activeLanguage) {
                val locale = java.util.Locale(activeLanguage.languageTag)
                java.util.Locale.setDefault(locale)
                com.plexcinema.core.common.AppText.english = activeLanguage == com.plexcinema.domain.model.AppLanguage.EN
                val config = android.content.res.Configuration(resources.configuration).apply {
                    setLocale(locale)
                }
                val resContext = createConfigurationContext(config)
                object : android.content.ContextWrapper(this@MainActivity) {
                    override fun getResources(): android.content.res.Resources = resContext.resources
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalContext provides localizedResourcesContext,
                androidx.compose.ui.platform.LocalConfiguration provides localizedResourcesContext.resources.configuration,
                com.plexcinema.core.designsystem.components.LocalCardTitleLogos provides cardTitleLogos
            ) {
                PlexCinemaTheme(preset = activeThemePreset) {
                    PlexflixRootShell(
                        plexAuthRepository = plexAuthRepository,
                        settingsRepository = settingsRepository,
                        mediaRepository = mediaRepository,
                        seerrRepository = seerrRepository,
                        debugPlayRatingKey = debugPlayRatingKey.value,
                        onConsumeDebugPlay = { debugPlayRatingKey.value = null },
                        onExitApp = { finish() }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDebugDiagnosticIntent(intent)
    }

    private fun handleDebugDiagnosticIntent(intent: Intent?) {
        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!isDebuggable) return
        val playRk = intent?.getStringExtra("play_rating_key")?.trim()
        if (!playRk.isNullOrBlank()) {
            debugPlayRatingKey.value = playRk
        }
        val action = intent?.getStringExtra("diag_action") ?: return
        lifecycleScope.launch {
            when (action) {
                "write_secret" -> {
                    val report = secretValidator.writeTestSentinel()
                    Log.i(
                        "ADR006",
                        "WRITE aesGcmRoundtrip=${report.aesGcmRoundtripOk} headerRedaction=${report.headerRedactionOk} queryRedaction=${report.queryRedactionOk}"
                    )
                }
                "verify_secret" -> {
                    val report = secretValidator.verifyAfterRestart()
                    Log.i(
                        "ADR006",
                        "VERIFY aesGcmRoundtrip=${report.aesGcmRoundtripOk} persistenceAfterRestart=${report.persistenceAfterRestartOk} headerRedaction=${report.headerRedactionOk} queryRedaction=${report.queryRedactionOk}"
                    )
                }
                "probe_pms" -> {
                    val host = intent.getStringExtra("host")?.trim().orEmpty()
                    val port = intent.getIntExtra("port", 32400)
                    if (host.isNotBlank()) {
                        val res = networkProbe.probeHttpsEndpoint(host = host, port = port)
                        Log.i(
                            "ADR005",
                            "PROBE host=${res.targetHost}:${res.targetPort} DNS=${res.dns.status}(${res.dns.detail}) | TCP=${res.tcp.status}(${res.tcp.detail}) | TLS=${res.tls.status}(${res.tls.detail}) | HTTPS=${res.https.status}(${res.https.detail})"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlexflixRootShell(
    plexAuthRepository: PlexAuthRepository,
    settingsRepository: SettingsRepository,
    mediaRepository: MediaRepository,
    seerrRepository: SeerrRepository,
    debugPlayRatingKey: String? = null,
    onConsumeDebugPlay: () -> Unit = {},
    onExitApp: () -> Unit = {}
) {
    val plexSession by plexAuthRepository.sessionState.collectAsStateWithLifecycle()
    val homeSession by plexAuthRepository.homeSessionState.collectAsStateWithLifecycle()
    val unpinnedLibraryIds by settingsRepository.unpinnedLibraryIds.collectAsStateWithLifecycle(initialValue = emptySet())
    // First-run setup (docs/design/07-first-run-onboarding.md); null until the flags are read.
    val onboardingFlags by settingsRepository.onboardingFlags.collectAsStateWithLifecycle(initialValue = null)
    val seerrEnabled by settingsRepository.seerrEnabled.collectAsStateWithLifecycle(initialValue = true)
    val rootScope = androidx.compose.runtime.rememberCoroutineScope()
    var sessionRestored by remember { mutableStateOf(false) }
    var minSplashAnimationDone by rememberSaveable { mutableStateOf(false) }
    var splashCompleted by rememberSaveable { mutableStateOf(false) }
    var homeLoadState by remember { mutableStateOf(HomeLoadState()) }
    // Joe 2026-12-07: user context whose Home has been shown; until then one loading screen covers sign-in and load.
    var homeShownForEpoch by remember { mutableStateOf(-1L) }
    var showUserSwitcher by remember { mutableStateOf(false) }
    var lastObservedUserEpoch by remember { mutableStateOf(0L) }

    LaunchedEffect(Unit) {
        plexAuthRepository.restoreSession()
        sessionRestored = true
    }

    // Bei jedem Benutzerwechsel oder Abmelden sofort alle Caches + Seerr-Kontext invalidieren
    LaunchedEffect(homeSession.userContextEpoch) {
        val epoch = homeSession.userContextEpoch
        if (epoch > 0L && epoch != lastObservedUserEpoch) {
            lastObservedUserEpoch = epoch
            // Reset first: Home may report READY while Seerr is still answering; a later reset would swallow it
            // and keep the splash up for good. Seerr signs in on its own and never blocks the start.
            homeLoadState = HomeLoadState()
            mediaRepository.clearCache()
            val signedIn = homeSession.status == PlexHomeSessionStatus.SIGNED_IN
            rootScope.launch { seerrRepository.onActiveUserChanged(isSignedIn = signedIn) }
        }
    }

    val isServerConnected = plexSession.authStatus == PlexAuthStatus.CONNECTED &&
        plexSession.activeServer != null
    val isProfileSelectionRequired = isServerConnected &&
        (homeSession.status == PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION ||
            homeSession.status == PlexHomeSessionStatus.ERROR ||
            homeSession.status == PlexHomeSessionStatus.LOADING_USERS ||
            homeSession.status == PlexHomeSessionStatus.AUTHENTICATING)
    val isHomeSignedIn = isServerConnected && homeSession.status == PlexHomeSessionStatus.SIGNED_IN

    // First flag write: a working Plex setup from before the onboarding counts as set up (migration), otherwise
    // the setup starts. Until it is written the splash stays, so no step flashes.
    val flagsSnapshot = onboardingFlags
    val flagsNeedInit = sessionRestored && flagsSnapshot != null && flagsSnapshot.completed == null
    LaunchedEffect(flagsNeedInit) {
        if (!flagsNeedInit) return@LaunchedEffect
        if (com.plexcinema.domain.model.OnboardingStepPolicy.needsMigration(flagsSnapshot!!, isServerConnected)) {
            settingsRepository.setOnboardingWelcomePassed(true)
            settingsRepository.setOnboardingSeerrDecided(true)
            settingsRepository.setOnboardingCompleted(true)
        } else {
            settingsRepository.setOnboardingCompleted(false)
        }
    }
    val onboardingStep: com.plexcinema.domain.model.OnboardingStep? =
        flagsSnapshot?.takeIf { sessionRestored && it.completed != null }?.let {
            com.plexcinema.domain.model.OnboardingStepPolicy.resolve(
                completed = it.completed == true,
                welcomePassed = it.welcomePassed,
                plexReady = isServerConnected,
                profileRequired = isProfileSelectionRequired,
                seerrDecided = it.seerrDecided
            )
        }
    val inOnboarding = onboardingStep != null && onboardingStep != com.plexcinema.domain.model.OnboardingStep.FINISHED

    val shouldDismissSplash = when {
        !sessionRestored || !minSplashAnimationDone -> false
        onboardingStep == null -> false
        inOnboarding -> true
        !isServerConnected -> true
        homeSession.status == PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION ||
            homeSession.status == PlexHomeSessionStatus.ERROR -> true
        isHomeSignedIn -> StartupReadinessPolicy.shouldDismissSplash(
            sessionRestored = sessionRestored,
            isServerConnected = true,
            homeLoadState = homeLoadState,
            minAnimationCompleted = minSplashAnimationDone
        )
        else -> false
    }
    LaunchedEffect(shouldDismissSplash) {
        if (shouldDismissSplash && !splashCompleted) {
            splashCompleted = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaColors.Obsidian)
    ) {
        val profileScreen: @Composable (Boolean) -> Unit = { allowCancel ->
            PlexProfileSelectionScreen(
                homeSession = homeSession,
                allowCancel = allowCancel,
                onSelectUser = { user, pin ->
                    rootScope.launch {
                        val res = plexAuthRepository.switchHomeUser(user.uuid, pin)
                        if (res is com.plexcinema.core.common.AppResult.Success) {
                            showUserSwitcher = false
                        }
                    }
                },
                onRetryLoad = {
                    rootScope.launch { plexAuthRepository.loadHomeUsers() }
                },
                onClearPinError = { plexAuthRepository.clearHomePinError() },
                onCancel = { showUserSwitcher = false }
            )
        }
        if (inOnboarding) {
            com.plexcinema.features.settings.OnboardingHost(
                step = onboardingStep!!,
                onExitApp = onExitApp,
                profileContent = { profileScreen(false) }
            )
        } else if (onboardingStep == null) {
            // Flags not read yet: the splash covers this frame.
        } else if (isServerConnected && (showUserSwitcher || isProfileSelectionRequired)) {
            profileScreen(showUserSwitcher && isHomeSignedIn)
        } else if (isHomeSignedIn) {
            androidx.compose.runtime.key(homeSession.activeUser?.uuid, homeSession.userContextEpoch) {
                ConnectedAppShell(
                    plexSessionLibraries = plexSession.libraries,
                    unpinnedLibraryIds = unpinnedLibraryIds,
                    homeSession = homeSession,
                    mediaRepository = mediaRepository,
                    seerrEnabled = seerrEnabled,
                    splashFinished = splashCompleted,
                    onHomeLoadStateChanged = { state ->
                        homeLoadState = state
                        if (state.status == com.plexcinema.domain.model.HomeReadinessStatus.READY || state.status == com.plexcinema.domain.model.HomeReadinessStatus.ERROR) {
                            homeShownForEpoch = homeSession.userContextEpoch
                        }
                    },
                    onRequestSwitchUser = {
                        showUserSwitcher = true
                        rootScope.launch { plexAuthRepository.loadHomeUsers() }
                    },
                    onSetAutoLogin = { uuid ->
                        rootScope.launch { plexAuthRepository.setAutoLoginUser(uuid) }
                    },
                    onSignOutHomeUser = {
                        showUserSwitcher = false
                        rootScope.launch { plexAuthRepository.signOutHomeUser() }
                    },
                    debugPlayRatingKey = debugPlayRatingKey,
                    onConsumeDebugPlay = onConsumeDebugPlay,
                    onExitApp = onExitApp
                )
            }
        }

        // One loading screen from „Wird geladen“ of the sign-in until Home is ready (same screen as the sign-in state).
        // Not during setup: Home is not composed there, so it would never report ready.
        if (!inOnboarding && isHomeSignedIn && splashCompleted && homeShownForEpoch != homeSession.userContextEpoch) {
            com.plexcinema.core.designsystem.components.PlexflixLoadingScreen(
                text = androidx.compose.ui.res.stringResource(com.plexcinema.core.designsystem.R.string.start_loading)
            )
        }

        AnimatedVisibility(
            visible = !splashCompleted,
            exit = fadeOut(animationSpec = tween(320))
        ) {
            PlexflixSplashOverlay(
                isLoading = !shouldDismissSplash,
                onMinAnimationFinished = { minSplashAnimationDone = true }
            )
        }
        if (!splashCompleted) {
            var splashSlow by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(com.plexcinema.core.designsystem.components.PlexflixLoadingBackground.SLOW_AFTER_MS)
                splashSlow = true
            }
            if (splashSlow) {
                com.plexcinema.core.designsystem.components.PlexflixLoadingScreen(
                    text = androidx.compose.ui.res.stringResource(com.plexcinema.core.designsystem.R.string.start_loading),
                    slowAfterMs = 0L
                )
            }
        }
    }
}
