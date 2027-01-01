package com.slayereditor.app.ui

import android.content.ClipboardManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito

/** Copying a text the binder cannot carry closed the app (seen on Android 9 with 636 000 characters). */
class ClipboardTest {
    @Test
    fun aTextTooLargeForTheClipboardIsReportedNotThrown() {
        assertTrue(Mockito.mock(ClipboardManager::class.java).copyText("code", "int x;"))
        val clipboard = Mockito.mock(ClipboardManager::class.java) { throw RuntimeException("android.os.TransactionTooLargeException") }
        assertFalse(clipboard.copyText("code", "x".repeat(600_000)))
    }
}
