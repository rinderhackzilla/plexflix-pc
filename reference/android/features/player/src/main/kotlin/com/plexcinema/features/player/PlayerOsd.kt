package com.plexcinema.features.player

import com.plexcinema.core.designsystem.components.FocusRingDefaults
import com.plexcinema.core.designsystem.components.DeckButtonColors
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.CinemaArtworkImage
import com.plexcinema.core.designsystem.components.PlexTitleLogoOrText
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.ManropeFontFamily
import com.plexcinema.domain.model.AdjacentEpisodes
import com.plexcinema.playback.CountdownRing
import com.plexcinema.playback.JumpBoundary
import com.plexcinema.playback.JumpCapsuleState
import com.plexcinema.playback.NextEpisodeCountdownState
import com.plexcinema.playback.NextEpisodeLabels
import com.plexcinema.playback.PlayerTimeFormat
import kotlinx.coroutines.delay
import java.util.TimeZone

/*
 * PLAY-007 – Player-OSD 2.0 nach Designsystem Fassung 7.1, Abschnitt 13 (Raster 960 × 540 dp).
 * Neutrale Scrims. Fokus (TV OS Deck, 2026-12-07): weiße Fläche mit dunklem Inhalt plus Ring mit Luft in der
 * Theme-Fokusfarbe (`focusRing`, Default weiß); `crimsonBright` bleibt für den Fortschritt.
 * Play/Pause ist das einzige weiß gefüllte Element. Kein Amber, kein Grün, kein Glow.
 */

private val OsdScrim = Color(0xFF050507)
private val OsdInk = Color(0xFF0A0A0E)
private val OsdWhite = Color(0xFFFAFAFA)
private val OsdRestFill = Color.White.copy(alpha = 0.10f)
private val OsdInnerOutline = Color.White.copy(alpha = 0.16f)
private val OsdFocusEasing = tween<Float>(durationMillis = 150)

/** `text-secondary` (13.5 / H1): Metazeile, Restzeit, Status, Wert-Label. Ersetzt `TextMuted` im Player. */
internal val OsdTextSecondary = Color(0xFFC4C2CC)

/** Fokusziele des OSD; Rückkehr aus einem Panel geht auf die auslösende Einstellung (13.9). */
class PlayerOsdFocus(
    val playPause: FocusRequester = FocusRequester(),
    val timeline: FocusRequester = FocusRequester(),
    val subtitles: FocusRequester = FocusRequester(),
    val audio: FocusRequester = FocusRequester(),
    val quality: FocusRequester = FocusRequester()
) {
    fun forPanel(panel: TrackPanelType): FocusRequester = when (panel) {
        TrackPanelType.SUBTITLES -> subtitles
        TrackPanelType.AUDIO -> audio
        TrackPanelType.QUALITY -> quality
        TrackPanelType.NONE -> playPause
    }
}

/** Kontur `focus` mit Abstand außerhalb der Fläche, ohne das Layout zu verschieben. */
private fun Modifier.osdFocusRing(visible: Boolean, color: Color, shape: Shape, width: Dp = 2.dp, gap: Dp = 2.dp): Modifier =
    drawWithContent {
        drawContent()
        if (visible) {
            val stroke = width.toPx()
            val inset = gap.toPx() + stroke / 2f
            val outline = shape.createOutline(
                Size(size.width + inset * 2f, size.height + inset * 2f),
                layoutDirection,
                this
            )
            translate(-inset, -inset) {
                drawOutline(outline, color, style = Stroke(stroke))
            }
        }
    }

/**
 * Gemeinsame Fokussprache (§6 / 13.5): Ruhe Weiß 10 % mit Innenkontur; Fokus weiße Fläche (DeckButtonColors),
 * Ring `focusRing` 2 dp mit 3 dp Luft, Skalierung 1,06, alles in 150 ms.
 */
@Composable
private fun OsdSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    restColor: Color = OsdRestFill,
    innerOutline: Boolean = true,
    ringWidth: Dp = 2.dp,
    contentDescription: String? = null,
    onFocus: (Boolean) -> Unit = {},
    scaleOrigin: TransformOrigin = TransformOrigin.Center,
    onClick: () -> Unit,
    content: @Composable (focused: Boolean) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, OsdFocusEasing, label = "osdScale")
    val fill by animateColorAsState(if (focused) DeckButtonColors.Focused else restColor, tween(150), label = "osdFill")
    val ringColor = CinemaColors.FocusRing
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = scaleOrigin
            }
            .osdFocusRing(focused, ringColor, shape, width = ringWidth, gap = FocusRingDefaults.Gap)
            .onFocusChanged {
                focused = it.isFocused
                onFocus(it.isFocused)
            }
            .clip(shape)
            .background(fill)
            .then(if (innerOutline && !focused) Modifier.border(0.75.dp, OsdInnerOutline, shape) else Modifier)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content(focused)
    }
}

@Composable
private fun OsdCircleButton(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    onFocus: (Boolean) -> Unit = {},
    scaleOrigin: TransformOrigin = TransformOrigin.Center,
    onClick: () -> Unit
) {
    OsdSurface(
        shape = CircleShape,
        modifier = modifier.size(size),
        contentDescription = contentDescription,
        onFocus = onFocus,
        scaleOrigin = scaleOrigin,
        onClick = onClick
    ) { isFocused ->
        Icon(icon, contentDescription = null, tint = if (isFocused) DeckButtonColors.OnFocused else CinemaColors.TextPrimary, modifier = Modifier.size(iconSize))
    }
}

/**
 * Play/Pause: 56 dp weiß, Icon `#0A0A0E`. Puffern (13.5 / M4): eigener drehender Bogen, 3 dp, 90°,
 * `#FAFAFA` 80 %, Innenkante bei Radius 34 dp (6 dp außerhalb des Buttons), unabhängig von der Fokuskontur.
 * Er skaliert mit dem Fokus (1,06) und dreht nur über `rotationZ` im Grafiklayer, also ohne Neuzusammensetzung.
 */
@Composable
private fun OsdPlayPauseButton(
    isPlaying: Boolean,
    isBuffering: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val label = stringResource(if (isPlaying) DesignR.string.player_pause else DesignR.string.action_resume)
    var focused by remember { mutableStateOf(false) }
    Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
        BufferingArc(visible = isBuffering, focused = focused)
        OsdSurface(
            shape = CircleShape,
            modifier = modifier.size(56.dp),
            restColor = OsdWhite,
            innerOutline = false,
            contentDescription = label,
            onFocus = { focused = it },
            onClick = onClick
        ) { isFocused ->
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = OsdInk,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

/** Puffer-Bogen (13.5 / 13.11): 1000 ms pro Umdrehung linear, Ein- und Ausblenden 150 ms über Opacity. */
@Composable
private fun BufferingArc(visible: Boolean, focused: Boolean) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(150), label = "bufferArcAlpha")
    if (!visible && alpha == 0f) return
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, OsdFocusEasing, label = "bufferArcScale")
    val rotation = rememberInfiniteTransition(label = "bufferArc").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1_000, easing = LinearEasing), RepeatMode.Restart),
        label = "bufferArcRotation"
    )
    // Außendurchmesser 2 × (34 + 3) = 74 dp; ragt über die 56-dp-Box hinaus, ohne das Layout zu verändern.
    Canvas(
        modifier = Modifier
            .requiredSize(74.dp)
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
                rotationZ = rotation.value
            }
    ) {
        val stroke = 3.dp.toPx()
        val inset = stroke / 2f
        drawArc(
            color = OsdWhite.copy(alpha = 0.80f),
            startAngle = -90f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(stroke, cap = StrokeCap.Round)
        )
    }
}

/**
 * Einstellung (13.5 / M1): fester 40-dp-Kreis mit 20-dp-Icon; im Fokus wird nur der Kreis `crimson`.
 * Keine Breitenänderung; PLAY-008: kein Wert-Label mehr neben der Gruppe.
 */
@Composable
private fun OsdSettingButton(
    icon: ImageVector,
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
    onFocus: (Boolean) -> Unit,
    scaleOrigin: TransformOrigin = TransformOrigin.Center,
    onClick: () -> Unit
) {
    OsdCircleButton(
        icon = icon,
        contentDescription = listOfNotNull(label, value?.takeIf { it.isNotBlank() }).joinToString(" · "),
        modifier = modifier,
        size = 40.dp,
        iconSize = 20.dp,
        onFocus = onFocus,
        scaleOrigin = scaleOrigin,
        onClick = onClick
    )
}

/** Overlay-Aktion (Intro/Abspann überspringen) und Pillen-Buttons des Endoverlays. */
@Composable
internal fun OsdPillButton(
    label: String,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    leadingIcon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = null,
    scaleOrigin: TransformOrigin = TransformOrigin.Center,
    onClick: () -> Unit
) {
    OsdSurface(shape = CircleShape, modifier = modifier.height(height), scaleOrigin = scaleOrigin, onClick = onClick) { isFocused ->
        val ink = if (isFocused) DeckButtonColors.OnFocused else CinemaColors.TextPrimary
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                leading != null -> androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides ink) { leading() }
                leadingIcon != null -> Icon(leadingIcon, null, tint = ink, modifier = Modifier.size(20.dp))
            }
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = ManropeFontFamily,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ink
                ),
                maxLines = 1
            )
        }
    }
}

/**
 * Overlay-Aktion rechts über der Timeline (13.4: rechts 48, oben 320). Joe 2026-12-07: keine Pille mehr –
 * schmaler Button mit 6-dp-Ecken, neutral: ruhend dunkel mit feiner heller Kontur, im Fokus weiß mit dunkler
 * Schrift (kein Crimson), damit klar ist, dass OK auslöst.
 */
@Composable
internal fun OsdOverlayAction(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(6.dp)
    val scale by animateFloatAsState(if (focused) 1.03f else 1f, OsdFocusEasing, label = "skipScale")
    val fill by animateColorAsState(if (focused) OsdWhite else Color.Black.copy(alpha = 0.55f), tween(150), label = "skipFill")
    val content by animateColorAsState(if (focused) OsdInk else OsdWhite, tween(150), label = "skipContent")
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(1f, 0.5f)
            }
            .onFocusChanged { focused = it.isFocused }
            .height(36.dp)
            .clip(shape)
            .background(fill)
            .then(if (focused) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = 0.30f), shape))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(start = 12.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Rounded.FastForward, null, tint = content, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            style = TextStyle(
                fontFamily = ManropeFontFamily,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                color = content,
                letterSpacing = 0.2.sp
            ),
            maxLines = 1
        )
    }
}

private val TimeStyle: TextStyle
    @Composable get() = TextStyle(
        fontFamily = ManropeFontFamily,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = CinemaColors.TextPrimary,
        fontFeatureSettings = "tnum"
    )

/**
 * Timeline (13.5): Spur Weiß 24 %, Puffer Weiß 30 %, Fortschritt `focus`. Im Fokus Spur 8 dp,
 * Griff 18 dp weiß mit 3-dp-Kontur `focus` und Zeitblase. Beim Spulen bleibt der Fortschritt an der
 * echten Position, Griff und Blase zeigen das Ziel (p4).
 */
@Composable
private fun OsdTimeline(
    positionMs: Long,
    targetMs: Long?,
    bufferedMs: Long,
    durationMs: Long,
    chapterStartsMs: List<Long> = emptyList(),
    focusRequester: FocusRequester,
    upTarget: FocusRequester?,
    downTarget: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val nowMs by produceState(System.currentTimeMillis()) {
        // E-P-8: Endzeit minütlich aktuell, auch während der Pause
        while (true) {
            delay(15_000L)
            value = System.currentTimeMillis()
        }
    }
    val hasDuration = durationMs > 0L
    fun frac(ms: Long) = if (hasDuration) (ms.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val trackHeight = if (focused) 8.dp else 4.dp
    val focusColor = CinemaColors.CrimsonBright

    Column(
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .focusProperties {
                up = upTarget ?: focusRequester
                down = downTarget
            }
            .onFocusChanged {
                focused = it.isFocused
                onFocusChanged(it.isFocused)
            }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.DirectionLeft -> { onSeekBack(); true }
                    Key.DirectionRight -> { onSeekForward(); true }
                    Key.DirectionCenter, Key.Enter -> { onTogglePlayPause(); true }
                    else -> false
                }
            }
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            val trackWidth = maxWidth
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    // PLAY-008: Kapitelgrenzen als feine Lücken in der Spur (Spur, Puffer und Fortschritt).
                    .then(
                        if (hasDuration && chapterStartsMs.isNotEmpty()) {
                            Modifier
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    val gap = 3.dp.toPx()
                                    chapterStartsMs.forEach { start ->
                                        if (start <= 0L || start >= durationMs) return@forEach
                                        val x = size.width * frac(start)
                                        drawRect(
                                            color = Color.Black,
                                            topLeft = Offset(x - gap / 2f, 0f),
                                            size = Size(gap, size.height),
                                            blendMode = BlendMode.Clear
                                        )
                                    }
                                }
                        } else {
                            Modifier
                        }
                    )
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.24f))
            ) {
                if (hasDuration) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            // Vorausgeladener Bereich (ExoPlayer bufferedPosition), deutlich heller als die leere Spur
                            .fillMaxWidth(frac(maxOf(bufferedMs, positionMs)))
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.55f))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(frac(positionMs))
                            .clip(CircleShape)
                            .background(focusColor)
                    )
                }
            }
            if (focused && hasDuration) {
                val thumbMs = targetMs ?: positionMs
                val x = trackWidth * frac(thumbMs)
                Box(
                    modifier = Modifier
                        .offset(x = x - 9.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(3.dp, focusColor, CircleShape)
                )
                Box(
                    modifier = Modifier
                        .offset(x = (x - 32.dp).coerceIn(0.dp, trackWidth - 64.dp), y = (-32).dp)
                        .width(64.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(OsdInk.copy(alpha = 0.86f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(PlayerTimeFormat.clock(thumbMs), style = TimeStyle, maxLines = 1)
                }
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(PlayerTimeFormat.clock(positionMs), style = TimeStyle)
            val status = when {
                targetMs != null -> stringResource(DesignR.string.player_scrubbing)
                else -> null
            }
            if (status != null) {
                Text(
                    text = status,
                    style = TimeStyle.copy(fontWeight = FontWeight.Medium, color = OsdTextSecondary),
                    maxLines = 1,
                    modifier = Modifier.padding(start = 10.dp)
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (hasDuration) {
                val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
                val endsAt = PlayerTimeFormat.endTime(nowMs, remainingMs, TimeZone.getDefault().getOffset(nowMs).toLong())
                val endsAtLabel = stringResource(DesignR.string.player_ends_at)
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = OsdTextSecondary, fontWeight = FontWeight.Medium)) {
                            append("${PlayerTimeFormat.remaining(remainingMs)}  ·  $endsAtLabel ")
                        }
                        append(endsAt)
                    },
                    style = TimeStyle,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Oberer Teil des OSD (13.4): Scrim und Identität oben links. [logoOnly]: Pause bei geschlossenem OSD – nur das Logo
 * bleibt stehen, Titel und Metazeile blenden aus.
 */
@Composable
internal fun PlayerOsdTop(state: PlexPlayerUiState, logoOnly: Boolean) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Scrim oben: ein Kreis um das Logo (Mitte ≈ 180/72 dp), der Rest des Bildes bleibt frei.
        Box(
            modifier = Modifier
                .size(width = 460.dp, height = 352.dp)
                .drawBehind {
                    drawRect(
                        brush = Brush.radialGradient(
                            0f to OsdScrim.copy(alpha = 0.62f),
                            0.45f to OsdScrim.copy(alpha = 0.38f),
                            0.75f to OsdScrim.copy(alpha = 0.12f),
                            1f to Color.Transparent,
                            center = Offset(180.dp.toPx(), 72.dp.toPx()),
                            radius = 280.dp.toPx()
                        )
                    )
                }
        )
        OsdIdentity(state = state, logoOnly = logoOnly, modifier = Modifier.padding(start = 48.dp, top = 34.dp, end = 48.dp))
    }
}

/**
 * Unterer Teil des OSD (13.5–13.7): Timeline ab 408 dp, Steuerleiste 454–510 dp.
 * PLAY-008: Mitte Transport mit Kapitel- bzw. Folgen-Sprüngen (exakt zentriert), rechts die Optionen.
 */
@Composable
internal fun PlayerOsdBottom(
    state: PlexPlayerUiState,
    adjacent: AdjacentEpisodes,
    focus: PlayerOsdFocus,
    overlayActionFocus: FocusRequester?,
    onTimelineFocusChanged: (Boolean) -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenPanel: (TrackPanelType) -> Unit,
    onPlayPrevious: () -> Unit,
    onPlayNext: () -> Unit,
    onPreviousChapter: () -> Unit = {},
    onNextChapter: () -> Unit = {}
) {
    val tele = state.telemetry
    Box(modifier = Modifier.fillMaxSize()) {
        // Scrim unten: weicher, ausgeglichener Verlauf ab 280 dp ohne harte Kante, max. 72 % am Rand.
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.30f to OsdScrim.copy(alpha = 0.10f),
                        0.55f to OsdScrim.copy(alpha = 0.34f),
                        0.80f to OsdScrim.copy(alpha = 0.58f),
                        1f to OsdScrim.copy(alpha = 0.72f)
                    )
                )
        )

        OsdTimeline(
            positionMs = tele.positionMs,
            targetMs = tele.scrubPreviewPositionMs,
            bufferedMs = tele.bufferedPositionMs,
            durationMs = tele.durationMs,
            chapterStartsMs = state.chapters.map { it.startTimeOffsetMs },
            focusRequester = focus.timeline,
            upTarget = overlayActionFocus,
            downTarget = focus.playPause,
            onFocusChanged = onTimelineFocusChanged,
            onSeekBack = onSeekBack,
            onSeekForward = onSeekForward,
            onTogglePlayPause = onTogglePlayPause,
            // Spur (Mitte 410) liegt mittig in der 18-dp-Griffzeile ab 401 dp
            modifier = Modifier.padding(start = 48.dp, end = 48.dp, top = 401.dp)
        )

        OsdControlBar(
            state = state,
            adjacent = adjacent,
            focus = focus,
            onSeekBack = onSeekBack,
            onSeekForward = onSeekForward,
            onTogglePlayPause = onTogglePlayPause,
            onOpenPanel = onOpenPanel,
            onPlayPrevious = onPlayPrevious,
            onPlayNext = onPlayNext,
            onPreviousChapter = onPreviousChapter,
            onNextChapter = onNextChapter,
            modifier = Modifier.padding(start = 48.dp, end = 48.dp, top = 454.dp)
        )
    }
}

@Composable
private fun OsdIdentity(state: PlexPlayerUiState, logoOnly: Boolean, modifier: Modifier = Modifier) {
    val episodeMeta = state.episodeMeta
    val title = if (episodeMeta != null) {
        state.subtitle?.substringBefore(" · ")?.takeIf { it.isNotBlank() } ?: state.title
    } else {
        state.title
    }
    val metaStyle = TextStyle(
        fontFamily = ManropeFontFamily,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        color = OsdTextSecondary
    )
    val titleAlpha by animateFloatAsState(if (logoOnly) 0f else 1f, tween(150), label = "osdTitleAlpha")
    Column(modifier = modifier.widthIn(max = 520.dp)) {
        PlexTitleLogoOrText(
            title = title,
            logoUrl = state.logoUrl,
            maxWidth = 250.dp,
            minHeight = 28.dp,
            maxHeight = 54.dp,
            fallbackStyle = TextStyle(
                fontFamily = ManropeFontFamily,
                fontSize = 26.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.SemiBold,
                // Without a logo the title is text: it fades out with the rest, only a logo stays.
                color = CinemaColors.TextPrimary.copy(alpha = titleAlpha)
            )
        )
        val metaText = when {
            episodeMeta != null -> buildAnnotatedString {
                withStyle(SpanStyle(color = CinemaColors.TextPrimary, fontWeight = FontWeight.SemiBold)) {
                    append(episodeMeta.code)
                }
                episodeMeta.title?.let { append(" – $it") }
            }
            !state.movieMeta.isNullOrBlank() -> buildAnnotatedString { append(state.movieMeta) }
            !state.episodeDisplayLine.isNullOrBlank() -> buildAnnotatedString { append(state.episodeDisplayLine) }
            else -> null
        }
        if (metaText != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = metaText,
                style = metaStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = titleAlpha }
            )
        }
    }
}

@Composable
private fun OsdControlBar(
    state: PlexPlayerUiState,
    adjacent: AdjacentEpisodes,
    focus: PlayerOsdFocus,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenPanel: (TrackPanelType) -> Unit,
    onPlayPrevious: () -> Unit,
    onPlayNext: () -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tele = state.telemetry
    val hasChapters = state.chapters.isNotEmpty()
    val upToTimeline = Modifier.focusProperties { up = focus.timeline }
    val subtitleValue = if (tele.subtitlesDisabled) {
        stringResource(DesignR.string.player_subtitles_off)
    } else {
        tele.subtitleTracks.firstOrNull { it.isSelected }?.languageLabel
    }
    val audioValue = tele.audioTracks.firstOrNull { it.isSelected }?.let { track ->
        listOfNotNull(track.languageLabel.takeIf { it.isNotBlank() }, track.channelLabel?.takeIf { it.isNotBlank() })
            .joinToString(" · ")
            .takeIf { it.isNotBlank() }
    }

    val subtitleLabel = stringResource(DesignR.string.player_subtitles_label)
    val audioLabel = stringResource(DesignR.string.player_audio_label)
    val qualityLabel = stringResource(DesignR.string.player_quality_label)
    val qualityValue = state.requestedQuality.displayName
    // PLAY-008: die Optionen zeigen kein Wert-Label (Hovertext) mehr; Funktion und Panels bleiben.

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
    ) {
        // PLAY-008: Mitte – alle Play-, Sprung- und Spulfunktionen, exakt um Play/Pause zentriert:
        // ⏮ Kapitel bzw. Folge, −10, Play/Pause, +10, Kapitel bzw. Folge ⏭. Fehlt eine Seite, hält ein Platzhalter
        // die Mitte. Optionen rechtsbündig, ohne Wert-Label.
        val hasEpisodeSteps = !hasChapters && (adjacent.previous != null || adjacent.next != null)
        Row(
            modifier = Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when {
                hasChapters -> OsdCircleButton(
                    icon = Icons.Rounded.SkipPrevious,
                    contentDescription = stringResource(DesignR.string.player_chapter_previous),
                    modifier = upToTimeline,
                    size = 40.dp,
                    iconSize = 20.dp,
                    onClick = onPreviousChapter
                )
                hasEpisodeSteps && adjacent.previous != null -> OsdCircleButton(
                    icon = Icons.Filled.SkipPrevious,
                    contentDescription = stringResource(DesignR.string.player_previous_episode),
                    modifier = upToTimeline,
                    size = 40.dp,
                    iconSize = 20.dp,
                    onClick = onPlayPrevious
                )
                hasEpisodeSteps -> Spacer(modifier = Modifier.size(40.dp))
            }
            OsdCircleButton(
                icon = Icons.Rounded.Replay10,
                contentDescription = stringResource(DesignR.string.player_jump_back),
                modifier = upToTimeline,
                onClick = onSeekBack
            )
            OsdPlayPauseButton(
                isPlaying = tele.isPlaying,
                isBuffering = tele.isBuffering,
                modifier = Modifier.focusRequester(focus.playPause).then(upToTimeline),
                onClick = onTogglePlayPause
            )
            OsdCircleButton(
                icon = Icons.Rounded.Forward10,
                contentDescription = stringResource(DesignR.string.player_jump_forward),
                modifier = upToTimeline,
                onClick = onSeekForward
            )
            when {
                hasChapters -> OsdCircleButton(
                    icon = Icons.Rounded.SkipNext,
                    contentDescription = stringResource(DesignR.string.player_chapter_next),
                    modifier = upToTimeline,
                    size = 40.dp,
                    iconSize = 20.dp,
                    onClick = onNextChapter
                )
                hasEpisodeSteps && adjacent.next != null -> OsdCircleButton(
                    icon = Icons.Filled.SkipNext,
                    contentDescription = stringResource(DesignR.string.player_next_episode),
                    modifier = upToTimeline,
                    size = 40.dp,
                    iconSize = 20.dp,
                    onClick = onPlayNext
                )
                hasEpisodeSteps -> Spacer(modifier = Modifier.size(40.dp))
            }
        }

        // Rechts: Optionen rechtsbündig, Fokusskalierung wächst nach innen.
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OsdSettingButton(
                icon = Icons.Rounded.Subtitles,
                label = subtitleLabel,
                value = subtitleValue,
                modifier = Modifier.focusRequester(focus.subtitles).then(upToTimeline),
                onFocus = {},
                onClick = { onOpenPanel(TrackPanelType.SUBTITLES) }
            )
            OsdSettingButton(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                label = audioLabel,
                value = audioValue,
                modifier = Modifier.focusRequester(focus.audio).then(upToTimeline),
                onFocus = {},
                onClick = { onOpenPanel(TrackPanelType.AUDIO) }
            )
            OsdSettingButton(
                icon = Icons.Rounded.Tune,
                label = qualityLabel,
                value = qualityValue,
                modifier = Modifier.focusRequester(focus.quality).then(upToTimeline),
                onFocus = {},
                scaleOrigin = TransformOrigin(1f, 0.5f),
                onClick = { onOpenPanel(TrackPanelType.QUALITY) }
            )
        }
    }
}

/** Sprungkapsel – 44 dp, `#0A0A0E` 74 %, Innenkontur, nicht fokussierbar (13.5 / 13.8). */
@Composable
internal fun JumpCapsule(capsule: JumpCapsuleState) {
    val shape = CircleShape
    val amountStyle = TextStyle(
        fontFamily = ManropeFontFamily,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Bold,
        color = CinemaColors.TextPrimary,
        fontFeatureSettings = "tnum"
    )
    Row(
        modifier = Modifier
            .height(44.dp)
            .clip(shape)
            .background(OsdInk.copy(alpha = 0.74f))
            .border(0.75.dp, OsdInnerOutline, shape)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (capsule.direction < 0) Icons.Rounded.FastRewind else Icons.Rounded.FastForward,
            contentDescription = null,
            tint = CinemaColors.TextPrimary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = when (capsule.boundary) {
                JumpBoundary.START -> stringResource(DesignR.string.player_jump_start)
                JumpBoundary.END -> stringResource(DesignR.string.player_jump_end)
                null -> PlayerTimeFormat.jumpAmount(capsule.totalDeltaMs, capsule.direction)
            },
            style = amountStyle
        )
        if (capsule.isAccelerated && capsule.boundary == null) {
            Text(
                text = if (capsule.direction < 0) "‹‹‹" else "›››",
                style = amountStyle.copy(color = OsdTextSecondary)
            )
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(18.dp)
                .background(Color.White.copy(alpha = 0.22f))
        )
        Text(
            text = if (capsule.durationMs > 0L) {
                "${PlayerTimeFormat.clock(capsule.targetMs)} / ${PlayerTimeFormat.clock(capsule.durationMs)}"
            } else {
                PlayerTimeFormat.clock(capsule.targetMs)
            },
            style = amountStyle.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, color = CinemaColors.TextPrimary.copy(alpha = 0.86f))
        )
        capsule.progress?.let { fraction ->
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.24f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .clip(CircleShape)
                        .background(CinemaColors.CrimsonBright)
                )
            }
        }
    }
}

/** Countdown-Ring in „Jetzt abspielen“ (p8): Sekunden in der Mitte, Bogen = Rest / Gesamt. */
@Composable
private fun CountdownRingIndicator(remainingSeconds: Int, totalSeconds: Int) {
    // Follows the pill's content colour: white at rest, dark on the white focus pill.
    val ink = androidx.compose.material3.LocalContentColor.current
    val target = CountdownRing.fraction(remainingSeconds, totalSeconds, isActive = true)
    val sweep by animateFloatAsState(target, tween(durationMillis = 1_000, easing = LinearEasing), label = "countdownRing")
    Box(modifier = Modifier.size(26.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 2.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = ink.copy(alpha = 0.30f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(stroke)
            )
            drawArc(
                color = ink,
                startAngle = -90f,
                sweepAngle = 360f * sweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
        }
        Text(
            text = remainingSeconds.coerceAtLeast(0).toString(),
            style = TextStyle(
                fontFamily = ManropeFontFamily,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Bold,
                color = ink,
                fontFeatureSettings = "tnum"
            )
        )
    }
}

/**
 * Endoverlay mit automatischem Folgenwechsel (PLAY-006) in OSD-Sprache (13.10 / p8).
 * Nur die Gestaltung ist neu; Zustandsmaschine, Dauer und Einstellung bleiben unverändert.
 * Das Episodenbild (368 × 207 px) wird in 1:1-Pixelgröße gezeigt (184 × 104 dp auf dem 4K Max),
 * also nicht hochskaliert; ohne eigenes Bild entfällt es.
 */
@Composable
internal fun NextEpisodeEndOverlay(
    state: NextEpisodeCountdownState.Visible,
    playFocusRequester: FocusRequester,
    onPlayNow: () -> Unit,
    onCancelCountdown: () -> Unit,
    onReplay: () -> Unit,
    onExit: () -> Unit
) {
    val next = state.nextEpisode
    val headline = NextEpisodeLabels.endOverlayTitle(next)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    0f to OsdScrim.copy(alpha = 0.94f),
                    0.55f to OsdScrim.copy(alpha = 0.82f),
                    1f to OsdScrim.copy(alpha = 0.62f)
                )
            )
    ) {
        // L1: Textblock 460 dp ab 48 dp, Episodenbild 32 dp daneben (links 540 dp), Oberkante bündig mit dem Titel
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 48.dp, end = 48.dp),
            verticalAlignment = Alignment.Top
        ) {
        Column(modifier = Modifier.width(460.dp)) {
            Text(
                text = stringResource(DesignR.string.player_next_episode_eyebrow),
                style = TextStyle(
                    fontFamily = ManropeFontFamily,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    color = OsdTextSecondary
                )
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = headline,
                style = TextStyle(
                    fontFamily = ManropeFontFamily,
                    fontSize = 30.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = CinemaColors.TextPrimary
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            next.durationMinutes?.takeIf { it > 0 }?.let { minutes ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(DesignR.string.player_minutes, minutes),
                    style = TextStyle(
                        fontFamily = ManropeFontFamily,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        color = OsdTextSecondary
                    )
                )
            }
            if (!next.overview.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = next.overview!!,
                    style = TextStyle(
                        fontFamily = ManropeFontFamily,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Normal,
                        color = CinemaColors.TextPrimary.copy(alpha = 0.82f)
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OsdPillButton(
                    label = stringResource(DesignR.string.player_play_next_now),
                    height = 44.dp,
                    leadingIcon = if (state.isCountdownActive) null else Icons.Rounded.PlayArrow,
                    leading = if (state.isCountdownActive && state.totalSeconds > 0) {
                        { CountdownRingIndicator(state.remainingSeconds, state.totalSeconds) }
                    } else {
                        null
                    },
                    modifier = Modifier.focusRequester(playFocusRequester),
                    onClick = onPlayNow
                )
                if (state.isCountdownActive) {
                    OsdPillButton(
                        label = stringResource(DesignR.string.action_cancel),
                        height = 44.dp,
                        onClick = onCancelCountdown
                    )
                } else {
                    OsdPillButton(
                        label = stringResource(DesignR.string.player_replay),
                        height = 44.dp,
                        leadingIcon = Icons.Rounded.Replay,
                        onClick = onReplay
                    )
                    OsdPillButton(
                        label = stringResource(DesignR.string.action_back),
                        height = 44.dp,
                        leadingIcon = Icons.AutoMirrored.Rounded.ArrowBack,
                        onClick = onExit
                    )
                }
            }
        }
        next.episodeImageUrl?.let { url ->
            Spacer(modifier = Modifier.width(32.dp))
            // Kicker 16 dp + 10 dp Abstand: Bildoberkante = Titeloberkante. 184 × 104 dp, nicht hochskaliert.
            CinemaArtworkImage(
                url = url,
                fallbackKey = null,
                isBackdrop = true,
                contentDescription = headline,
                accentColorHex = 0xFF0A0A0E,
                modifier = Modifier
                    .padding(top = 26.dp)
                    .size(width = 184.dp, height = 104.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(0.75.dp, OsdInnerOutline, RoundedCornerShape(12.dp))
            )
        }
        }
    }
}
