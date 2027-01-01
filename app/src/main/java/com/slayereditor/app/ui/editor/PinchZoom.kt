package com.slayereditor.app.ui.editor

/**
 * The font size during a pinch. Each pinch event brings only the change since the
 * previous one (e.g. ×1.02) and the saved size is rounded to whole points, so
 * applying every step to the rounded size lost the small ones (14 × 1.02 → 14) and
 * a slow pinch hardly grew the font. This keeps the unrounded size for the whole
 * gesture instead; [reset] it to the size in use between gestures.
 */
class PinchZoom(private val min: Float = 8f, private val max: Float = 32f) {
    var size: Float = 14f
        private set

    fun reset(current: Float) {
        size = current.coerceIn(min, max)
    }

    /** Applies one event's zoom factor and returns the new (unrounded) size. */
    fun apply(zoomChange: Float): Float {
        size = (size * zoomChange).coerceIn(min, max)
        return size
    }
}

/**
 * The font size under Ctrl + mouse wheel: one point per wheel notch (an amount of
 * 1.0), wheel up enlarges. A trackpad's fractional amounts add up to whole points,
 * and turning the other way starts afresh so it reacts at once. [sync] it to the
 * size in use (the slider or a pinch may have changed it).
 */
class WheelZoom(private val min: Float = 8f, private val max: Float = 32f) {
    var size: Float = 14f
        private set
    private var pending = 0f

    fun sync(current: Float) {
        size = current.coerceIn(min, max)
    }

    /** Adds a wheel amount; returns the new size when it changes, else null. */
    fun add(amount: Float): Float? {
        if (pending != 0f && (pending > 0f) != (amount > 0f)) pending = 0f
        pending += amount
        val steps = pending.toInt() // whole notches, toward zero
        if (steps == 0) return null
        pending -= steps
        val next = (size + steps).coerceIn(min, max)
        if (next == size) return null
        size = next
        return next
    }
}
