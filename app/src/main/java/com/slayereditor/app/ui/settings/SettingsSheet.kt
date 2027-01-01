package com.slayereditor.app.ui.settings

import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import kotlin.math.roundToInt
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.scale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.slayereditor.app.R
import androidx.compose.ui.unit.sp
import com.slayereditor.app.data.Language
import com.slayereditor.app.data.ConsoleItem
import com.slayereditor.app.ui.CustomLanguage
import com.slayereditor.app.ui.EditorUiState
import com.slayereditor.app.ui.editor.KeyboardSuppressionProvider
import com.slayereditor.app.ui.theme.SlayerColors
import com.slayereditor.app.ui.theme.SlayerTheme
import com.slayereditor.app.ui.theme.ThemePreset
import com.slayereditor.app.ui.theme.SystemFont
import com.slayereditor.app.ui.theme.clearFontCache
import com.slayereditor.app.ui.theme.scanSystemFonts
import java.io.File

data class LanguageFlags(
    val c: String = "-std=c23 -Wall -Wextra -Wl,--no-as-needed -lm",
    val cpp: String = "-std=c++23 -Wall -Wextra -Wl,--no-as-needed -lm",
    val rust: String = "--edition 2024",
    val go: String = "",
    val javascript: String = "",
    val python: String = "",
)

data class LanguageToolConfig(
    val tool: String,
    val extension: String,
    val flags: String,
    val execute: Boolean = true,
)

object LanguageDefaults {
    val configs = mapOf(
        Language.C to LanguageToolConfig("gcc", "c", "-std=c23 -Wall -Wextra -Wl,--no-as-needed -lm"),
        Language.CPP to LanguageToolConfig("g++", "cpp", "-std=c++23 -Wall -Wextra -Wl,--no-as-needed -lm"),
        Language.PYTHON to LanguageToolConfig("python3", "py", ""),
        Language.JAVASCRIPT to LanguageToolConfig("gjs", "js", ""),
        Language.GO to LanguageToolConfig("go run", "go", ""),
        Language.RUST to LanguageToolConfig("rustc", "rs", "--edition 2024"),
    )
    fun configFor(lang: Language): LanguageToolConfig = configs[lang] ?: LanguageToolConfig(lang.name.lowercase(), lang.extension, "")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    state: EditorUiState,
    languageFlags: LanguageFlags,
    onDismiss: () -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onFontFamilyChange: (String) -> Unit,
    onTerminalFontFamilyChange: (String) -> Unit,
    onTerminalFontSizeChange: (Float) -> Unit,
    onToggleLineNumbers: () -> Unit,
    onToggleWordWrap: () -> Unit,
    onToggleAssistantBar: () -> Unit = {},
    onLanguageFlagsChange: (Language, String) -> Unit,
    onResetDefaults: () -> Unit = {},
    onResetLinuxConfigs: () -> Unit = {},
    onResetLinuxEnvironment: () -> Unit = {},
    onThemePresetChange: (ThemePreset) -> Unit = {},
    onUiScaleChange: (Float) -> Unit = {},
    onAddCustomLanguage: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onRemoveCustomLanguage: (String) -> Unit = {},
    onUpdateCustomLanguageFlags: (String, String) -> Unit = { _, _ -> },
    onUpdateCustomLanguage: (String, String, String, String, String, Boolean) -> Unit = { _, _, _, _, _, _ -> },
    onDetectLanguages: () -> Unit = {},
    onManagePackages: () -> Unit = {},
    onCursorBlinkModeChange: (com.slayereditor.app.data.CursorBlinkMode) -> Unit = {},
    onBlockDestructiveCommandsChange: (Boolean) -> Unit = {},
    onButtonScaleChange: (Float) -> Unit = {},
    onTerminalButtonScaleChange: (Float) -> Unit = {},
    onToolbarSpacingChange: (Float) -> Unit = {},
    onConsoleSpacingChange: (Float) -> Unit = {},
    onToolbarSpacerMinChange: (Float) -> Unit = {},
    onConsoleSpacerMinChange: (Float) -> Unit = {},
    onToolbarSpacingAutoChange: (Boolean) -> Unit = {},
    onConsoleSpacingAutoChange: (Boolean) -> Unit = {},
    onSaveProfile: (String) -> Unit = {},
    onLoadProfile: (String) -> Unit = {},
    onDeleteProfile: (String) -> Unit = {},
    onAppLanguageChange: (String) -> Unit = {},
    onToolbarOrderChange: (List<com.slayereditor.app.data.ToolbarItem>) -> Unit = {},
    onToolbarOverflowChange: (Set<com.slayereditor.app.data.ToolbarItem>) -> Unit = {},
    onConsoleOrderChange: (List<ConsoleItem>) -> Unit = {},
    onConsoleOverflowChange: (Set<ConsoleItem>) -> Unit = {},
    onDefaultProjectDirChange: (String) -> Unit = {},
    onToggleCodeCompletion: () -> Unit = {},
    onToggleAutoClosingPairs: () -> Unit = {},
    onToggleCodeFolding: () -> Unit = {},
    onToggleBracketMatching: () -> Unit = {},
    onToggleAutoFormat: () -> Unit = {},
    onAutoDetectIndentChange: (Boolean) -> Unit = {},
    onIndentModeChange: (String) -> Unit = {},
    onTabSizeChange: (Int) -> Unit = {},
    onSetTemplate: (String, String) -> Unit = { _, _ -> },
    onClearTemplate: (String) -> Unit = {},
    templateDefault: (Language) -> String = { "" },
    onLanguageToolConfigChange: (String, LanguageToolConfig) -> Unit = { _, _ -> },
    lsp: LspSettingsActions = LspSettingsActions(),
    rootfsDir: File? = null,
) {
    val colors = SlayerTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDestructiveWarning by remember { mutableStateOf(false) }

    // Read again on every opening, so fonts installed with apt meanwhile are listed: off the
    // main thread (a walk of Debian's font folders), starting from the list already known.
    var fonts by remember { mutableStateOf(com.slayereditor.app.ui.theme.cachedFontNames() ?: listOf("Monospace")) }
    androidx.compose.runtime.LaunchedEffect(rootfsDir) {
        if (rootfsDir != null) {
            fonts = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                clearFontCache()
                scanSystemFonts(rootfsDir).map { it.displayName }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.text,
    ) {
        KeyboardSuppressionProvider(
            hideKeyboard = state.isScreenKeyboardLocked,
            hideAssistantBar = state.hideAssistantBar
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = stringResource(R.string.settings),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.text,
                )

                Spacer(modifier = Modifier.height(20.dp))

                // ── Profiles ──
                SectionHeader(stringResource(R.string.profiles))
                ProfilesSection(
                    savedProfiles = state.savedProfiles,
                    activeProfile = state.activeProfile,
                    onSave = onSaveProfile,
                    onLoad = onLoadProfile,
                    onDelete = onDeleteProfile,
                    colors = colors,
                )

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                // ── Language ──
                SectionHeader(stringResource(R.string.interface_language))

                val languageOptions = listOf(
                    "system" to stringResource(R.string.language_system),
                    "en" to "English",
                    "pt-rBR" to "Português (Brasil)",
                    "es" to "Español",
                    "fr" to "Français",
                    "de" to "Deutsch",
                    "zh-rCN" to "中文 (简体)",
                    "ja" to "日本語",
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    languageOptions.forEach { (code, label) ->
                        val isSelected = state.appLanguage == code
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            color = if (isSelected) colors.editorBackground else colors.text,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .then(
                                    if (isSelected) Modifier.background(colors.primary)
                                    else Modifier.border(1.dp, colors.divider, RoundedCornerShape(6.dp)),
                                )
                                .semantics { selected = isSelected; role = Role.RadioButton }
                                .clickable { onAppLanguageChange(code) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                // ── Security ──
                SectionHeader(stringResource(R.string.security))

                SettingToggle(
                    label = stringResource(R.string.block_destructive_commands),
                    checked = state.blockDestructiveCommands,
                    onToggle = {
                        if (state.blockDestructiveCommands) {
                            showDestructiveWarning = true
                        } else {
                            onBlockDestructiveCommandsChange(true)
                        }
                    },
                )

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                // ── App appearance ──
                SectionHeader(stringResource(R.string.app_appearance))

                SettingRow(stringResource(R.string.ui_scale)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${(state.uiScale * 100).roundToInt()}%",
                            color = colors.primary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = state.uiScale,
                            onValueChange = onUiScaleChange,
                            valueRange = 0.8f..1.5f,
                            steps = 0, // continuous (no tick dots); the value is snapped by the view model
                            colors = SliderDefaults.colors(
                                thumbColor = colors.primary,
                                activeTrackColor = colors.primary,
                                inactiveTrackColor = colors.divider,
                            ),
                            modifier = Modifier.width(160.dp),
                        )
                    }
                }

                SettingRow(stringResource(R.string.current_theme)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Alphabetical by the name shown, using the language's collation rules.
                        val highContrast = stringResource(R.string.theme_high_contrast)
                        val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
                        val themes = remember(highContrast, locale) {
                            val collator = java.text.Collator.getInstance(locale)
                            ThemePreset.entries
                                .map { it to if (it == ThemePreset.HIGH_CONTRAST) highContrast else it.displayName }
                                .sortedWith { a, b -> collator.compare(a.second, b.second) }
                        }
                        themes.forEach { (preset, label) ->
                            val isSelected = state.themePreset == preset
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                color = if (isSelected) colors.editorBackground else colors.text,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .then(
                                        if (isSelected) Modifier.background(colors.primary)
                                        else Modifier.border(1.dp, colors.divider, RoundedCornerShape(6.dp)),
                                    )
                                    .semantics { selected = isSelected; role = Role.RadioButton }
                                    .clickable { onThemePresetChange(preset) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                // ── Editor ──
                SectionHeader(stringResource(R.string.editor))

                SettingRow(stringResource(R.string.font_size)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${state.fontSize.roundToInt()}sp",
                            color = colors.primary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = state.fontSize,
                            onValueChange = onFontSizeChange,
                            valueRange = 8f..32f,
                            steps = 0, // continuous (no tick dots); the value is snapped by the view model
                            colors = SliderDefaults.colors(
                                thumbColor = colors.primary,
                                activeTrackColor = colors.primary,
                                inactiveTrackColor = colors.divider,
                            ),
                            modifier = Modifier.width(160.dp),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.font),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .border(1.dp, colors.divider, RoundedCornerShape(8.dp))
                        .clip(RoundedCornerShape(8.dp))
                        .verticalScroll(rememberScrollState()),
                ) {
                    fonts.forEach { font ->
                        val isSelected = state.fontFamily == font
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (isSelected) Modifier.background(colors.primary.copy(alpha = 0.12f)) else Modifier)
                                .semantics { selected = isSelected; role = Role.RadioButton }
                                .clickable { onFontFamilyChange(font) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isSelected) colors.primary else colors.textSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = font,
                                fontSize = 13.sp,
                                color = if (isSelected) colors.primary else colors.text,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }

                SettingRow(stringResource(R.string.button_size)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${(state.buttonScale * 100).roundToInt()}%",
                            color = colors.primary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = state.buttonScale,
                            onValueChange = onButtonScaleChange,
                            valueRange = 0.8f..2f,
                            steps = 0, // continuous (no tick dots); the value is snapped by the view model
                            colors = SliderDefaults.colors(
                                thumbColor = colors.primary,
                                activeTrackColor = colors.primary,
                                inactiveTrackColor = colors.divider,
                            ),
                            modifier = Modifier.width(160.dp),
                        )
                    }
                }

                SpacingSetting(
                    label = stringResource(R.string.toolbar_spacing),
                    auto = state.toolbarSpacingAuto,
                    value = if (state.toolbarSpacingAuto) state.toolbarSpacingEffective else state.toolbarSpacing,
                    onAutoChange = onToolbarSpacingAutoChange,
                    onValueChange = onToolbarSpacingChange,
                )

                SettingRow(stringResource(R.string.spacer_min)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${state.toolbarSpacerMin.roundToInt()} dp",
                            color = colors.primary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = state.toolbarSpacerMin,
                            onValueChange = onToolbarSpacerMinChange,
                            valueRange = 0f..48f,
                            steps = 0, // continuous (no tick dots); the value is snapped by the view model
                            colors = SliderDefaults.colors(
                                thumbColor = colors.primary,
                                activeTrackColor = colors.primary,
                                inactiveTrackColor = colors.divider,
                            ),
                            modifier = Modifier.width(160.dp),
                        )
                    }
                }

                SettingToggle(stringResource(R.string.line_numbers), state.showLineNumbers, onToggleLineNumbers)
                SettingToggle(stringResource(R.string.word_wrap), state.wordWrap, onToggleWordWrap)
                SettingToggle(stringResource(R.string.hide_assistant_bar), state.hideAssistantBar, onToggleAssistantBar)
                SettingToggle(stringResource(R.string.code_completion), state.codeCompletionEnabled, onToggleCodeCompletion)
                SettingToggle(stringResource(R.string.auto_closing_pairs), state.autoClosingPairsEnabled, onToggleAutoClosingPairs)
                SettingToggle(stringResource(R.string.code_folding), state.codeFoldingEnabled, onToggleCodeFolding)
                SettingToggle(stringResource(R.string.bracket_matching), state.bracketMatchingEnabled, onToggleBracketMatching)
                SettingToggle(stringResource(R.string.auto_format_on_save), state.autoFormatOnSave, onToggleAutoFormat)

                SettingToggle(stringResource(R.string.auto_detect_indent), state.autoDetectIndent) { onAutoDetectIndentChange(!state.autoDetectIndent) }
                SettingRow(stringResource(R.string.indentation)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("tabs" to stringResource(R.string.indent_tab), "spaces" to stringResource(R.string.indent_spaces), "mixed" to stringResource(R.string.indent_mixed)).forEach { (mode, label) ->
                            val selected = state.indentMode == mode
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                color = if (selected) colors.editorBackground else colors.text,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (selected) colors.primary else colors.surface)
                                    .border(1.dp, if (selected) colors.primary else colors.divider, RoundedCornerShape(16.dp))
                                    .semantics { this.selected = selected; role = Role.RadioButton }
                                    .clickable { onIndentModeChange(mode) }
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                SettingRow(stringResource(R.string.indent_size)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${state.tabSize}",
                            color = colors.primary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = state.tabSize.toFloat(),
                            onValueChange = { onTabSizeChange(it.roundToInt()) },
                            valueRange = 2f..8f,
                            steps = 5,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.primary,
                                activeTrackColor = colors.primary,
                                inactiveTrackColor = colors.divider,
                            ),
                            modifier = Modifier.width(120.dp),
                        )
                    }
                }

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                // ── Per-language templates ──
                SectionHeader(stringResource(R.string.templates))
                Text(
                    text = stringResource(R.string.templates_desc),
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                var editingTemplate by remember { mutableStateOf<Language?>(null) }
                Language.BUILT_IN.forEach { lang ->
                    val hasCustom = state.languageTemplates.containsKey(lang.name)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(lang.displayName, color = colors.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (hasCustom) {
                            Text(
                                text = "●",
                                color = colors.primary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                        TextButton(onClick = { editingTemplate = lang }) {
                            Text(stringResource(R.string.template_edit), color = colors.primary, fontSize = 13.sp)
                        }
                        if (hasCustom) {
                            TextButton(onClick = { onClearTemplate(lang.name) }) {
                                Text(stringResource(R.string.template_reset), color = colors.textSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                }
                editingTemplate?.let { lang ->
                    TemplateEditDialog(
                        language = lang,
                        initial = state.languageTemplates[lang.name] ?: templateDefault(lang),
                        onDismiss = { editingTemplate = null },
                        onSave = { text -> onSetTemplate(lang.name, text); editingTemplate = null },
                        isKeyboardEnabled = !state.isScreenKeyboardLocked,
                    )
                }

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                SectionHeader(stringResource(R.string.editor_toolbar_order))
                Text(
                    text = stringResource(R.string.toolbar_order_hint),
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                ToolbarOrderEditor(
                    order = state.toolbarOrder,
                    onOrderChange = onToolbarOrderChange,
                    colors = colors,
                    leading = { ToolbarItemIcon(toolbarItemIcon(it), colors) },
                    label = { toolbarItemLabel(it) },
                )

                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.toolbar_overflow_hint),
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                ToolbarOverflowEditor(
                    order = state.toolbarOrder,
                    overflow = state.toolbarOverflow,
                    onOverflowChange = onToolbarOverflowChange,
                    colors = colors,
                    leading = { ToolbarItemIcon(toolbarItemIcon(it), colors) },
                    label = { toolbarItemLabel(it) },
                )

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                // ── Terminal ──
                SectionHeader(stringResource(R.string.terminal))

                Text(
                    text = stringResource(R.string.font),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .border(1.dp, colors.divider, RoundedCornerShape(8.dp))
                        .clip(RoundedCornerShape(8.dp))
                        .verticalScroll(rememberScrollState()),
                ) {
                    fonts.forEach { font ->
                        val isSelected = state.terminalFontFamily == font
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (isSelected) Modifier.background(colors.primary.copy(alpha = 0.12f)) else Modifier)
                                .semantics { selected = isSelected; role = Role.RadioButton }
                                .clickable { onTerminalFontFamilyChange(font) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isSelected) colors.primary else colors.textSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = font,
                                fontSize = 13.sp,
                                color = if (isSelected) colors.primary else colors.text,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }

                SettingRow(stringResource(R.string.font_size)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${state.terminalFontSize.roundToInt()}sp",
                            color = colors.primary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = state.terminalFontSize,
                            onValueChange = onTerminalFontSizeChange,
                            valueRange = 8f..32f,
                            steps = 0, // continuous (no tick dots); the value is snapped by the view model
                            colors = SliderDefaults.colors(
                                thumbColor = colors.primary,
                                activeTrackColor = colors.primary,
                                inactiveTrackColor = colors.divider,
                            ),
                            modifier = Modifier.width(160.dp),
                        )
                    }
                }
                // How many characters fit right now, updated live as the font changes.
                if (state.terminalCols > 0) {
                    Text(
                        text = stringResource(R.string.terminal_size, state.terminalCols, state.terminalRows),
                        color = colors.textSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    )
                }

                SettingRow(stringResource(R.string.button_size)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${(state.terminalButtonScale * 100).roundToInt()}%",
                            color = colors.primary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = state.terminalButtonScale,
                            onValueChange = onTerminalButtonScaleChange,
                            valueRange = 0.8f..2f,
                            steps = 0, // continuous (no tick dots); the value is snapped by the view model
                            colors = SliderDefaults.colors(
                                thumbColor = colors.primary,
                                activeTrackColor = colors.primary,
                                inactiveTrackColor = colors.divider,
                            ),
                            modifier = Modifier.width(160.dp),
                        )
                    }
                }

                SpacingSetting(
                    label = stringResource(R.string.toolbar_spacing),
                    auto = state.consoleSpacingAuto,
                    value = if (state.consoleSpacingAuto) state.consoleSpacingEffective else state.consoleSpacing,
                    onAutoChange = onConsoleSpacingAutoChange,
                    onValueChange = onConsoleSpacingChange,
                )

                SettingRow(stringResource(R.string.spacer_min)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${state.consoleSpacerMin.roundToInt()} dp",
                            color = colors.primary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = state.consoleSpacerMin,
                            onValueChange = onConsoleSpacerMinChange,
                            valueRange = 0f..48f,
                            steps = 0, // continuous (no tick dots); the value is snapped by the view model
                            colors = SliderDefaults.colors(
                                thumbColor = colors.primary,
                                activeTrackColor = colors.primary,
                                inactiveTrackColor = colors.divider,
                            ),
                            modifier = Modifier.width(160.dp),
                        )
                    }
                }

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                SectionHeader(stringResource(R.string.terminal_toolbar_order))
                Text(
                    text = stringResource(R.string.toolbar_order_hint),
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                ToolbarOrderEditor(
                    order = state.consoleOrder,
                    onOrderChange = onConsoleOrderChange,
                    colors = colors,
                    leading = { ConsoleItemLeading(it, colors) },
                    label = { consoleItemLabel(it) },
                )

                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.toolbar_overflow_hint),
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                ToolbarOverflowEditor(
                    order = state.consoleOrder,
                    overflow = state.consoleOverflow,
                    onOverflowChange = onConsoleOverflowChange,
                    colors = colors,
                    leading = { ConsoleItemLeading(it, colors) },
                    label = { consoleItemLabel(it) },
                )

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                SectionHeader(stringResource(R.string.prompt_behavior))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    com.slayereditor.app.data.CursorBlinkMode.entries.forEach { mode ->
                        val selected = state.cursorBlinkMode == mode
                        val modeLabel = when (mode) {
                            com.slayereditor.app.data.CursorBlinkMode.FOCUSED -> stringResource(R.string.prompt_mode_focused)
                            com.slayereditor.app.data.CursorBlinkMode.BOTH -> stringResource(R.string.prompt_mode_both)
                            com.slayereditor.app.data.CursorBlinkMode.EDITOR_ONLY -> stringResource(R.string.prompt_mode_editor_only)
                            com.slayereditor.app.data.CursorBlinkMode.TERMINAL_ONLY -> stringResource(R.string.prompt_mode_terminal_only)
                            com.slayereditor.app.data.CursorBlinkMode.NONE -> stringResource(R.string.prompt_mode_none)
                        }
                        Text(
                            text = modeLabel,
                            fontSize = 11.sp,
                            color = if (selected) colors.surface else colors.text,
                            modifier = Modifier
                                .background(
                                    if (selected) colors.primary else Color.Transparent,
                                    RoundedCornerShape(6.dp)
                                )
                                .then(
                                    if (!selected) Modifier.border(1.dp, colors.divider, RoundedCornerShape(6.dp))
                                    else Modifier
                                )
                                .semantics { this.selected = selected; role = Role.RadioButton }
                                .clickable { onCursorBlinkModeChange(mode) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                SectionHeader(stringResource(R.string.default_directory))
                var dirValue by remember { mutableStateOf(state.defaultProjectDir) }
                com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                    value = dirValue,
                    onValueChange = { dirValue = it },
                    label = { Text(stringResource(R.string.default_directory_hint), color = colors.textSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.divider,
                        cursorColor = colors.primary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { onDefaultProjectDirChange(dirValue) },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(stringResource(R.string.save), color = Color.White, fontSize = 13.sp)
                }

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                SectionHeader(stringResource(R.string.language_flags))

                state.lspInstallRequest?.let { key -> LspInstallDialog(key, lsp, colors) }
                state.lspRemoveRequest?.let { key -> LspRemoveDialog(key, lsp, colors) }

                val builtInEntries = Language.BUILT_IN.map { lang -> lang.displayName to lang }
                val customEntries = state.customLanguages.map { custom -> custom.name to custom }
                data class LangEntry(val sortKey: String, val builtIn: Language? = null, val custom: CustomLanguage? = null)
                val allLanguages = (builtInEntries.map { (name, lang) -> LangEntry(name.lowercase(), builtIn = lang) } +
                    customEntries.map { (name, custom) -> LangEntry(name.lowercase(), custom = custom) })
                    .sortedBy { it.sortKey }

                allLanguages.forEach { entry ->
                    if (entry.builtIn != null) {
                        val lang = entry.builtIn
                        val defaults = LanguageDefaults.configFor(lang)
                        val saved = state.languageToolConfigs[lang.name]
                        var tool by remember(saved?.tool ?: defaults.tool) { mutableStateOf(saved?.tool ?: defaults.tool) }
                        var ext by remember(saved?.extension ?: defaults.extension) { mutableStateOf(saved?.extension ?: defaults.extension) }
                        var flags by remember(saved?.flags ?: defaults.flags) { mutableStateOf(saved?.flags ?: defaults.flags) }
                        var execute by remember(saved?.execute ?: true) { mutableStateOf(saved?.execute ?: true) }
                        LanguageConfigSection(
                            label = lang.displayName,
                            tool = tool,
                            extension = ext,
                            flags = flags,
                            execute = execute,
                            showExecuteToggle = true,
                            onToolChange = { tool = it; onLanguageToolConfigChange(lang.name, LanguageToolConfig(it, ext, flags, execute)) },
                            onExtensionChange = { ext = it; onLanguageToolConfigChange(lang.name, LanguageToolConfig(tool, it, flags, execute)) },
                            onFlagsChange = { flags = it; onLanguageToolConfigChange(lang.name, LanguageToolConfig(tool, ext, it, execute)) },
                            onExecuteChange = { execute = it; onLanguageToolConfigChange(lang.name, LanguageToolConfig(tool, ext, flags, it)) },
                            colors = colors,
                            isKeyboardEnabled = !state.isScreenKeyboardLocked,
                            extraContent = {
                                LspConfigBlock(lang.name, state, lsp, colors, isKeyboardEnabled = !state.isScreenKeyboardLocked)
                            },
                        )
                    } else if (entry.custom != null) {
                        val custom = entry.custom
                        var name by remember(custom.name) { mutableStateOf(custom.name) }
                        var tool by remember(custom.tool) { mutableStateOf(custom.tool) }
                        var ext by remember(custom.extension) { mutableStateOf(custom.extension) }
                        var flags by remember(custom.flags) { mutableStateOf(custom.flags) }
                        var compiled by remember(custom.compiled) { mutableStateOf(custom.compiled) }
                        CustomLanguageConfigSection(
                            label = if (custom.extension.isNotEmpty()) "${custom.name} (.${custom.extension})" else custom.name,
                            name = name,
                            tool = tool,
                            extension = ext,
                            flags = flags,
                            compiled = compiled,
                            onNameChange = { name = it; onUpdateCustomLanguage(custom.name, it, tool, ext, flags, compiled) },
                            onToolChange = { tool = it; onUpdateCustomLanguage(custom.name, name, it, ext, flags, compiled) },
                            onExtensionChange = { ext = it; onUpdateCustomLanguage(custom.name, name, tool, it, flags, compiled) },
                            onFlagsChange = { flags = it; onUpdateCustomLanguage(custom.name, name, tool, ext, it, compiled) },
                            onCompiledChange = { compiled = it; onUpdateCustomLanguage(custom.name, name, tool, ext, flags, it) },
                            onRemove = { onRemoveCustomLanguage(custom.name) },
                            colors = colors,
                            isKeyboardEnabled = !state.isScreenKeyboardLocked,
                            extraContent = {
                                LspConfigBlock(lsp.customKey(custom.name), state, lsp, colors, isKeyboardEnabled = !state.isScreenKeyboardLocked)
                            },
                        )
                    }
                }

                // Install more languages/toolchains (opens the package picker), and
                // detect languages already installed in Debian (e.g. after an apt install).
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    TextButton(onClick = onManagePackages) {
                        Text(stringResource(R.string.package_manager_title), color = colors.primary, fontSize = 13.sp)
                    }
                    TextButton(onClick = onDetectLanguages) {
                        Text(stringResource(R.string.detect_languages), color = colors.primary, fontSize = 13.sp)
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                var showAddLang by remember { mutableStateOf(false) }
                var newLangName by remember { mutableStateOf("") }
                var newLangTool by remember { mutableStateOf("") }
                var newLangExt by remember { mutableStateOf("") }
                var newLangFlags by remember { mutableStateOf("") }

                if (!showAddLang) {
                    Button(
                        onClick = { showAddLang = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary.copy(alpha = 0.15f),
                            contentColor = colors.primary,
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.other_language), fontSize = 13.sp)
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.editorBackground)
                            .padding(12.dp)
                    ) {
                        Text(stringResource(R.string.new_language), fontSize = 13.sp, color = colors.primary, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(8.dp))
                        com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                            value = newLangName,
                            onValueChange = { newLangName = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.language_name), color = colors.textSecondary, fontSize = 11.sp) },
                            placeholder = { Text(stringResource(R.string.language_name_hint), color = colors.textSecondary.copy(alpha = 0.5f)) },
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = colors.text),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.primary,
                                unfocusedBorderColor = colors.divider,
                                cursorColor = colors.primary,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                            value = newLangTool,
                            onValueChange = { newLangTool = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.tool_name), color = colors.textSecondary, fontSize = 11.sp) },
                            placeholder = { Text(stringResource(R.string.compiler_name_hint), color = colors.textSecondary.copy(alpha = 0.5f)) },
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = colors.text),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.primary,
                                unfocusedBorderColor = colors.divider,
                                cursorColor = colors.primary,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                            value = newLangExt,
                            onValueChange = { newLangExt = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.extension), color = colors.textSecondary, fontSize = 11.sp) },
                            placeholder = { Text(stringResource(R.string.extension_hint), color = colors.textSecondary.copy(alpha = 0.5f)) },
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = colors.text),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.primary,
                                unfocusedBorderColor = colors.divider,
                                cursorColor = colors.primary,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                            value = newLangFlags,
                            onValueChange = { newLangFlags = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.flags), color = colors.textSecondary, fontSize = 11.sp) },
                            placeholder = { Text(stringResource(R.string.flags_hint), color = colors.textSecondary.copy(alpha = 0.5f)) },
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = colors.text),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.primary,
                                unfocusedBorderColor = colors.divider,
                                cursorColor = colors.primary,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { showAddLang = false; newLangName = ""; newLangTool = ""; newLangExt = ""; newLangFlags = "" }) {
                                Text(stringResource(R.string.cancel), color = colors.textSecondary)
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    if (newLangName.isNotBlank()) {
                                        onAddCustomLanguage(newLangName, newLangTool, newLangExt, newLangFlags)
                                        newLangName = ""; newLangTool = ""; newLangExt = ""; newLangFlags = ""; showAddLang = false
                                    }
                                },
                                enabled = newLangName.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(stringResource(R.string.add), color = Color.White)
                            }
                        }
                    }
                }

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                SectionHeader(stringResource(R.string.linux_environment))
                Spacer(Modifier.height(8.dp))

                // Two taps: it overwrites files the user may have edited (copies are kept as .bak).
                var confirmConfigs by remember { mutableStateOf(false) }
                Button(
                    onClick = { if (confirmConfigs) { confirmConfigs = false; onResetLinuxConfigs() } else confirmConfigs = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (confirmConfigs) colors.primary else colors.primary.copy(alpha = 0.15f),
                        contentColor = if (confirmConfigs) Color.White else colors.primary,
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(if (confirmConfigs) R.string.reset_linux_configs_confirm else R.string.reset_linux_configs), fontSize = 13.sp)
                }
                Text(
                    stringResource(R.string.reset_linux_configs_desc),
                    fontSize = 11.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )

                Spacer(Modifier.height(8.dp))

                var confirmReset by remember { mutableStateOf(false) }
                if (!confirmReset) {
                    Button(
                        onClick = { confirmReset = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFB71C1C).copy(alpha = 0.15f),
                            contentColor = Color(0xFFEF5350),
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.reset_linux_environment), fontSize = 13.sp)
                    }
                } else {
                    Button(
                        onClick = { confirmReset = false; onResetLinuxEnvironment() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFB71C1C),
                            contentColor = Color.White,
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.reset_linux_environment_confirm), fontSize = 13.sp)
                    }
                }
                Text(
                    stringResource(R.string.reset_linux_environment_desc),
                    fontSize = 11.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )

                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 12.dp))

                Button(
                    onClick = onResetDefaults,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.textSecondary.copy(alpha = 0.2f),
                        contentColor = colors.text,
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.reset_default), fontSize = 13.sp)
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showDestructiveWarning) {
        AlertDialog(
            onDismissRequest = { showDestructiveWarning = false },
            title = {
                Text(
                    stringResource(R.string.destructive_warning_title),
                    color = Color(0xFFF85149),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
            },
            text = {
                Text(
                    stringResource(R.string.destructive_warning_text),
                    color = colors.text,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onBlockDestructiveCommandsChange(false)
                        showDestructiveWarning = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF85149)),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(stringResource(R.string.disable_protection), color = Color.White, fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDestructiveWarning = false }) {
                    Text(stringResource(R.string.cancel), color = colors.textSecondary)
                }
            },
            containerColor = colors.surface,
            shape = RoundedCornerShape(16.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfilesSection(
    savedProfiles: List<String>,
    activeProfile: String? = null,
    onSave: (String) -> Unit,
    onLoad: (String) -> Unit,
    onDelete: (String) -> Unit,
    colors: SlayerColors,
) {
    var profileName by remember { mutableStateOf("") }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.slayereditor.app.ui.editor.LockableOutlinedTextField(
            value = profileName,
            onValueChange = { profileName = it },
            singleLine = true,
            placeholder = { Text(stringResource(R.string.profile_name_placeholder), color = colors.textSecondary.copy(alpha = 0.5f), fontSize = 12.sp) },
            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = colors.text),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.divider,
                cursorColor = colors.primary,
            ),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = {
                if (profileName.isNotBlank()) {
                    onSave(profileName)
                    profileName = ""
                }
            },
            enabled = profileName.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
            shape = RoundedCornerShape(8.dp),
        ) {
            Text(stringResource(R.string.save), color = Color.White, fontSize = 12.sp)
        }
    }

    if (savedProfiles.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.saved_profiles), fontSize = 12.sp, color = colors.textSecondary)
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            savedProfiles.forEach { name ->
                val isActive = name == activeProfile
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isActive) colors.primary.copy(alpha = 0.15f) else Color.Transparent)
                        .border(1.dp, if (isActive) colors.primary else colors.divider, RoundedCornerShape(6.dp))
                        .clickable { onLoad(name) }
                        .padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, fontSize = 12.sp, color = if (isActive) colors.primary else colors.text.copy(alpha = 0.5f), fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal)
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = { onDelete(name) },
                        modifier = Modifier.size(20.dp),
                    ) {
                        Icon(Icons.Default.Delete, stringResource(R.string.delete), tint = Color(0xFFF85149), modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    val colors = SlayerTheme.colors
    Text(
        text = title,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = colors.primary,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun SettingRow(
    label: String,
    content: @Composable () -> Unit,
) {
    val colors = SlayerTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = colors.text,
        )
        Spacer(modifier = Modifier.weight(1f))
        content()
    }
}

@Composable
private fun SettingToggle(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val colors = SlayerTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = colors.text,
        )
        Spacer(modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.primary,
                checkedTrackColor = colors.primary.copy(alpha = 0.3f),
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.divider,
            ),
        )
    }
}

@Composable
private fun LanguageFlagField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    colors: SlayerColors,
    isKeyboardEnabled: Boolean,
    onRemove: (() -> Unit)? = null,
) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                fontSize = 12.sp,
                color = colors.textSecondary,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            if (onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(20.dp),
                ) {
                    Icon(
                        Icons.Default.Close,
                        stringResource(R.string.remove),
                        tint = Color(0xFFF85149),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        com.slayereditor.app.ui.editor.LockableOutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            placeholder = { Text(stringResource(R.string.no_flags), color = colors.textSecondary.copy(alpha = 0.5f)) },
            textStyle = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = colors.text,
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.divider,
                cursorColor = colors.primary,
            ),
            keyboardOptions = if (!isKeyboardEnabled) {
                KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                    capitalization = KeyboardCapitalization.None,
                    imeAction = ImeAction.Done,
                    platformImeOptions = PlatformImeOptions("nm,noMicrophoneKey,disablePersonalizedLearning")
                )
            } else {
                KeyboardOptions(imeAction = ImeAction.Done)
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun LanguageConfigSection(
    label: String,
    tool: String,
    extension: String,
    flags: String,
    execute: Boolean,
    showExecuteToggle: Boolean,
    onToolChange: (String) -> Unit,
    onExtensionChange: (String) -> Unit,
    onFlagsChange: (String) -> Unit,
    onExecuteChange: (Boolean) -> Unit,
    colors: SlayerColors,
    isKeyboardEnabled: Boolean,
    extraContent: @Composable () -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.editorBackground.copy(alpha = 0.5f))
                .clickable { expanded = !expanded }
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            Text(label, fontSize = 13.sp, color = colors.text, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text("$tool (.${extension})", fontSize = 11.sp, color = colors.textSecondary)
            Spacer(Modifier.width(8.dp))
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                null, tint = colors.textSecondary, modifier = Modifier.size(20.dp),
            )
        }
        if (expanded) {
            val kbOptions = if (!isKeyboardEnabled) {
                KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done,
                    platformImeOptions = PlatformImeOptions("nm,noMicrophoneKey,disablePersonalizedLearning"))
            } else KeyboardOptions(imeAction = ImeAction.Done)
            val tfColors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.primary, unfocusedBorderColor = colors.divider, cursorColor = colors.primary,
            )
            val tfStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = colors.text)
            com.slayereditor.app.ui.editor.LockableOutlinedTextField(value = tool, onValueChange = onToolChange, singleLine = true,
                label = { Text(stringResource(R.string.tool_name), color = colors.textSecondary, fontSize = 11.sp) },
                textStyle = tfStyle, colors = tfColors, keyboardOptions = kbOptions, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            com.slayereditor.app.ui.editor.LockableOutlinedTextField(value = extension, onValueChange = onExtensionChange, singleLine = true,
                label = { Text(stringResource(R.string.extension), color = colors.textSecondary, fontSize = 11.sp) },
                textStyle = tfStyle, colors = tfColors, keyboardOptions = kbOptions, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            com.slayereditor.app.ui.editor.LockableOutlinedTextField(value = flags, onValueChange = onFlagsChange, singleLine = true,
                label = { Text(stringResource(R.string.flags), color = colors.textSecondary, fontSize = 11.sp) },
                placeholder = { Text(stringResource(R.string.no_flags), color = colors.textSecondary.copy(alpha = 0.5f)) },
                textStyle = tfStyle, colors = tfColors, keyboardOptions = kbOptions, modifier = Modifier.fillMaxWidth())
            if (showExecuteToggle) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                ) {
                    Text(stringResource(R.string.execute_after_build), fontSize = 12.sp, color = colors.text, modifier = Modifier.weight(1f))
                    Switch(checked = execute, onCheckedChange = onExecuteChange,
                        colors = SwitchDefaults.colors(checkedTrackColor = colors.primary))
                }
            }
            extraContent()
        }
    }
}

@Composable
private fun CustomLanguageConfigSection(
    label: String,
    name: String,
    tool: String,
    extension: String,
    flags: String,
    compiled: Boolean,
    onNameChange: (String) -> Unit,
    onToolChange: (String) -> Unit,
    onExtensionChange: (String) -> Unit,
    onFlagsChange: (String) -> Unit,
    onCompiledChange: (Boolean) -> Unit,
    onRemove: () -> Unit,
    colors: SlayerColors,
    isKeyboardEnabled: Boolean,
    extraContent: @Composable () -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.editorBackground.copy(alpha = 0.5f))
                .clickable { expanded = !expanded }
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            Text(label, fontSize = 13.sp, color = colors.text, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text("$name (.${extension})", fontSize = 11.sp, color = colors.textSecondary)
            Spacer(Modifier.width(8.dp))
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                null, tint = colors.textSecondary, modifier = Modifier.size(20.dp),
            )
        }
        if (expanded) {
            val kbOptions = if (!isKeyboardEnabled) {
                KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done,
                    platformImeOptions = PlatformImeOptions("nm,noMicrophoneKey,disablePersonalizedLearning"))
            } else KeyboardOptions(imeAction = ImeAction.Done)
            val tfColors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.primary, unfocusedBorderColor = colors.divider, cursorColor = colors.primary,
            )
            val tfStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = colors.text)
            com.slayereditor.app.ui.editor.LockableOutlinedTextField(value = name, onValueChange = onNameChange, singleLine = true,
                label = { Text(stringResource(R.string.language_name), color = colors.textSecondary, fontSize = 11.sp) },
                textStyle = tfStyle, colors = tfColors, keyboardOptions = kbOptions, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            com.slayereditor.app.ui.editor.LockableOutlinedTextField(value = tool, onValueChange = onToolChange, singleLine = true,
                label = { Text(stringResource(R.string.tool_name), color = colors.textSecondary, fontSize = 11.sp) },
                placeholder = { Text(stringResource(R.string.tool_name_hint), color = colors.textSecondary.copy(alpha = 0.5f)) },
                textStyle = tfStyle, colors = tfColors, keyboardOptions = kbOptions, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            com.slayereditor.app.ui.editor.LockableOutlinedTextField(value = extension, onValueChange = onExtensionChange, singleLine = true,
                label = { Text(stringResource(R.string.extension), color = colors.textSecondary, fontSize = 11.sp) },
                textStyle = tfStyle, colors = tfColors, keyboardOptions = kbOptions, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            com.slayereditor.app.ui.editor.LockableOutlinedTextField(value = flags, onValueChange = onFlagsChange, singleLine = true,
                label = { Text(stringResource(R.string.flags), color = colors.textSecondary, fontSize = 11.sp) },
                placeholder = { Text(stringResource(R.string.no_flags), color = colors.textSecondary.copy(alpha = 0.5f)) },
                textStyle = tfStyle, colors = tfColors, keyboardOptions = kbOptions, modifier = Modifier.fillMaxWidth())
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                Text(stringResource(R.string.execute_after_build), fontSize = 12.sp, color = colors.text, modifier = Modifier.weight(1f))
                Switch(checked = compiled, onCheckedChange = onCompiledChange,
                    colors = SwitchDefaults.colors(checkedTrackColor = colors.primary))
            }
            extraContent()
        }
    }
}

@Composable
private fun toolbarItemLabel(item: com.slayereditor.app.data.ToolbarItem): String = when (item) {
    com.slayereditor.app.data.ToolbarItem.RUN -> stringResource(R.string.run)
    com.slayereditor.app.data.ToolbarItem.INTERACTIVE -> stringResource(R.string.interactive)
    com.slayereditor.app.data.ToolbarItem.FILES -> stringResource(R.string.files)
    com.slayereditor.app.data.ToolbarItem.EDIT -> stringResource(R.string.edit_tools)
    com.slayereditor.app.data.ToolbarItem.SAVE -> stringResource(R.string.save)
    com.slayereditor.app.data.ToolbarItem.SAVE_AS -> stringResource(R.string.save_as)
    com.slayereditor.app.data.ToolbarItem.UNDO -> stringResource(R.string.undo)
    com.slayereditor.app.data.ToolbarItem.REDO -> stringResource(R.string.redo)
    com.slayereditor.app.data.ToolbarItem.KEYBOARD_LOCK -> stringResource(R.string.toggle_keyboard)
    com.slayereditor.app.data.ToolbarItem.THEME -> stringResource(R.string.toggle_theme)
    com.slayereditor.app.data.ToolbarItem.SETTINGS -> stringResource(R.string.settings)
    com.slayereditor.app.data.ToolbarItem.ABOUT -> stringResource(R.string.help) + " / " + stringResource(R.string.about)
}

private fun toolbarItemIcon(item: com.slayereditor.app.data.ToolbarItem): ImageVector = when (item) {
    com.slayereditor.app.data.ToolbarItem.RUN -> Icons.Default.PlayArrow
    com.slayereditor.app.data.ToolbarItem.INTERACTIVE -> Icons.Default.Terminal
    com.slayereditor.app.data.ToolbarItem.FILES -> Icons.Default.Description
    com.slayereditor.app.data.ToolbarItem.EDIT -> Icons.Default.Edit
    com.slayereditor.app.data.ToolbarItem.SAVE -> Icons.Default.Save
    com.slayereditor.app.data.ToolbarItem.SAVE_AS -> Icons.Default.SaveAs
    com.slayereditor.app.data.ToolbarItem.UNDO -> Icons.AutoMirrored.Filled.Undo
    com.slayereditor.app.data.ToolbarItem.REDO -> Icons.AutoMirrored.Filled.Redo
    com.slayereditor.app.data.ToolbarItem.KEYBOARD_LOCK -> Icons.Default.Keyboard
    com.slayereditor.app.data.ToolbarItem.THEME -> Icons.Default.DarkMode
    com.slayereditor.app.data.ToolbarItem.SETTINGS -> Icons.Default.Settings
    com.slayereditor.app.data.ToolbarItem.ABOUT -> Icons.Default.Info
}

@Composable
private fun <T> ToolbarOrderEditor(
    order: List<T>,
    onOrderChange: (List<T>) -> Unit,
    colors: com.slayereditor.app.ui.theme.SlayerColors,
    leading: @Composable (T) -> Unit,
    label: @Composable (T) -> String,
) {
    val rowHeight = 48.dp
    val rowHeightPx = with(LocalDensity.current) { rowHeight.toPx() }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableStateOf(0f) }

    Column(modifier = Modifier.fillMaxWidth()) {
        order.forEachIndexed { index, item ->
            val isDragging = draggingIndex == index
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(rowHeight)
                    .then(if (isDragging) Modifier.zIndex(1f) else Modifier)
                    .graphicsLayer {
                        if (isDragging) translationY = dragOffsetY
                    }
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isDragging) colors.primary.copy(alpha = 0.15f) else Color.Transparent
                    )
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                leading(item)
                Spacer(Modifier.width(12.dp))
                Text(
                    label(item),
                    fontSize = 14.sp,
                    color = colors.text,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    Icons.Default.DragHandle,
                    stringResource(R.string.toolbar_order),
                    tint = if (isDragging) colors.primary else colors.textSecondary,
                    modifier = Modifier
                        .size(24.dp)
                        .pointerInput(order.size) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingIndex = index
                                    dragOffsetY = 0f
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOffsetY += amount.y
                                    val from = draggingIndex ?: return@detectDragGesturesAfterLongPress
                                    if (kotlin.math.abs(dragOffsetY) > rowHeightPx * 0.6f) {
                                        val dir = if (dragOffsetY > 0) 1 else -1
                                        val to = (from + dir).coerceIn(0, order.size - 1)
                                        if (to != from) {
                                            val list = order.toMutableList()
                                            val moved = list.removeAt(from)
                                            list.add(to, moved)
                                            onOrderChange(list)
                                            draggingIndex = to
                                            dragOffsetY -= dir * rowHeightPx
                                        }
                                    }
                                },
                                onDragEnd = { draggingIndex = null; dragOffsetY = 0f },
                                onDragCancel = { draggingIndex = null; dragOffsetY = 0f }
                            )
                        }
                )
            }
        }
    }
}

@Composable
private fun <T> ToolbarOverflowEditor(
    order: List<T>,
    overflow: Set<T>,
    onOverflowChange: (Set<T>) -> Unit,
    colors: com.slayereditor.app.ui.theme.SlayerColors,
    leading: @Composable (T) -> Unit,
    label: @Composable (T) -> String,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        order.forEach { item ->
            val inOverflow = item in overflow
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                leading(item)
                Spacer(Modifier.width(12.dp))
                Text(
                    label(item),
                    fontSize = 14.sp,
                    color = colors.text,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = inOverflow,
                    onCheckedChange = { checked ->
                        val next = overflow.toMutableSet()
                        if (checked) next.add(item) else next.remove(item)
                        onOverflowChange(next)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.surface,
                        checkedTrackColor = colors.primary,
                        uncheckedThumbColor = colors.textSecondary,
                        uncheckedTrackColor = colors.divider,
                        uncheckedBorderColor = colors.divider,
                    )
                )
            }
        }
    }
}

@Composable
private fun ToolbarItemIcon(icon: ImageVector, colors: com.slayereditor.app.ui.theme.SlayerColors) {
    Icon(icon, null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
}

/** Esc and Tab are text keys on the console bar, so they show as text here too. */
@Composable
private fun ConsoleItemLeading(item: ConsoleItem, colors: com.slayereditor.app.ui.theme.SlayerColors) {
    when (item) {
        ConsoleItem.ESC, ConsoleItem.TAB -> Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            Text(if (item == ConsoleItem.ESC) "Esc" else "Tab", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = colors.textSecondary, maxLines = 1)
        }
        ConsoleItem.STOP -> ToolbarItemIcon(Icons.Default.Stop, colors)
        ConsoleItem.CLEAR -> ToolbarItemIcon(Icons.Default.ClearAll, colors)
        ConsoleItem.PASTE -> ToolbarItemIcon(Icons.Default.ContentPaste, colors)
        ConsoleItem.COPY -> ToolbarItemIcon(Icons.Default.ContentCopy, colors)
    }
}

@Composable
private fun consoleItemLabel(item: ConsoleItem): String = when (item) {
    ConsoleItem.ESC -> stringResource(R.string.escape)
    ConsoleItem.TAB -> stringResource(R.string.key_tab)
    ConsoleItem.STOP -> stringResource(R.string.stop)
    ConsoleItem.CLEAR -> stringResource(R.string.clear_terminal)
    ConsoleItem.PASTE -> stringResource(R.string.paste)
    ConsoleItem.COPY -> stringResource(R.string.copy)
}

/**
 * One card for a toolbar's spacing: the "Auto" switch sits on the title line
 * and drives the slider below it, which is greyed out and shows the computed
 * value while automatic.
 */
@Composable
private fun SpacingSetting(
    label: String,
    auto: Boolean,
    value: Float,
    onAutoChange: (Boolean) -> Unit,
    onValueChange: (Float) -> Unit,
) {
    val colors = SlayerTheme.colors
    val autoDescription = stringResource(R.string.auto_spacing)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, colors.divider, RoundedCornerShape(10.dp))
            .padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = label, fontSize = 13.sp, color = colors.text, modifier = Modifier.weight(1f))
            Text(
                text = stringResource(R.string.auto),
                fontSize = 12.sp,
                color = if (auto) colors.primary else colors.textSecondary,
            )
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = auto,
                onCheckedChange = onAutoChange,
                modifier = Modifier.scale(0.8f).semantics { contentDescription = autoDescription },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.primary,
                    checkedTrackColor = colors.primary.copy(alpha = 0.3f),
                    uncheckedThumbColor = colors.textSecondary,
                    uncheckedTrackColor = colors.divider,
                    uncheckedBorderColor = colors.divider,
                ),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${(value * 100).roundToInt()}%",
                color = if (auto) colors.textSecondary else colors.primary,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.width(44.dp),
            )
            Slider(
                value = value,
                onValueChange = onValueChange,
                enabled = !auto,
                valueRange = 0.4f..1.5f,
                steps = 0, // continuous (no tick dots); the value is snapped by the view model
                colors = SliderDefaults.colors(
                    thumbColor = colors.primary,
                    activeTrackColor = colors.primary,
                    inactiveTrackColor = colors.divider,
                    disabledThumbColor = colors.textSecondary,
                    disabledActiveTrackColor = colors.textSecondary.copy(alpha = 0.5f),
                    disabledInactiveTrackColor = colors.divider,
                ),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Multiline editor for a language's new-file template. */
@Composable
private fun TemplateEditDialog(
    language: Language,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    isKeyboardEnabled: Boolean,
) {
    val colors = SlayerTheme.colors
    var text by remember(language) { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        KeyboardSuppressionProvider(hideKeyboard = !isKeyboardEnabled, hideAssistantBar = true) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .padding(20.dp)
            ) {
                Text(
                    stringResource(R.string.templates) + " — " + language.displayName,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.text,
                )
                Spacer(Modifier.height(12.dp))
                com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        fontSize = 13.sp,
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.divider,
                        cursorColor = colors.primary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 320.dp),
                )
                Spacer(Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.cancel), color = colors.textSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(text) },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(stringResource(R.string.save), color = Color.White)
                    }
                }
            }
        }
    }
}
