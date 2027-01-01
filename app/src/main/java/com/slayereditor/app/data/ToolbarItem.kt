package com.slayereditor.app.data

/**
 * Reorderable actions on the editor toolbar. Each item can be shown on the bar
 * or collapsed into the overflow (⋮) menu. The hamburger (Project Files) lives
 * on the tab bar, so it is not here.
 *
 * The overflow (⋮) itself is NOT an item: it is rendered automatically at the
 * position of the first collapsed item, and disappears when nothing is collapsed.
 */
enum class ToolbarItem {
    RUN,
    INTERACTIVE,
    FILES,
    // Edit group: a single button whose menu holds Undo, Redo, Find and Find & Replace.
    EDIT,
    SAVE,
    SAVE_AS,
    // Kept for the Edit-group menu and older layouts; no longer a standalone bar button.
    UNDO,
    REDO,
    KEYBOARD_LOCK,
    THEME,
    SETTINGS,
    ABOUT;

    companion object {
        /** Default order shown on the bar. */
        val DEFAULT: List<ToolbarItem> = listOf(
            RUN, INTERACTIVE, FILES, EDIT, KEYBOARD_LOCK, THEME, SETTINGS, ABOUT
        )

        /** Items collapsed into the overflow (⋮) menu by default. */
        val DEFAULT_OVERFLOW: Set<ToolbarItem> = setOf(SETTINGS, ABOUT)

        /** Parse a persisted order, keeping valid items and appending any new
         *  ones so upgrades never drop actions. Layouts saved before 1.0.17 held
         *  separate UNDO/REDO buttons; fold them into the new EDIT group. */
        fun fromNames(names: List<String>): List<ToolbarItem> {
            val parsed = names.mapNotNull { n -> entries.firstOrNull { it.name == n } }
            val migrated = mutableListOf<ToolbarItem>()
            for (item in parsed) {
                val mapped = if (item == UNDO || item == REDO) EDIT else item
                if (mapped !in migrated) migrated.add(mapped)
            }
            return mergeWithDefault(migrated, DEFAULT)
        }

        /** Parse the persisted set of overflow (collapsed) items. Returns null
         *  when the key was absent, so callers can fall back to the default. */
        fun overflowFromNames(names: List<String>?): Set<ToolbarItem>? {
            if (names == null) return null
            return names.mapNotNull { n -> entries.firstOrNull { it.name == n } }.toSet()
        }
    }
}
