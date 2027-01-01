package com.slayereditor.app.data

import java.util.UUID

data class EditorTab(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val language: Language,
    val content: String,
    val isModified: Boolean = false,
    val filePath: String? = null,
    val customLanguageName: String? = null,
    // The file is indented with tabs on disk. The editor shows spaces; saving turns the
    // leading indentation back into tabs (see Indentation), so Makefiles keep working.
    val indentWithTabs: Boolean = false,
    // Indent width detected for this file, or null to use the global setting.
    val tabWidth: Int? = null,
    // The file's encoding when it is not UTF-8 (e.g. "ISO-8859-1"), so saving writes it
    // back the same way instead of turning its accents into U+FFFD. Null = UTF-8.
    val charset: String? = null,
    // What the file held when this tab last read or wrote it (see FileVersion). Null: never
    // saved, or a session from before 5.0.0.
    val diskVersion: String? = null,
)

/** What the user asked for when the save found the file changed by something else. */
enum class SaveAction { SAVE, RUN, RUN_INTERACTIVE, FORMAT, CLOSE }

/**
 * The file of a tab with unsaved edits was changed outside the editor: the user chooses
 * which text stays before anything is written. [seen] is the file's version asked about.
 */
data class DiskConflict(val tabId: String, val fileName: String, val action: SaveAction, val seen: String)

enum class CursorBlinkMode {
    FOCUSED,
    BOTH,
    EDITOR_ONLY,
    TERMINAL_ONLY,
    NONE,
}

enum class DockPosition {
    BOTTOM, TOP, LEFT, RIGHT;

    val isVertical: Boolean get() = this == BOTTOM || this == TOP
    val isReversed: Boolean get() = this == TOP || this == LEFT
}
