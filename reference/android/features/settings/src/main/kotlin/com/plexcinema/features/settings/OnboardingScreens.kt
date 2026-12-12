package com.plexcinema.features.settings

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.draw.drawBehind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.CinemaArtworkImage
import com.plexcinema.core.designsystem.components.CinemaPillButton
import com.plexcinema.core.designsystem.components.ExitConfirmationDialog
import com.plexcinema.core.designsystem.components.PlexUserAvatar
import com.plexcinema.core.designsystem.components.PlexflixWordmarkLogo
import com.plexcinema.core.designsystem.components.QrCodeBox
import com.plexcinema.core.designsystem.components.RequestsStatusBadge
import com.plexcinema.core.designsystem.components.focusRing
import com.plexcinema.core.designsystem.components.requestsStatusLabelRes
import com.plexcinema.core.designsystem.components.tvLongPressAction
import com.plexcinema.core.designsystem.navigation.requestFocusSafely
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.ManropeFontFamily
import com.plexcinema.domain.model.OnboardingStep
import com.plexcinema.domain.model.PlexServerInfo
import com.plexcinema.domain.usecase.RequestsBadgeSize
import com.plexcinema.domain.usecase.RequestsStatusKind

// Spec: docs/design/07-first-run-onboarding.md (Velvet Gallery, TV OS Deck look, Manrope only).

private val Hairline = Color(0x14FFFFFF)
private val Muted = Color(0xFF71717A)

/**
 * First-run setup host. [step] comes from OnboardingStepPolicy; [profileContent] is the existing profile picker.
 * RECONNECT_PLEX is the Plex step without step indicator after a finished setup lost its Plex sign-in.
 */
@Composable
fun OnboardingHost(
    step: OnboardingStep,
    onExitApp: () -> Unit,
    profileContent: @Composable () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel()
) {
    val confirmPending by viewModel.plexConfirmPending.collectAsState()
    var showExit by remember { mutableStateOf(false) }
    // 2e stays on screen after the server connected until „Weiter“, even though Plex is ready already.
    val screen = when {
        confirmPending && (step == OnboardingStep.PROFILE || step == OnboardingStep.SEERR) -> OnboardingStep.PLEX
        else -> step
    }

    Box(Modifier.fillMaxSize().background(CinemaColors.Obsidian)) {
        DriftingLights()
        AnimatedContent(
            targetState = screen,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) },
            label = "onboardingStep"
        ) { target ->
            when (target) {
                OnboardingStep.WELCOME -> WelcomeScreen(onStart = viewModel::startSetup)
                OnboardingStep.PLEX, OnboardingStep.RECONNECT_PLEX ->
                    PlexStepScreen(viewModel, reconnect = target == OnboardingStep.RECONNECT_PLEX)
                OnboardingStep.PROFILE -> profileContent()
                OnboardingStep.SEERR -> SeerrStepScreen(viewModel)
                OnboardingStep.DONE -> DoneScreen(viewModel)
                OnboardingStep.FINISHED -> Unit
            }
        }

        BackHandler(enabled = !showExit) {
            when (screen) {
                OnboardingStep.WELCOME, OnboardingStep.RECONNECT_PLEX -> showExit = true
                OnboardingStep.PLEX -> viewModel.leavePlex()
                OnboardingStep.SEERR -> viewModel.backToPlexConfirm()
                OnboardingStep.DONE -> viewModel.backFromDone()
                else -> Unit
            }
        }
        ExitConfirmationDialog(
            visible = showExit,
            onDismiss = { showExit = false },
            onConfirmExit = onExitApp,
            modifier = Modifier.fillMaxSize()
        )
        BackHandler(enabled = showExit) { showExit = false }
    }
}

// ---------------------------------------------------------------- background

/** One light: colour, rest position and drift as fractions of the screen, whole turns per cycle. */
private class Light(val color: Color, val x: Float, val y: Float, val radius: Float, val turns: Int, val phase: Float)

private val Lights = listOf(
    Light(Color(0x66E11D48), 0.82f, 0.18f, 0.55f, 2, 0.00f),
    Light(Color(0x667C3AED), 0.60f, 0.88f, 0.62f, 3, 0.35f),
    Light(Color(0x550891B2), 0.08f, 0.82f, 0.55f, 2, 0.60f),
    Light(Color(0x3DF59E0B), 0.30f, 0.05f, 0.45f, 3, 0.80f)
)

/** Slowly drifting colour behind the setup steps. Only the draw phase reads the clock: no recomposition. */
@Composable
private fun DriftingLights() {
    val time = rememberInfiniteTransition(label = "lights").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(48_000, easing = LinearEasing)),
        label = "lightsTime"
    )
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(Color(0xFF110F22))
            for (light in Lights) {
                val angle = (time.value * light.turns + light.phase) * 2f * PI.toFloat()
                val center = Offset(
                    size.width * (light.x + 0.10f * cos(angle)),
                    size.height * (light.y + 0.12f * sin(angle))
                )
                val radius = size.width * light.radius
                drawCircle(
                    Brush.radialGradient(listOf(light.color, Color.Transparent), center = center, radius = radius),
                    radius = radius,
                    center = center
                )
            }
        }
    )
}

// ---------------------------------------------------------------- scaffold

@Composable
private fun OnboardingScaffold(
    stepIndex: Int?,
    left: @Composable ColumnScope.() -> Unit,
    right: (@Composable BoxScope.() -> Unit)? = null,
    background: @Composable BoxScope.() -> Unit = {},
    top: Dp = 80.dp,
    bottom: Dp = 64.dp
) {
    Box(Modifier.fillMaxSize()) {
        background()
        PlexflixWordmarkLogo(
            modifier = Modifier.padding(start = 56.dp, top = 36.dp).height(22.dp).align(Alignment.TopStart)
        )
        if (stepIndex != null) {
            StepIndicator(stepIndex, Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 56.dp))
        }
        Row(
            Modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, top = top, bottom = bottom),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.width(420.dp), content = left)
            Spacer(Modifier.weight(1f))
            if (right != null) Box(Modifier.width(384.dp), contentAlignment = Alignment.Center, content = right)
        }
    }
}

@Composable
private fun StepIndicator(active: Int, modifier: Modifier = Modifier) {
    val labels = listOf(
        stringResource(DesignR.string.onboarding_step_plex),
        stringResource(DesignR.string.onboarding_step_seerr),
        stringResource(DesignR.string.onboarding_step_done)
    )
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        labels.forEachIndexed { i, label ->
            if (i > 0) Box(Modifier.width(20.dp).height(1.dp).background(Color(0x1FFFFFFF)))
            Text(
                text = if (i < active) "✓ $label" else label,
                color = when {
                    i < active -> CinemaColors.TextSecondary
                    i == active -> CinemaColors.TextPrimary
                    else -> Muted
                },
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun Headline(text: String, size: TextUnit = 30.sp) {
    Text(
        text = text,
        color = CinemaColors.TextPrimary,
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = size,
        lineHeight = (size.value * 1.15f).sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun Body(text: String) {
    Text(
        text = text,
        color = CinemaColors.TextSecondary,
        fontFamily = ManropeFontFamily,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        modifier = Modifier.padding(top = 12.dp).widthIn(max = 380.dp)
    )
}

@Composable
private fun Meta(text: String, modifier: Modifier = Modifier) {
    Text(text, color = CinemaColors.TextSecondary, fontFamily = ManropeFontFamily, fontSize = 13.sp, modifier = modifier)
}

/** Status line: dot + text. Amber = running/waiting, green = done, crimson = error, grey = off. */
@Composable
private fun StatusLine(dot: Color, text: String, modifier: Modifier = Modifier.padding(top = 20.dp)) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Text(text, color = Color(0xFFE4E4E7), fontFamily = ManropeFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp)
    }
}

@Composable
private fun ButtonRow(content: @Composable () -> Unit) {
    Row(Modifier.padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { content() }
}

/** Moves the focus to [requester] whenever [key] changes (state change inside a step). */
@Composable
private fun StartFocus(key: Any?, requester: FocusRequester) {
    LaunchedEffect(key) { requestFocusSafely(requester) }
}

/** Invisible focus anchor for states without a control (searching, connecting), so the focus is never lost. */
@Composable
private fun FocusAnchor(requester: FocusRequester) {
    Box(Modifier.size(1.dp).focusRequester(requester).focusable())
}

@Composable
private fun Card(modifier: Modifier = Modifier, alpha: Float = 1f, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(16.dp))
            .background(CinemaColors.SurfaceDark)
            .border(1.dp, Hairline, RoundedCornerShape(16.dp))
            .padding(28.dp),
        content = content
    )
}

// ---------------------------------------------------------------- 1 · Welcome

@Composable
private fun WelcomeScreen(onStart: () -> Unit) {
    val focus = remember { FocusRequester() }
    StartFocus(Unit, focus)
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.align(Alignment.CenterStart).padding(start = 56.dp).width(460.dp)) {
            PlexflixWordmarkLogo(Modifier.height(36.dp))
            Spacer(Modifier.height(24.dp))
            Headline(stringResource(DesignR.string.onboarding_welcome_title), size = 44.sp)
            Body(stringResource(DesignR.string.onboarding_welcome_body))
            ButtonRow {
                CinemaPillButton(
                    label = stringResource(DesignR.string.onboarding_welcome_start),
                    onClick = onStart,
                    primary = true,
                    modifier = Modifier.focusRequester(focus)
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 2 · Plex

@Composable
private fun PlexStepScreen(viewModel: OnboardingViewModel, reconnect: Boolean) {
    val phase by viewModel.plex.collectAsState()
    val session by viewModel.plexSession.collectAsState()
    LaunchedEffect(Unit) { viewModel.enterPlex() }
    val focus = remember { FocusRequester() }
    StartFocus(phase::class, focus)
    val stepIndex = if (reconnect) null else 0

    when (val p = phase) {
        PlexPhase.Idle, PlexPhase.Requesting, is PlexPhase.Code -> {
            val code = p as? PlexPhase.Code
            OnboardingScaffold(
                stepIndex = stepIndex,
                left = {
                    if (reconnect) {
                        StatusLine(CinemaColors.ProcessingAmber, stringResource(DesignR.string.onboarding_plex_reconnect_notice), Modifier.padding(bottom = 14.dp))
                    }
                    Headline(stringResource(if (reconnect) DesignR.string.onboarding_plex_reconnect_title else DesignR.string.onboarding_plex_title))
                    PlexLinkBody()
                    val retry = code?.retry
                    StatusLine(
                        CinemaColors.ProcessingAmber,
                        when {
                            code == null -> stringResource(DesignR.string.onboarding_plex_requesting)
                            retry != null && retry.rateLimited -> stringResource(DesignR.string.onboarding_plex_retrying_ratelimit, retry.seconds)
                            retry != null -> stringResource(DesignR.string.onboarding_plex_retrying_network, retry.seconds)
                            else -> stringResource(DesignR.string.onboarding_plex_waiting)
                        }
                    )
                    if (code != null) {
                        Meta(
                            stringResource(DesignR.string.onboarding_plex_valid_for, formatMinSec(code.remainingSeconds)),
                            Modifier.padding(top = 6.dp)
                        )
                    }
                    ButtonRow {
                        CinemaPillButton(
                            label = stringResource(DesignR.string.onboarding_plex_cancel),
                            onClick = viewModel::cancelPin,
                            modifier = Modifier.focusRequester(focus)
                        )
                    }
                },
                right = { CodeCard(code) }
            )
        }
        is PlexPhase.Searching, is PlexPhase.Connecting -> OnboardingScaffold(
            stepIndex = stepIndex,
            left = {
                Headline(stringResource(if (reconnect) DesignR.string.onboarding_plex_reconnect_title else DesignR.string.onboarding_plex_title))
                FocusAnchor(focus)
            },
            right = {
                val name = (p as? PlexPhase.Searching)?.username ?: session.username
                AccountCard(name) {
                    StatusLine(
                        CinemaColors.ProcessingAmber,
                        when (p) {
                            is PlexPhase.Connecting -> stringResource(DesignR.string.onboarding_plex_connecting_server, p.serverName)
                            else -> name?.let { stringResource(DesignR.string.onboarding_plex_authorized, it) }
                                ?: stringResource(DesignR.string.onboarding_plex_authorized_anon)
                        },
                        Modifier
                    )
                }
            }
        )
        is PlexPhase.Choose -> OnboardingScaffold(
            stepIndex = stepIndex,
            left = {
                Headline(stringResource(DesignR.string.onboarding_plex_choose_title))
                Body(stringResource(DesignR.string.onboarding_plex_choose_body))
            },
            right = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    p.servers.take(4).forEachIndexed { i, server ->
                        ServerRow(server, if (i == 0) Modifier.focusRequester(focus) else Modifier) { viewModel.selectServer(server) }
                    }
                }
            }
        )
        PlexPhase.Connected -> OnboardingScaffold(
            stepIndex = stepIndex,
            left = {
                Headline(stringResource(DesignR.string.onboarding_plex_connected_title))
                ButtonRow {
                    CinemaPillButton(
                        label = stringResource(DesignR.string.onboarding_continue),
                        onClick = viewModel::confirmPlex,
                        primary = true,
                        modifier = Modifier.focusRequester(focus)
                    )
                    CinemaPillButton(label = stringResource(DesignR.string.onboarding_plex_other_account), onClick = viewModel::useOtherAccount)
                }
            },
            right = {
                AccountCard(session.username) {
                    StatusLine(CinemaColors.AvailableGreen, session.activeServer?.serverName.orEmpty(), Modifier)
                    val count = session.libraries.size
                    Meta(
                        if (count == 1) stringResource(DesignR.string.onboarding_plex_connected_libraries_one)
                        else stringResource(DesignR.string.onboarding_plex_connected_libraries, count),
                        Modifier.padding(start = 16.dp, top = 4.dp)
                    )
                }
            }
        )
        PlexPhase.Expired -> PlexProblem(
            stepIndex, stringResource(DesignR.string.onboarding_plex_expired_title), stringResource(DesignR.string.onboarding_plex_expired_body), null,
            stringResource(DesignR.string.onboarding_plex_new_code), viewModel::requestPin,
            stringResource(DesignR.string.onboarding_back), viewModel::leavePlex, focus
        )
        PlexPhase.Cancelled -> PlexProblem(
            stepIndex, stringResource(DesignR.string.onboarding_plex_cancelled_title), stringResource(DesignR.string.onboarding_plex_cancelled_body), null,
            stringResource(DesignR.string.onboarding_plex_sign_in_again), viewModel::requestPin,
            stringResource(DesignR.string.onboarding_back), viewModel::leavePlex, focus
        )
        PlexPhase.Offline -> PlexProblem(
            stepIndex, stringResource(DesignR.string.onboarding_plex_offline_title), stringResource(DesignR.string.onboarding_plex_offline_body),
            stringResource(DesignR.string.onboarding_plex_offline_title),
            stringResource(DesignR.string.onboarding_retry), {
                if (session.authStatus == com.plexcinema.domain.model.PlexAuthStatus.CONNECTED) viewModel.searchAgain() else viewModel.requestPin()
            },
            stringResource(DesignR.string.onboarding_back), viewModel::leavePlex, focus
        )
        is PlexPhase.NoServer -> PlexProblem(
            stepIndex, stringResource(DesignR.string.onboarding_plex_no_server_title),
            p.username?.let { stringResource(DesignR.string.onboarding_plex_no_server_body, it) }
                ?: stringResource(DesignR.string.onboarding_plex_no_server_body_anon),
            null,
            stringResource(DesignR.string.onboarding_plex_search_again), { viewModel.searchAgain() },
            stringResource(DesignR.string.onboarding_plex_other_account), viewModel::useOtherAccount, focus
        )
        is PlexPhase.ServerDown -> PlexProblem(
            stepIndex, stringResource(DesignR.string.onboarding_plex_server_down_title, p.serverName),
            stringResource(DesignR.string.onboarding_plex_server_down_body),
            stringResource(DesignR.string.onboarding_plex_server_down_title, p.serverName),
            stringResource(DesignR.string.onboarding_retry), { viewModel.retryServer(p.serverName) },
            stringResource(if (p.canChoose) DesignR.string.onboarding_plex_other_server else DesignR.string.onboarding_plex_other_account),
            if (p.canChoose) viewModel::chooseOtherServer else viewModel::useOtherAccount,
            focus
        )
    }
}

@Composable
private fun PlexLinkBody() {
    val before = stringResource(DesignR.string.onboarding_plex_body_before)
    val after = stringResource(DesignR.string.onboarding_plex_body_after)
    Text(
        text = buildAnnotatedString {
            append(before)
            withStyle(SpanStyle(color = CinemaColors.TextPrimary, fontWeight = FontWeight.SemiBold)) { append("plex.tv/link") }
            append(after)
        },
        color = CinemaColors.TextSecondary,
        fontFamily = ManropeFontFamily,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        modifier = Modifier.padding(top = 12.dp).widthIn(max = 380.dp)
    )
}

@Composable
private fun PlexProblem(
    stepIndex: Int?,
    title: String,
    body: String,
    errorLine: String?,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String,
    onSecondary: () -> Unit,
    focus: FocusRequester
) {
    OnboardingScaffold(
        stepIndex = stepIndex,
        left = {
            Headline(title)
            Body(body)
            if (errorLine != null) StatusLine(CinemaColors.MissingCrimson, errorLine)
            ButtonRow {
                CinemaPillButton(label = primaryLabel, onClick = onPrimary, primary = true, modifier = Modifier.focusRequester(focus))
                CinemaPillButton(label = secondaryLabel, onClick = onSecondary)
            }
        },
        right = { CodeCard(code = null, dimmed = true) }
    )
}

/** The code card: four character cells, then the QR code for plex.tv/link; a ring shows the remaining time. */
@Composable
private fun CodeCard(code: PlexPhase.Code?, dimmed: Boolean = false) {
    Card(alpha = if (dimmed) 0.4f else 1f) {
        Box(Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val chars = code?.pin?.code?.uppercase()?.padEnd(4)?.take(4)
                repeat(4) { i ->
                    Box(
                        Modifier.size(64.dp, 80.dp).clip(RoundedCornerShape(12.dp)).background(CinemaColors.SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        if (chars != null && !dimmed) {
                            Text(
                                chars[i].toString(),
                                color = CinemaColors.TextPrimary,
                                fontFamily = ManropeFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 44.sp
                            )
                        }
                    }
                }
            }
        }
        Box(Modifier.padding(vertical = 22.dp).fillMaxWidth().height(1.dp).background(Hairline))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            if (code != null && !dimmed) {
                QrCodeBox(content = code.pin.linkUrl, size = 104.dp)
            } else {
                Box(Modifier.size(104.dp).clip(RoundedCornerShape(12.dp)).background(CinemaColors.SurfaceElevated))
            }
            Column {
                Text(
                    stringResource(DesignR.string.onboarding_plex_qr_title),
                    color = CinemaColors.TextPrimary,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                Meta(stringResource(DesignR.string.onboarding_plex_qr_caption), Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun AccountCard(username: String?, lines: @Composable ColumnScope.() -> Unit) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PlexUserAvatar(
                thumbUrl = null,
                initials = username?.take(1)?.uppercase().orEmpty(),
                contentDescription = null,
                size = 40.dp
            )
            Text(
                username.orEmpty(),
                color = CinemaColors.TextPrimary,
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(Modifier.padding(vertical = 22.dp).fillMaxWidth().height(1.dp).background(Hairline))
        lines()
    }
}

@Composable
private fun ServerRow(server: PlexServerInfo, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val local = server.connections.any { it.local && !it.relay }
    val meta = buildString {
        append(stringResource(if (server.owned) DesignR.string.onboarding_plex_server_owned else DesignR.string.onboarding_plex_server_shared))
        if (local) append(" · ").append(stringResource(DesignR.string.onboarding_plex_server_local))
    }
    SelectableRow(focused, modifier.tvLongPressAction(onClick = onClick, onFocusStateChanged = { focused = it })) {
        Column {
            Text(server.name, color = rowInk(focused), fontFamily = ManropeFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(meta, color = rowInk(focused).copy(alpha = 0.7f), fontFamily = ManropeFontFamily, fontSize = 13.sp)
        }
    }
}

@Composable
private fun rowInk(focused: Boolean): Color = if (focused) CinemaColors.OnAccent else CinemaColors.TextPrimary

/** A 56 dp row in the Deck style: surface at rest, accent fill and focus ring in focus. */
@Composable
private fun SelectableRow(focused: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .focusRing(visible = focused, color = CinemaColors.FocusRing, shape = shape)
            .clip(shape)
            .background(if (focused) com.plexcinema.core.designsystem.components.DeckButtonColors.Focused else CinemaColors.SurfaceDark)
            .border(1.dp, if (focused) Color.Transparent else Hairline, shape)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.CenterStart
    ) { content() }
}

// ---------------------------------------------------------------- 3 · Seerr

@Composable
private fun SeerrStepScreen(viewModel: OnboardingViewModel) {
    val enabled by viewModel.seerrEnabled.collectAsState()
    val phase by viewModel.seerr.collectAsState()
    val connection by viewModel.seerrConnection.collectAsState()
    var scheme by rememberSaveable(connection.endpoint) { mutableStateOf(splitScheme(connection.endpoint).first) }
    var host by rememberSaveable(connection.endpoint) { mutableStateOf(splitScheme(connection.endpoint).second) }
    val address = joinScheme(scheme, host)
    val focus = remember { FocusRequester() }
    val toggleFocus = remember { FocusRequester() }
    StartFocus(phase::class, focus)
    val busy = phase is SeerrPhase.Connecting || phase is SeerrPhase.Connected
    val error = (phase as? SeerrPhase.Error)?.kind

    OnboardingScaffold(
        stepIndex = 1,
        // Three rows plus buttons: with the default margins the button is squeezed to a line.
        top = 68.dp,
        bottom = 16.dp,
        left = {
            if (error == null) {
                Headline(stringResource(DesignR.string.onboarding_seerr_title))
                Body(stringResource(DesignR.string.onboarding_seerr_body))
            } else {
                Headline(stringResource(seerrErrorTitle(error)))
                Body(stringResource(seerrErrorBody(error)))
            }
            SeerrToggleRow(enabled, Modifier.padding(top = 24.dp).focusRequester(toggleFocus)) {
                if (!busy) viewModel.toggleSeerr()
            }
            if (enabled) {
                SchemeRow(
                    scheme = scheme,
                    onSelect = { scheme = it; viewModel.clearSeerrError() },
                    modifier = Modifier.padding(top = 8.dp)
                )
                SeerrAddressField(
                    value = host,
                    onValueChange = { host = it; viewModel.clearSeerrError() },
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            // A status line takes the hint's place, so no state is taller than the idle one.
            if (phase == SeerrPhase.Idle) Meta(
                stringResource(if (enabled) DesignR.string.onboarding_seerr_hint_on else DesignR.string.onboarding_seerr_hint_off),
                Modifier.padding(top = 8.dp, start = 4.dp)
            )
            when (val p = phase) {
                SeerrPhase.Connecting -> StatusLine(CinemaColors.ProcessingAmber, stringResource(DesignR.string.onboarding_seerr_connecting))
                is SeerrPhase.Connected -> StatusLine(
                    CinemaColors.AvailableGreen,
                    p.username?.let { stringResource(DesignR.string.onboarding_seerr_connected, it) }
                        ?: stringResource(DesignR.string.onboarding_seerr_connected_anon)
                )
                is SeerrPhase.Error -> StatusLine(CinemaColors.MissingCrimson, stringResource(seerrErrorTitle(p.kind)))
                SeerrPhase.Idle -> Unit
            }
            ButtonRow {
                when {
                    !enabled -> CinemaPillButton(
                        label = stringResource(DesignR.string.onboarding_continue),
                        onClick = { viewModel.continueSeerr(address) },
                        primary = true,
                        modifier = Modifier.focusRequester(focus)
                    )
                    error != null -> {
                        CinemaPillButton(
                            label = stringResource(DesignR.string.onboarding_retry),
                            onClick = { viewModel.continueSeerr(address) },
                            primary = true,
                            modifier = Modifier.focusRequester(focus)
                        )
                        CinemaPillButton(label = stringResource(DesignR.string.onboarding_seerr_skip), onClick = viewModel::skipSeerr)
                    }
                    else -> CinemaPillButton(
                        label = stringResource(
                            if (connection.status == com.plexcinema.domain.model.SeerrConnectionStatus.CONNECTED && address == connection.endpoint)
                                DesignR.string.onboarding_continue else DesignR.string.onboarding_seerr_connect
                        ),
                        onClick = { viewModel.continueSeerr(address) },
                        primary = true,
                        enabled = !busy,
                        modifier = Modifier.focusRequester(focus)
                    )
                }
            }
        },
        right = { SeerrIllustration(dimmed = !enabled) }
    )
}

private fun seerrErrorTitle(kind: SeerrSetupError): Int = when (kind) {
    SeerrSetupError.UNREACHABLE -> DesignR.string.onboarding_seerr_unreachable_title
    SeerrSetupError.FAILED -> DesignR.string.onboarding_seerr_failed_title
    SeerrSetupError.NO_ACCESS -> DesignR.string.onboarding_seerr_no_access_title
    SeerrSetupError.NOT_CONFIGURED -> DesignR.string.onboarding_seerr_not_configured_title
    SeerrSetupError.INVALID_URL -> DesignR.string.onboarding_seerr_invalid_url_title
}

private fun seerrErrorBody(kind: SeerrSetupError): Int = when (kind) {
    SeerrSetupError.UNREACHABLE -> DesignR.string.onboarding_seerr_unreachable_body
    SeerrSetupError.FAILED -> DesignR.string.onboarding_seerr_failed_body
    SeerrSetupError.NO_ACCESS -> DesignR.string.onboarding_seerr_no_access_body
    SeerrSetupError.NOT_CONFIGURED -> DesignR.string.onboarding_seerr_not_configured_body
    SeerrSetupError.INVALID_URL -> DesignR.string.onboarding_seerr_invalid_url_body
}

@Composable
private fun SeerrToggleRow(on: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    SelectableRow(focused, modifier.tvLongPressAction(onClick = onToggle, onFocusStateChanged = { focused = it })) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(DesignR.string.onboarding_seerr_toggle),
                color = rowInk(focused),
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                stringResource(if (on) DesignR.string.onboarding_seerr_on else DesignR.string.onboarding_seerr_off),
                color = rowInk(focused),
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                modifier = Modifier.padding(end = 10.dp)
            )
            Box(
                Modifier.size(36.dp, 20.dp).clip(CircleShape).background(if (on) CinemaColors.AvailableGreen else Color(0xFF52525B)),
                contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
            ) {
                Box(Modifier.padding(2.dp).size(16.dp).clip(CircleShape).background(Color.White))
            }
        }
    }
}

/** Seerr address as a row like the toggle above it: label left, address right; OK types, BACK ends. */
@Composable
private fun SeerrAddressField(value: String, onValueChange: (String) -> Unit, modifier: Modifier) {
    var editing by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val valueInk = if (focused) CinemaColors.OnAccent else CinemaColors.TextSecondary
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        readOnly = !editing,
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(
            color = valueInk,
            fontFamily = ManropeFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        ),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(if (editing) CinemaColors.OnAccent else Color.Transparent),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused && editing) {
                    editing = false
                    keyboard?.hide()
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter -> if (!editing) {
                        editing = true
                        keyboard?.show()
                        true
                    } else false
                    Key.Back, Key.Escape -> if (editing) {
                        editing = false
                        keyboard?.hide()
                        true
                    } else false
                    else -> false
                }
            },
        decorationBox = { field ->
            SelectableRow(focused, Modifier) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        stringResource(DesignR.string.onboarding_seerr_url),
                        color = rowInk(focused),
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1
                    )
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        if (value.isEmpty()) {
                            Text(
                                "seerr.example.com",
                                color = valueInk.copy(alpha = 0.55f),
                                fontFamily = ManropeFontFamily,
                                fontSize = 15.sp,
                                maxLines = 1
                            )
                        }
                        field()
                    }
                }
            }
        }
    )
}

/** Protocol menu row: „Protokoll  https://“; OK opens both choices below it, picking one closes them. */
@Composable
private fun SchemeRow(scheme: UrlScheme, onSelect: (UrlScheme) -> Unit, modifier: Modifier) {
    var expanded by remember { mutableStateOf(false) }
    var wasExpanded by remember { mutableStateOf(false) }
    val rowFocus = remember { FocusRequester() }
    val optionFocus = remember { FocusRequester() }
    LaunchedEffect(expanded) {
        if (expanded) {
            wasExpanded = true
            requestFocusSafely(optionFocus)
        } else if (wasExpanded) {
            requestFocusSafely(rowFocus)
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        var focused by remember { mutableStateOf(false) }
        SelectableRow(
            focused,
            Modifier.focusRequester(rowFocus).tvLongPressAction(onClick = { expanded = !expanded }, onFocusStateChanged = { focused = it })
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(DesignR.string.settings_url_scheme),
                    color = rowInk(focused),
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    scheme.prefix,
                    color = if (focused) CinemaColors.OnAccent else CinemaColors.TextSecondary,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp
                )
            }
        }
        if (expanded) {
            UrlScheme.entries.forEach { option ->
                var optionFocused by remember { mutableStateOf(false) }
                SelectableRow(
                    optionFocused,
                    Modifier
                        .padding(start = 24.dp)
                        .then(if (option == scheme) Modifier.focusRequester(optionFocus) else Modifier)
                        .tvLongPressAction(
                            onClick = { onSelect(option); expanded = false },
                            onFocusStateChanged = { optionFocused = it }
                        )
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            option.prefix,
                            color = rowInk(optionFocused),
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            modifier = Modifier.weight(1f)
                        )
                        if (option == scheme) Text("✓", color = rowInk(optionFocused), fontSize = 15.sp)
                    }
                }
            }
        }
    }
}

/** The request path drawn with the app's own status badges (icon-only, coloured), each named once beside it. */
@Composable
private fun SeerrIllustration(dimmed: Boolean) {
    val alpha by animateFloatAsState(if (dimmed) 0.3f else 1f, tween(180), label = "seerrIllustration")
    Row(
        Modifier.graphicsLayer { this.alpha = alpha },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        Box(
            Modifier
                .size(120.dp, 180.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.linearGradient(listOf(CinemaColors.SurfaceElevated, CinemaColors.SurfaceDark)))
                .border(1.dp, Hairline, RoundedCornerShape(10.dp))
        ) {
            RequestsStatusBadge(
                kind = RequestsStatusKind.REQUESTABLE,
                size = RequestsBadgeSize.M,
                modifier = Modifier.align(Alignment.TopEnd).padding(RequestsBadgeSize.M.insetDp.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            listOf(RequestsStatusKind.REQUESTABLE, RequestsStatusKind.REQUESTED, RequestsStatusKind.AVAILABLE).forEach { kind ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RequestsStatusBadge(kind = kind, size = RequestsBadgeSize.M)
                    Meta(stringResource(requestsStatusLabelRes(kind)))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 4 · Done

@Composable
private fun DoneScreen(viewModel: OnboardingViewModel) {
    val posters by viewModel.posters.collectAsState()
    val session by viewModel.plexSession.collectAsState()
    val seerrOn by viewModel.seerrEnabled.collectAsState()
    val connection by viewModel.seerrConnection.collectAsState()
    LaunchedEffect(Unit) { viewModel.loadPosters() }
    val focus = remember { FocusRequester() }
    StartFocus(Unit, focus)

    OnboardingScaffold(
        stepIndex = 2,
        background = { if (posters.isNotEmpty()) PosterWall(posters) },
        left = {
            Headline(stringResource(DesignR.string.onboarding_done_title), size = 44.sp)
            Body(stringResource(DesignR.string.onboarding_done_body))
            session.activeServer?.serverName?.let {
                StatusLine(CinemaColors.AvailableGreen, stringResource(DesignR.string.onboarding_done_plex, it))
            }
            if (seerrOn && connection.status == com.plexcinema.domain.model.SeerrConnectionStatus.CONNECTED) {
                StatusLine(
                    CinemaColors.AvailableGreen,
                    connection.username?.let { stringResource(DesignR.string.onboarding_done_seerr_on, it) }
                        ?: stringResource(DesignR.string.onboarding_done_seerr_on_anon),
                    Modifier.padding(top = 8.dp)
                )
            } else if (!seerrOn) {
                StatusLine(Muted, stringResource(DesignR.string.onboarding_done_seerr_off), Modifier.padding(top = 8.dp))
            }
            ButtonRow {
                CinemaPillButton(
                    label = stringResource(DesignR.string.onboarding_done_start),
                    onClick = viewModel::finish,
                    primary = true,
                    modifier = Modifier.focusRequester(focus)
                )
            }
        }
    )
}

/** The user's own newest posters as a tilted, dimmed wall behind „Alles bereit“; no placeholders. */
@Composable
private fun BoxScope.PosterWall(items: List<com.plexcinema.domain.model.MediaItem>) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val alpha by animateFloatAsState(if (shown) 0.22f else 0f, tween(400), label = "posterWall")
    Column(
        Modifier
            .align(Alignment.CenterEnd)
            .padding(end = 0.dp)
            .graphicsLayer { this.alpha = alpha; rotationZ = -6f },
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items.chunked(9).take(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { item ->
                    CinemaArtworkImage(
                        url = item.posterUrl,
                        fallbackKey = item.posterKey,
                        isBackdrop = false,
                        contentDescription = null,
                        accentColorHex = item.accentColorHex,
                        modifier = Modifier.size(88.dp, 132.dp).clip(RoundedCornerShape(8.dp))
                    )
                }
            }
        }
    }
    Box(
        Modifier.fillMaxSize().background(
            Brush.horizontalGradient(
                0f to CinemaColors.Obsidian.copy(alpha = 0.55f), 0.3f to CinemaColors.Obsidian.copy(alpha = 0.45f), 0.65f to Color.Transparent
            )
        )
    )
}

private fun formatMinSec(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60)
