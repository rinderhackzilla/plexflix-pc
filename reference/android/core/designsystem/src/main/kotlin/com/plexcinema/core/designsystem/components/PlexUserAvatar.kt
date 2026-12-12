package com.plexcinema.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.plexcinema.core.designsystem.theme.CinemaColors

/**
 * Hochwertiger runder Plex-Home-Benutzeravatar mit Coil-Bildladeunterstützung
 * und ruhigem Initialen-Fallback im Velvet-Gallery-Stil.
 */
@Composable
fun PlexUserAvatar(
    thumbUrl: String?,
    initials: String,
    contentDescription: String?,
    size: Dp = 36.dp,
    fontSize: TextUnit = (size.value * 0.36f).sp,
    modifier: Modifier = Modifier
) {
    var imageFailed by remember(thumbUrl) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        CinemaColors.SurfaceElevated,
                        Color(0xFF1F1D2B)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials.ifBlank { "P" },
            color = Color.White.copy(alpha = 0.92f),
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.5.sp
        )
        if (!thumbUrl.isNullOrBlank() && !imageFailed) {
            AsyncImage(
                model = thumbUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onError = { imageFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
