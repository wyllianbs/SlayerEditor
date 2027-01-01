package com.slayereditor.app.ui.toolbar

import kotlin.math.floor

/** Floor for automatic spacing: below it the buttons get too narrow to tap. */
internal const val AUTO_SPACING_MIN = 0.9f

/**
 * Largest spacing ≤ 100%, in whole percent, at which a toolbar whose width is
 * `fixed + perUnit × spacing` still fits in [avail]. When even the floor does
 * not fit, returns 100% and the bar falls back to its overflow (⋮) menu.
 */
internal fun autoSpacing(avail: Float, fixed: Float, perUnit: Float): Float {
    if (perUnit <= 0f) return 1f
    val fit = (avail - fixed) / perUnit
    return if (fit >= AUTO_SPACING_MIN) minOf(1f, floor(fit * 100f + 1e-3f) / 100f) else 1f
}
