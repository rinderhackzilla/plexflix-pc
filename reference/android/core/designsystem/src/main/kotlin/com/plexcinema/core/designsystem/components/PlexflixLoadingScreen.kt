package com.plexcinema.core.designsystem.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R
import kotlinx.coroutines.delay

/**
 * Start background (Joe 2026-12-07): a calm dark diagonal gradient. The window background
 * (`res/drawable/window_loading_background.xml` in :app) uses the same colors, so nothing jumps on launch.
 */
object PlexflixLoadingBackground {
    val Top = Color(0xFF16161E)
    val Bottom = Color(0xFF050507)

    val brush: Brush = Brush.linearGradient(
        colors = listOf(Top, Bottom),
        start = Offset.Zero,
        end = Offset.Infinite
    )

    /** Logo height of the start animation; the loading screen draws the logo at the same place and size. */
    val LogoHeight = 66.dp

    /** After this long the loading screen offers a restart. */
    const val SLOW_AFTER_MS = 25_000L
}

/**
 * The one loading screen from sign-in until Home: gradient, the Plexflix logo where the start animation
 * shows it, spinner and text below. After [slowAfterMs] the text gives way to a restart offer, so a load that
 * never finishes is not a dead end.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlexflixLoadingScreen(
    text: String,
    modifier: Modifier = Modifier,
    slowAfterMs: Long = PlexflixLoadingBackground.SLOW_AFTER_MS
) {
    var slow by remember { mutableStateOf(false) }
    val restartFocus = remember { FocusRequester() }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        delay(slowAfterMs)
        slow = true
    }
    LaunchedEffect(slow) {
        if (slow) runCatching { restartFocus.requestFocus() }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PlexflixLoadingBackground.brush)
            // The page underneath may already be composed; the D-pad must not wander off the button into it.
            .focusProperties { exit = { if (slow) FocusRequester.Cancel else FocusRequester.Default } }
            .focusGroup(),
        contentAlignment = Alignment.Center
    ) {
        PlexflixWordmarkLogo(modifier = Modifier.height(PlexflixLoadingBackground.LogoHeight))
        Column(
            modifier = Modifier.offset(y = if (slow) 140.dp else 120.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                strokeWidth = 2.5.dp,
                color = Color.White.copy(alpha = 0.85f)
            )
            if (slow) {
                Text(
                    text = stringResource(R.string.start_slow_message),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 480.dp)
                )
                CinemaPillButton(
                    label = stringResource(R.string.start_slow_restart),
                    onClick = { restartApp(context) },
                    primary = true,
                    modifier = Modifier.focusRequester(restartFocus)
                )
            } else {
                Text(text = text, color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp)
            }
        }
    }
}

/** Fresh process with a fresh task: whatever state kept the load from finishing is gone. Sign-in is stored and stays. */
private fun restartApp(context: Context) {
    val packageManager = context.packageManager
    val launch = packageManager.getLeanbackLaunchIntentForPackage(context.packageName)
        ?: packageManager.getLaunchIntentForPackage(context.packageName)
        ?: return
    context.startActivity(Intent.makeRestartActivityTask(launch.component))
    Runtime.getRuntime().exit(0)
}
