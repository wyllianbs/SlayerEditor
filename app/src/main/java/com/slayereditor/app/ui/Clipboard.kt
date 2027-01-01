package com.slayereditor.app.ui

import android.content.ClipData
import android.content.ClipboardManager

/**
 * Copies [text]; false when the system refuses it for its size. The clipboard is reached
 * through a ~1 MB binder buffer (and before Android 11 each character took two bytes), so
 * copying a whole large file threw TransactionTooLargeException and closed the app.
 */
internal fun ClipboardManager.copyText(label: String, text: String): Boolean = try {
    setPrimaryClip(ClipData.newPlainText(label, text))
    true
} catch (_: RuntimeException) {
    false
}
