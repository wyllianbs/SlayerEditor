package com.slayereditor.app.ui.about

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.slayereditor.app.R

/** One Help topic: shown with [icon] or, for text keys like Esc, a [badge]. [example] is code, not translated. */
internal class HelpItem(
    val icon: ImageVector?,
    val badge: String?,
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
    val example: String?,
)

internal class HelpSection(@param:StringRes val title: Int, val items: List<HelpItem>)

// Texts live in strings.xml (all languages). Keep this list in step with the UI:
// a new button or setting needs its topic here too.
internal val helpSections = listOf(
    HelpSection(
        R.string.help_sec_start,
        listOf(
            HelpItem(Icons.Filled.Info, null, R.string.help_what_title, R.string.help_what_body, null),
            HelpItem(Icons.Filled.VolunteerActivism, null, R.string.help_free_title, R.string.help_free_body, null),
            HelpItem(Icons.Filled.CloudDownload, null, R.string.help_setup_title, R.string.help_setup_body, null),
            HelpItem(Icons.Filled.PlayArrow, null, R.string.help_quick_title, R.string.help_quick_body, "print(\"Hello, World!\")"),
            HelpItem(Icons.Filled.Code, null, R.string.help_languages_title, R.string.help_languages_body, "apt install golang-go"),
        ),
    ),
    HelpSection(
        R.string.help_sec_toolbar,
        listOf(
            HelpItem(Icons.Filled.PlayArrow, null, R.string.help_run_title, R.string.help_run_body, "gcc -Wall main.c -o /tmp/slayer_out && /tmp/slayer_out"),
            HelpItem(Icons.Filled.Terminal, null, R.string.help_interactive_title, R.string.help_interactive_body, ">>> x = 21\n>>> x * 2\n42"),
            HelpItem(Icons.Filled.Folder, null, R.string.help_files_title, R.string.help_files_body, null),
            HelpItem(Icons.Filled.Edit, null, R.string.help_edit_group_title, R.string.help_edit_group_body, null),
            HelpItem(Icons.Filled.Code, null, R.string.help_toggle_lsp_title, R.string.help_toggle_lsp_body, null),
            HelpItem(Icons.AutoMirrored.Filled.Undo, null, R.string.help_undo_title, R.string.help_undo_body, null),
            HelpItem(Icons.Filled.Search, null, R.string.help_find_title, R.string.help_find_body, null),
            HelpItem(Icons.Filled.Keyboard, null, R.string.help_keyboard_title, R.string.help_keyboard_body, null),
            HelpItem(Icons.Filled.DarkMode, null, R.string.help_theme_title, R.string.help_theme_body, null),
            HelpItem(Icons.Filled.Settings, null, R.string.help_settings_btn_title, R.string.help_settings_btn_body, null),
            HelpItem(Icons.Filled.Info, null, R.string.help_info_title, R.string.help_info_body, null),
            HelpItem(Icons.Filled.MoreVert, null, R.string.help_more_title, R.string.help_more_body, null),
        ),
    ),
    HelpSection(
        R.string.help_sec_files,
        listOf(
            HelpItem(Icons.Filled.Add, null, R.string.help_tabs_title, R.string.help_tabs_body, "main.rs"),
            HelpItem(null, "*", R.string.help_unsaved_title, R.string.help_unsaved_body, "*main.py"),
            HelpItem(Icons.Filled.MoreVert, null, R.string.help_tab_menu_title, R.string.help_tab_menu_body, null),
            HelpItem(Icons.Filled.Bookmark, null, R.string.help_templates_title, R.string.help_templates_body, null),
            HelpItem(Icons.Filled.Menu, null, R.string.help_project_title, R.string.help_project_body, "/root/SlayerEditor"),
            HelpItem(Icons.AutoMirrored.Filled.NoteAdd, null, R.string.help_new_file_title, R.string.help_new_file_body, null),
            HelpItem(Icons.Filled.CreateNewFolder, null, R.string.help_new_folder_title, R.string.help_new_folder_body, null),
            HelpItem(Icons.Filled.FolderOpen, null, R.string.help_open_folder_title, R.string.help_open_folder_body, null),
            HelpItem(Icons.Filled.History, null, R.string.help_recent_title, R.string.help_recent_body, null),
            HelpItem(Icons.AutoMirrored.Filled.DriveFileMove, null, R.string.help_move_title, R.string.help_move_body, null),
        ),
    ),
    HelpSection(
        R.string.help_sec_code,
        listOf(
            HelpItem(Icons.Filled.Palette, null, R.string.help_highlight_title, R.string.help_highlight_body, null),
            HelpItem(Icons.Filled.TextFields, null, R.string.help_completion_title, R.string.help_completion_body, "pri → print("),
            HelpItem(Icons.Filled.DataObject, null, R.string.help_pairs_title, R.string.help_pairs_body, "(  [  {  \"  '"),
            HelpItem(Icons.Filled.UnfoldLess, null, R.string.help_folding_title, R.string.help_folding_body, "▾ int main(void) {\n▸ int main(void) { … }"),
            HelpItem(Icons.Filled.DataArray, null, R.string.help_brackets_title, R.string.help_brackets_body, "( )  [ ]  { }"),
            HelpItem(Icons.Filled.Build, null, R.string.help_multifile_title, R.string.help_multifile_body, "main.c + soma.c + produto.c"),
            HelpItem(Icons.Filled.Warning, null, R.string.help_lsp_title, R.string.help_lsp_body, "Python: Pyright · pylsp · Ruff\nC / C++: clangd\nJavaScript: TypeScript"),
        ),
    ),
    HelpSection(
        R.string.help_sec_terminal,
        listOf(
            HelpItem(Icons.Filled.Terminal, null, R.string.help_shell_title, R.string.help_shell_body, "apt update && apt install git"),
            HelpItem(Icons.Filled.KeyboardArrowUp, null, R.string.help_arrows_title, R.string.help_arrows_body, null),
            HelpItem(null, "Esc", R.string.help_esc_title, R.string.help_esc_body, null),
            HelpItem(null, "Tab", R.string.help_tab_title, R.string.help_tab_body, "cd /ro⇥  →  cd /root/"),
            HelpItem(Icons.Filled.Stop, null, R.string.help_stop_title, R.string.help_stop_body, "while True:\n    print(1)"),
            HelpItem(Icons.Filled.ClearAll, null, R.string.help_clear_title, R.string.help_clear_body, null),
            HelpItem(Icons.Filled.ContentPaste, null, R.string.help_paste_title, R.string.help_paste_body, null),
            HelpItem(Icons.Filled.ContentCopy, null, R.string.help_copy_title, R.string.help_copy_body, null),
            HelpItem(Icons.Filled.SwapVert, null, R.string.help_scroll_title, R.string.help_scroll_body, null),
            HelpItem(Icons.Filled.DragHandle, null, R.string.help_dock_title, R.string.help_dock_body, null),
        ),
    ),
    HelpSection(
        R.string.help_sec_settings,
        listOf(
            HelpItem(Icons.Filled.Bookmarks, null, R.string.help_profiles_title, R.string.help_profiles_body, null),
            HelpItem(Icons.Filled.Language, null, R.string.help_ui_lang_title, R.string.help_ui_lang_body, null),
            HelpItem(Icons.Filled.Shield, null, R.string.help_security_title, R.string.help_security_body, "rm -rf /"),
            HelpItem(Icons.Filled.ZoomIn, null, R.string.help_ui_scale_title, R.string.help_ui_scale_body, null),
            HelpItem(Icons.Filled.Palette, null, R.string.help_color_theme_title, R.string.help_color_theme_body, null),
            HelpItem(Icons.Filled.FormatSize, null, R.string.help_font_size_title, R.string.help_font_size_body, null),
            HelpItem(Icons.Filled.FontDownload, null, R.string.help_font_title, R.string.help_font_body, null),
            HelpItem(Icons.Filled.TouchApp, null, R.string.help_button_size_title, R.string.help_button_size_body, null),
            HelpItem(Icons.Filled.Straighten, null, R.string.help_spacing_title, R.string.help_spacing_body, null),
            HelpItem(Icons.Filled.SpaceBar, null, R.string.help_spacer_title, R.string.help_spacer_body, null),
            HelpItem(Icons.Filled.ToggleOn, null, R.string.help_toggles_title, R.string.help_toggles_body, null),
            HelpItem(Icons.Filled.SpaceBar, null, R.string.help_indent_title, R.string.help_indent_body, null),
            HelpItem(Icons.Filled.DragHandle, null, R.string.help_order_title, R.string.help_order_body, null),
            HelpItem(Icons.Filled.MoreVert, null, R.string.help_collapse_title, R.string.help_collapse_body, null),
            HelpItem(Icons.Filled.TextFields, null, R.string.help_prompt_title, R.string.help_prompt_body, null),
            HelpItem(Icons.Filled.Folder, null, R.string.help_default_dir_title, R.string.help_default_dir_body, "/root/SlayerEditor"),
            HelpItem(Icons.Filled.Tune, null, R.string.help_lang_custom_title, R.string.help_lang_custom_body, "gcc · -O2 -Wall -std=c11\nrustc · -O   (Other Language, .rs)"),
            HelpItem(Icons.Filled.Extension, null, R.string.help_lsp_settings_title, R.string.help_lsp_settings_body, "pipx install jedi-language-server"),
            HelpItem(Icons.Filled.Storage, null, R.string.help_linux_env_title, R.string.help_linux_env_body, null),
        ),
    ),
    HelpSection(
        R.string.help_sec_tips,
        listOf(
            HelpItem(Icons.Filled.Usb, null, R.string.help_tip_usb_title, R.string.help_tip_usb_body, null),
            HelpItem(Icons.Filled.Keyboard, null, R.string.help_tip_keyboard_title, R.string.help_tip_keyboard_body, null),
            HelpItem(Icons.Filled.ScreenRotation, null, R.string.help_tip_rotate_title, R.string.help_tip_rotate_body, null),
            HelpItem(Icons.Filled.Share, null, R.string.help_tip_share_title, R.string.help_tip_share_body, null),
            HelpItem(Icons.Filled.Restore, null, R.string.help_tip_safe_title, R.string.help_tip_safe_body, null),
        ),
    ),
)
