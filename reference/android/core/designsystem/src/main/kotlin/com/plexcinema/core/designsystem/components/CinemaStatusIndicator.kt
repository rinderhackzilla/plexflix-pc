package com.plexcinema.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Centered loading state: spinner and one short text, nothing else („Anmeldung läuft“, „Wird geladen“).
 * The caller decides the background, so both states share position and look but stay distinguishable.
 */
@Composable
fun CinemaStatusIndicator(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator(
                modifier = Modifier.size(34.dp),
                strokeWidth = 2.5.dp,
                color = Color.White.copy(alpha = 0.85f)
            )
            Text(text = text, color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp)
        }
    }
}
