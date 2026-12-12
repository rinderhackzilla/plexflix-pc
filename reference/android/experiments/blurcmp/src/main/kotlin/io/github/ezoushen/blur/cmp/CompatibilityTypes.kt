/*
 * Android-only compatibility types for the debug-only Plexflix blur experiment.
 * Derived from blur-cmp v0.10.3 (Apache-2.0); see UPSTREAM.md.
 */
package io.github.ezoushen.blur.cmp

enum class TintOrder { PRE_BLUR, POST_BLUR }

enum class BlurBlendMode {
    Normal, ColorDodge, ColorBurn, Multiply, Screen, Overlay, SoftLight,
    HardLight, Darken, Lighten, Difference, Exclusion,
}

sealed class BlurGradientType {
    data class Stop(val position: Float, val intensity: Float)
    data class Linear(
        val startX: Float = 0.5f,
        val startY: Float = 0f,
        val endX: Float = 0.5f,
        val endY: Float = 1f,
        val startIntensity: Float = 1f,
        val endIntensity: Float = 0f,
        val stops: List<Stop>? = null,
    ) : BlurGradientType()
    data class Radial(
        val centerX: Float = 0.5f,
        val centerY: Float = 0.5f,
        val radius: Float = 1f,
        val centerIntensity: Float = 0f,
        val edgeIntensity: Float = 1f,
        val stops: List<Stop>? = null,
    ) : BlurGradientType()
}
