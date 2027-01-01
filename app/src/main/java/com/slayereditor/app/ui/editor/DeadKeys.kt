package com.slayereditor.app.ui.editor

import java.text.Normalizer

/**
 * Dead keys of a physical keyboard (ABNT2 ´ ~ ^ `, the US-International layouts) for
 * the places that read raw key events instead of going through an IME: the editor and
 * the terminal while the screen keyboard is locked.
 *
 * Android reports a dead key as a char with [COMBINING_ACCENT] set. Turning that into
 * a char directly typed a loose combining accent before the letter ("~a" instead of
 * "ã"); here the accent waits for the next key and is composed with it.
 */
class DeadKeys {
    private var pending = 0

    /**
     * What to type for a key whose [unicodeChar] is KeyEvent.getUnicodeChar(): the text,
     * or null when there is nothing to type yet (a dead key waiting, or no char at all).
     */
    fun feed(unicodeChar: Int): String? {
        if (unicodeChar == 0) return null
        if (unicodeChar and COMBINING_ACCENT != 0) {
            val accent = unicodeChar and COMBINING_ACCENT_MASK
            val previous = pending
            if (previous == 0) { pending = accent; return null }
            // A second dead key: the first one is typed on its own; the same one twice
            // types the accent itself, like desktop systems do.
            pending = if (previous == accent) 0 else accent
            return spacing(previous)
        }
        val accent = pending
        if (accent == 0) return String(Character.toChars(unicodeChar))
        pending = 0
        val ch = String(Character.toChars(unicodeChar))
        if (ch == " ") return spacing(accent)
        val composed = Normalizer.normalize(ch + accent.toChar(), Normalizer.Form.NFC)
        return if (composed.length == ch.length) composed else spacing(accent) + ch
    }

    companion object {
        // android.view.KeyCharacterMap.COMBINING_ACCENT / COMBINING_ACCENT_MASK.
        const val COMBINING_ACCENT = 0x80000000.toInt()
        const val COMBINING_ACCENT_MASK = 0x7FFFFFFF

        /** The accent as a visible character, for when it composes with nothing. */
        fun spacing(accent: Int): String = when (accent) {
            0x0300 -> "`"
            0x0301 -> "´"
            0x0302 -> "^"
            0x0303 -> "~"
            0x0304 -> "¯"
            0x0306 -> "˘"
            0x0307 -> "˙"
            0x0308 -> "¨"
            0x030A -> "˚"
            0x030B -> "˝"
            0x030C -> "ˇ"
            0x0327 -> "¸"
            0x0328 -> "˛"
            else -> String(Character.toChars(accent))
        }
    }
}
