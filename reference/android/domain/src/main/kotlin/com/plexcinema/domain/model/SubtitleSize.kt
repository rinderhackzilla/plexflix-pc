package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText

/** Subtitle size in Settings. [textFraction] is the share of the picture height one line of text takes. */
enum class SubtitleSize(val id: String, val textFraction: Float, private val de: String, private val en: String) {
    SMALL("small", 0.042f, "Klein", "Small"),
    MEDIUM("medium", 0.0533f, "Mittel", "Medium"),
    LARGE("large", 0.07f, "Groß", "Large");

    val label: String get() = AppText.pick(de, en)

    companion object {
        fun fromId(id: String?): SubtitleSize = entries.firstOrNull { it.id == id } ?: MEDIUM
    }
}

/** How far subtitles move up while the player controls are open (all values in dp, measured from the top of the screen). */
object SubtitleLift {
    /** Top edge of the timeline (13.5) and the gap the subtitles keep to it. */
    const val CONTROLS_TOP = 401f
    const val GAP = 12f
    /** Media3 `SubtitleView` default: text sits this share of the picture height above the picture's bottom edge. */
    private const val BOTTOM_FRACTION = 0.08f

    /** Never negative: subtitles that already sit above the controls stay where they are. */
    fun forControls(screenHeight: Float, pictureHeight: Float): Float {
        val textBottom = (screenHeight + pictureHeight) / 2f - pictureHeight * BOTTOM_FRACTION
        return (textBottom - (CONTROLS_TOP - GAP)).coerceAtLeast(0f)
    }
}
