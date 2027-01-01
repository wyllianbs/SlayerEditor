package com.slayereditor.app.ui.editor

import androidx.compose.ui.graphics.Color

/** Colors for LSP diagnostics, by severity (1 error, 2 warning, 3 info, 4 hint). */
object DiagnosticColors {
    val ERROR = Color(0xFFF85149)
    val WARNING = Color(0xFFD29922)
    val INFO = Color(0xFF58A6FF)

    fun forSeverity(severity: Int): Color = when (severity) {
        1 -> ERROR
        2 -> WARNING
        else -> INFO
    }
}
