package com.plexcinema.features.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.CinemaStatusIndicator
import com.plexcinema.core.designsystem.components.PlexUserAvatar
import com.plexcinema.core.designsystem.components.PlexflixWordmarkLogo
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.model.PlexHomeSessionSnapshot
import com.plexcinema.domain.model.PlexHomeSessionStatus
import com.plexcinema.domain.model.PlexHomeUser
import com.plexcinema.domain.model.ProfileScreenMode
import com.plexcinema.domain.model.profileScreenMode

/** The wordmark sits this much lower than the 40 dp screen padding (M5 AP4, section 3). */
internal val ProfileScreenLogoOffset = 28.dp

/**
 * Integriertes Benutzer-Untermenü innerhalb der schmalen Apple-tvOS-Sidebar.
 * Bietet: Profil-Header (Avatar + Name), Benutzer wechseln, Auto-Login (Checkbox) & Abmelden.
 */
@Composable
fun PlexHomeProfileMenuContent(
    homeSession: PlexHomeSessionSnapshot,
    onBack: () -> Unit,
    onSwitchUser: () -> Unit,
    onToggleAutoLogin: (Boolean) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val firstActionFocus = remember { FocusRequester() }
    val activeUser = homeSession.activeUser
    val autoLoginEnabled = homeSession.isAutoLoginEnabledForActiveUser

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { firstActionFocus.requestFocus() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ProfileMenuBackButton(onBack = onBack)

        if (activeUser != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PlexUserAvatar(
                    thumbUrl = activeUser.thumbUrl,
                    initials = activeUser.initials,
                    contentDescription = activeUser.displayName,
                    size = 64.dp,
                    fontSize = 22.sp
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = activeUser.displayName,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val roleLabel = when {
                        activeUser.isAdmin -> stringResource(DesignR.string.home_user_role_admin)
                        activeUser.isGuest -> stringResource(DesignR.string.home_user_role_guest)
                        activeUser.isRestricted -> stringResource(DesignR.string.home_user_role_managed)
                        else -> ""
                    }
                    if (roleLabel.isNotBlank()) {
                        Text(
                            text = roleLabel,
                            color = Color.White.copy(alpha = 0.48f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        AppleSettingsGroup {
            AppleSettingsNavRow(
                title = stringResource(DesignR.string.home_user_switch),
                icon = Icons.Rounded.SwitchAccount,
                modifier = Modifier.focusRequester(firstActionFocus),
                onClick = onSwitchUser
            )
            AppleSettingsDivider(startIndent = true)
            AppleSettingsCheckboxRow(
                title = stringResource(DesignR.string.home_user_auto_login),
                checked = autoLoginEnabled,
                enabled = activeUser != null,
                onToggle = { onToggleAutoLogin(!autoLoginEnabled) }
            )
            AppleSettingsDivider()
            AppleSettingsActionRow(
                title = stringResource(DesignR.string.home_user_sign_out),
                destructive = true,
                onClick = onSignOut
            )
        }
    }
}

@Composable
private fun ProfileMenuBackButton(onBack: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .clip(shape)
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
}

/**
 * Vollbild-Benutzer-Auswahlbildschirm im Velvet-Gallery-/Apple-tvOS-Stil.
 * Unterstützt D-Pad-Auswahl, PIN-geschützte Plex-Home-Profile, Fehler-Retry und optionales Abbrechen.
 */
@Composable
fun PlexProfileSelectionScreen(
    homeSession: PlexHomeSessionSnapshot,
    allowCancel: Boolean = false,
    onSelectUser: (PlexHomeUser, String?) -> Unit,
    onRetryLoad: () -> Unit,
    onClearPinError: () -> Unit = {},
    onCancel: () -> Unit = {}
) {
    var pinTargetUser by remember { mutableStateOf<PlexHomeUser?>(null) }
    var enteredPin by remember { mutableStateOf("") }
    val firstProfileFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }

    // Wenn Anmeldung erfolgreich war, PIN-Overlay schließen
    LaunchedEffect(homeSession.status) {
        if (homeSession.status == PlexHomeSessionStatus.SIGNED_IN) {
            pinTargetUser = null
            enteredPin = ""
        }
    }

    // Bei PIN-Fehler Eingabe zurücksetzen, damit User sofort neu eingeben kann
    LaunchedEffect(homeSession.pinErrorMessage) {
        if (!homeSession.pinErrorMessage.isNullOrBlank()) {
            enteredPin = ""
        }
    }

    LaunchedEffect(homeSession.status, homeSession.users.size, pinTargetUser) {
        if (pinTargetUser == null) {
            withFrameNanos { }
            when (homeSession.status) {
                PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION -> {
                    if (homeSession.users.isNotEmpty()) {
                        runCatching { firstProfileFocus.requestFocus() }
                    }
                }
                PlexHomeSessionStatus.ERROR -> {
                    runCatching { retryFocus.requestFocus() }
                }
                else -> Unit
            }
        }
    }

    BackHandler(enabled = pinTargetUser != null || allowCancel) {
        if (pinTargetUser != null) {
            pinTargetUser = null
            enteredPin = ""
            onClearPinError()
        } else if (allowCancel) {
            onCancel()
        }
    }

    // Signing in shows the start loading screen (M5 AP4, section 3). Joe 2026-12-07: the same screen as the
    // loading that follows (gradient, logo, „Wird geladen“), so sign-in and loading read as one loading screen.
    val signingIn = homeSession.status.profileScreenMode() == ProfileScreenMode.SIGNING_IN
    if (signingIn) {
        com.plexcinema.core.designsystem.components.PlexflixLoadingScreen(
            text = stringResource(DesignR.string.start_loading)
        )
        return
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaColors.Obsidian)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 56.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(ProfileScreenLogoOffset))
            PlexflixWordmarkLogo(modifier = Modifier.height(20.dp))

            Spacer(modifier = Modifier.weight(0.7f))

            Text(
                text = stringResource(DesignR.string.home_user_select_title),
                color = Color.White,
                fontSize = 32.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.5).sp
            )

            Spacer(modifier = Modifier.height(40.dp))

            when (homeSession.status) {
                PlexHomeSessionStatus.LOADING_USERS -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(34.dp),
                            strokeWidth = 2.5.dp,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Text(
                            text = stringResource(DesignR.string.home_user_loading),
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 14.sp
                        )
                    }
                }

                PlexHomeSessionStatus.ERROR -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.widthIn(max = 460.dp)
                    ) {
                        Text(
                            text = stringResource(DesignR.string.home_user_load_error_title),
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        if (!homeSession.errorMessage.isNullOrBlank()) {
                            Text(
                                text = homeSession.errorMessage!!,
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        ProfilePillActionButton(
                            label = stringResource(DesignR.string.action_retry),
                            modifier = Modifier.focusRequester(retryFocus),
                            onClick = onRetryLoad
                        )
                    }
                }

                else -> {
                    if (homeSession.users.isEmpty()) {
                        ProfilePillActionButton(
                            label = stringResource(DesignR.string.action_retry),
                            modifier = Modifier.focusRequester(retryFocus),
                            onClick = onRetryLoad
                        )
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally)
                        ) {
                            itemsIndexed(homeSession.users, key = { _, u -> u.uuid }) { index, user ->
                                ProfileAvatarTile(
                                    user = user,
                                    isCurrent = homeSession.activeUser?.uuid == user.uuid,
                                    modifier = if (index == 0) Modifier.focusRequester(firstProfileFocus) else Modifier,
                                    onClick = {
                                        onClearPinError()
                                        if (user.isProtected) {
                                            enteredPin = ""
                                            pinTargetUser = user
                                        } else {
                                            onSelectUser(user, null)
                                        }
                                    }
                                )
                            }
                        }

                        if (!homeSession.errorMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(18.dp))
                            Text(
                                text = homeSession.errorMessage!!,
                                color = CinemaColors.MissingCrimson,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))
        }

        val target = pinTargetUser
        if (target != null) {
            PlexHomePinOverlay(
                user = target,
                enteredPin = enteredPin,
                errorMessage = homeSession.pinErrorMessage,
                isSubmitting = homeSession.status == PlexHomeSessionStatus.AUTHENTICATING,
                onDigit = { digit ->
                    if (enteredPin.length < 4 && homeSession.status != PlexHomeSessionStatus.AUTHENTICATING) {
                        onClearPinError()
                        val updated = enteredPin + digit
                        enteredPin = updated
                        if (updated.length == 4) {
                            onSelectUser(target, updated)
                        }
                    }
                },
                onBackspace = {
                    if (enteredPin.isNotEmpty()) {
                        enteredPin = enteredPin.dropLast(1)
                    }
                },
                onCancel = {
                    pinTargetUser = null
                    enteredPin = ""
                    onClearPinError()
                }
            )
        }
    }
}

@Composable
private fun ProfileAvatarTile(
    user: PlexHomeUser,
    isCurrent: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1.0f,
        animationSpec = tween(140),
        label = "profileScale"
    )

    Column(
        modifier = modifier
            .width(136.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(116.dp)
                .then(
                    if (focused) {
                        Modifier.shadow(16.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.45f), spotColor = Color.Black.copy(alpha = 0.65f))
                    } else {
                        Modifier
                    }
                )
                .clip(CircleShape)
                .then(
                    when {
                        focused -> Modifier.border(3.dp, CinemaColors.FocusRing, CircleShape)
                        isCurrent -> Modifier.border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                        else -> Modifier
                    }
                )
                .padding(if (focused) 4.dp else 2.dp),
            contentAlignment = Alignment.Center
        ) {
            PlexUserAvatar(
                thumbUrl = user.thumbUrl,
                initials = user.initials,
                contentDescription = user.displayName,
                size = 108.dp,
                fontSize = 34.sp
            )
            if (user.isProtected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(0xE614141A))
                        .border(0.8.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        Text(
            text = user.displayName,
            color = if (focused) Color.White else Color.White.copy(alpha = 0.72f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium, // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PlexHomePinOverlay(
    user: PlexHomeUser,
    enteredPin: String,
    errorMessage: String?,
    isSubmitting: Boolean,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onCancel: () -> Unit
) {
    val firstDigitFocus = remember { FocusRequester() }
    val panelShape = RoundedCornerShape(26.dp)

    LaunchedEffect(user.uuid) {
        withFrameNanos { }
        runCatching { firstDigitFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(320.dp)
                .shadow(24.dp, panelShape, ambientColor = Color.Black.copy(alpha = 0.55f), spotColor = Color.Black.copy(alpha = 0.75f))
                .clip(panelShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xEC27272E), Color(0xF41A1A20), Color(0xFA131318))
                    )
                )
                .border(0.6.dp, Color.White.copy(alpha = 0.14f), panelShape)
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PlexUserAvatar(
                thumbUrl = user.thumbUrl,
                initials = user.initials,
                contentDescription = user.displayName,
                size = 52.dp,
                fontSize = 18.sp
            )
            Text(
                text = stringResource(DesignR.string.home_user_pin_title, user.displayName),
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = stringResource(DesignR.string.home_user_pin_hint),
                color = Color.White.copy(alpha = 0.52f),
                fontSize = 12.sp
            )

            // 4 PIN-Punkte (niemals Klartext-Ziffern anzeigen)
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                repeat(4) { idx ->
                    val filled = idx < enteredPin.length
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(if (filled) Color.White else Color.Transparent)
                            .border(1.5.dp, Color.White.copy(alpha = if (filled) 1f else 0.35f), CircleShape)
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    color = CinemaColors.MissingCrimson,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            } else if (isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
            }

            // 3×4 TV-D-Pad Ziffernblock
            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9")
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEachIndexed { rIdx, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEachIndexed { cIdx, digit ->
                            PinPadKey(
                                label = digit,
                                modifier = if (rIdx == 0 && cIdx == 0) Modifier.focusRequester(firstDigitFocus) else Modifier,
                                onClick = { onDigit(digit) }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PinPadKey(
                        label = stringResource(DesignR.string.action_cancel),
                        smallText = true,
                        onClick = onCancel
                    )
                    PinPadKey(
                        label = "0",
                        onClick = { onDigit("0") }
                    )
                    PinPadIconKey(
                        contentDescription = stringResource(DesignR.string.home_user_pin_delete),
                        onClick = onBackspace
                    )
                }
            }
        }
    }
}

@Composable
private fun PinPadKey(
    label: String,
    smallText: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .size(width = 82.dp, height = 44.dp)
            .clip(shape)
            .background(if (focused) AppleFocusPillBg else Color.White.copy(alpha = 0.08f))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (focused) AppleFocusPillInk else Color.White.copy(alpha = 0.92f),
            fontSize = if (smallText) 11.5.sp else 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PinPadIconKey(
    contentDescription: String,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(width = 82.dp, height = 44.dp)
            .clip(shape)
            .background(if (focused) AppleFocusPillBg else Color.White.copy(alpha = 0.08f))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Backspace,
            contentDescription = contentDescription,
            tint = if (focused) AppleFocusPillInk else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ProfilePillActionButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (focused) AppleFocusPillBg else Color.White.copy(alpha = 0.12f))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (focused) AppleFocusPillInk else Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
