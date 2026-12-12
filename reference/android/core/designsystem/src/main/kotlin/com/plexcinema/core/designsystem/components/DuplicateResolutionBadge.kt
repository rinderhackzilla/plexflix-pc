package com.plexcinema.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.usecase.DuplicateTitlePolicy

/** Keys of titles that exist more than once, see [DuplicateTitlePolicy]. */
val LocalDuplicateTitleKeys = compositionLocalOf<Set<String>> { emptySet() }

/** Resolution tab hanging from the middle of a poster's top edge, only for duplicate titles. */
@Composable
internal fun BoxScope.DuplicateResolutionBadge(item: MediaItem) {
    val label = DuplicateTitlePolicy.resolutionBadge(item, LocalDuplicateTitleKeys.current) ?: return
    Text(
        text = label,
        color = Color.White,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .background(Color.Black.copy(alpha = 0.82f), RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}
