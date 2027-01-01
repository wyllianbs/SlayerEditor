package com.slayereditor.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slayereditor.app.R
import com.slayereditor.app.engine.lsp.LspConfig
import com.slayereditor.app.engine.lsp.LspInstallState
import com.slayereditor.app.engine.lsp.LspPreset
import com.slayereditor.app.engine.lsp.LspServerSpec
import com.slayereditor.app.ui.EditorUiState
import com.slayereditor.app.ui.theme.SlayerColors

/** What Settings needs from the ViewModel to configure language servers. */
data class LspSettingsActions(
    val presetsFor: (String) -> List<LspPreset> = { emptyList() },
    val serverFor: (String) -> LspServerSpec? = { null },
    val customKey: (String) -> String = { "custom:$it" },
    val onEnabledChange: (String, Boolean) -> Unit = { _, _ -> },
    val onPresetChange: (String, String) -> Unit = { _, _ -> },
    val onCustomChange: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    val onInitOptionsChange: (String, String) -> Unit = { _, _ -> },
    val onInstall: (String) -> Unit = {},
    val onCheck: (String) -> Unit = {},
    val onDismissInstall: () -> Unit = {},
    val onRequestRemove: (String) -> Unit = {},
    val onRemove: (String) -> Unit = {},
    val onDismissRemove: () -> Unit = {},
    val onAcceptSuggestion: () -> Unit = {},
    val onDismissSuggestion: () -> Unit = {},
    val initOptionsHint: (String, String) -> String = { _, _ -> "" },
)

/** The LSP part of a language's section: on/off, server choice, install status. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LspConfigBlock(
    key: String,
    state: EditorUiState,
    actions: LspSettingsActions,
    colors: SlayerColors,
    isKeyboardEnabled: Boolean,
) {
    val presets = actions.presetsFor(key)
    val config = state.lspConfigs[key] ?: LspConfig(preset = presets.firstOrNull()?.id ?: LspPreset.CUSTOM)
    val isCustom = if (presets.isEmpty()) true
        else config.preset == LspPreset.CUSTOM
    val selectedPreset = if (isCustom) null else LspPreset.byId(config.preset)?.takeIf { it in presets } ?: presets.firstOrNull()
    val spec = actions.serverFor(key)
    val installState = state.lspInstallStates[key]
    val running = key in state.lspRunning

    Spacer(Modifier.height(8.dp))
    HorizontalDivider(color = colors.divider.copy(alpha = 0.5f))
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.lsp_title), fontSize = 12.sp, color = colors.text, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Switch(
            checked = config.enabled,
            onCheckedChange = { actions.onEnabledChange(key, it) },
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.primary,
                checkedTrackColor = colors.primary.copy(alpha = 0.3f),
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.divider,
            ),
        )
    }
    if (!config.enabled) return

    if (state.lspSuggestKey == key) {
        val suggestPreset = presets.firstOrNull()
        if (suggestPreset != null) {
            AlertDialog(
                onDismissRequest = actions.onDismissSuggestion,
                containerColor = colors.surface,
                title = { Text(stringResource(R.string.lsp_suggest_title), color = colors.text) },
                text = { Text(stringResource(R.string.lsp_suggest_message, suggestPreset.label), color = colors.text, fontSize = 13.sp) },
                confirmButton = {
                    TextButton(onClick = actions.onAcceptSuggestion) {
                        Text(stringResource(R.string.lsp_suggest_accept), color = colors.primary, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = actions.onDismissSuggestion) {
                        Text(stringResource(R.string.lsp_suggest_dismiss), color = colors.textSecondary)
                    }
                },
            )
        }
    }

    // Refresh the install status whenever the chosen server changes.
    LaunchedEffect(key, config.preset, config.command) { actions.onCheck(key) }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        presets.forEach { preset ->
            LspChip(preset.label, selected = preset == selectedPreset, colors = colors) { actions.onPresetChange(key, preset.id) }
        }
        LspChip(stringResource(R.string.lsp_custom), selected = isCustom, colors = colors) { actions.onPresetChange(key, LspPreset.CUSTOM) }
    }
    Spacer(Modifier.height(6.dp))

    if (isCustom) {
        var command by remember(key) { mutableStateOf(config.command) }
        var install by remember(key) { mutableStateOf(config.installCommand) }
        var uninstall by remember(key) { mutableStateOf(config.uninstallCommand) }
        val kbOptions = if (!isKeyboardEnabled) {
            KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done,
                platformImeOptions = PlatformImeOptions("nm,noMicrophoneKey,disablePersonalizedLearning"))
        } else KeyboardOptions(imeAction = ImeAction.Done)
        val tfColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.primary, unfocusedBorderColor = colors.divider, cursorColor = colors.primary,
        )
        val tfStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = colors.text)
        com.slayereditor.app.ui.editor.LockableOutlinedTextField(
            value = command,
            onValueChange = { command = it; actions.onCustomChange(key, it, install, uninstall) },
            singleLine = true,
            label = { Text(stringResource(R.string.lsp_server_command), color = colors.textSecondary, fontSize = 11.sp) },
            placeholder = { Text(stringResource(R.string.lsp_server_command_hint), color = colors.textSecondary.copy(alpha = 0.5f)) },
            textStyle = tfStyle, colors = tfColors, keyboardOptions = kbOptions, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        com.slayereditor.app.ui.editor.LockableOutlinedTextField(
            value = install,
            onValueChange = { install = it; actions.onCustomChange(key, command, it, uninstall) },
            singleLine = true,
            label = { Text(stringResource(R.string.lsp_install_command), color = colors.textSecondary, fontSize = 11.sp) },
            placeholder = { Text(stringResource(R.string.lsp_install_command_hint), color = colors.textSecondary.copy(alpha = 0.5f)) },
            textStyle = tfStyle, colors = tfColors, keyboardOptions = kbOptions, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        com.slayereditor.app.ui.editor.LockableOutlinedTextField(
            value = uninstall,
            onValueChange = { uninstall = it; actions.onCustomChange(key, command, install, it) },
            singleLine = true,
            label = { Text(stringResource(R.string.lsp_uninstall_command), color = colors.textSecondary, fontSize = 11.sp) },
            placeholder = { Text(stringResource(R.string.lsp_uninstall_command_hint), color = colors.textSecondary.copy(alpha = 0.5f)) },
            textStyle = tfStyle, colors = tfColors, keyboardOptions = kbOptions, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
    } else if (selectedPreset != null) {
        Text(
            stringResource(R.string.lsp_installs, selectedPreset.installs),
            fontSize = 11.sp, color = colors.textSecondary, fontFamily = FontFamily.Monospace,
        )
        Spacer(Modifier.height(6.dp))
    }

    // Initialization options (JSON) — available for all server choices.
    var initOpts by remember(key) { mutableStateOf(config.initializationOptions) }
    val kbOpts = if (!isKeyboardEnabled) {
        KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.None,
            platformImeOptions = PlatformImeOptions("nm,noMicrophoneKey,disablePersonalizedLearning"))
    } else KeyboardOptions(imeAction = ImeAction.None)
    val jsonColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.primary, unfocusedBorderColor = colors.divider, cursorColor = colors.primary,
    )
    com.slayereditor.app.ui.editor.LockableOutlinedTextField(
        value = initOpts,
        onValueChange = { initOpts = it; actions.onInitOptionsChange(key, it) },
        label = { Text(stringResource(R.string.lsp_init_options), color = colors.textSecondary, fontSize = 11.sp) },
        placeholder = {
            val presetId = selectedPreset?.id ?: config.preset
            val hint = actions.initOptionsHint(key, presetId)
            Text(hint.ifEmpty { "{}" }, color = colors.textSecondary.copy(alpha = 0.5f))
        },
        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = colors.text),
        colors = jsonColors,
        keyboardOptions = kbOpts,
        minLines = 2,
        maxLines = 8,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(6.dp))

    if (spec == null) return
    val (statusText, statusColor) = when {
        running -> stringResource(R.string.lsp_state_running) to Color(0xFF3FB950)
        installState == LspInstallState.INSTALLED -> stringResource(R.string.lsp_state_installed) to Color(0xFF3FB950)
        installState == LspInstallState.INSTALLING -> stringResource(R.string.lsp_state_installing) to colors.primary
        installState == LspInstallState.REMOVING -> stringResource(R.string.lsp_state_removing) to colors.primary
        installState == LspInstallState.FAILED -> stringResource(R.string.lsp_state_failed) to Color(0xFFF85149)
        installState == LspInstallState.NOT_INSTALLED -> stringResource(R.string.lsp_state_not_installed) to Color(0xFFD29922)
        else -> stringResource(R.string.lsp_checking) to colors.textSecondary
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
        Spacer(Modifier.width(6.dp))
        Text(statusText, fontSize = 12.sp, color = colors.text, modifier = Modifier.weight(1f))
        val canInstall = spec.installCommand.isNotBlank() &&
            (installState == LspInstallState.NOT_INSTALLED || installState == LspInstallState.FAILED)
        if (canInstall) {
            Button(
                onClick = { actions.onInstall(key) },
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary.copy(alpha = 0.15f), contentColor = colors.primary),
                shape = RoundedCornerShape(8.dp),
            ) { Text(stringResource(R.string.lsp_install), fontSize = 12.sp) }
        }
        val canRemove = spec.uninstallCommand.isNotBlank() && installState == LspInstallState.INSTALLED
        if (canRemove) {
            Button(
                onClick = { actions.onRequestRemove(key) },
                colors = ButtonDefaults.buttonColors(containerColor = REMOVE_RED.copy(alpha = 0.15f), contentColor = REMOVE_RED),
                shape = RoundedCornerShape(8.dp),
            ) { Text(stringResource(R.string.lsp_remove), fontSize = 12.sp) }
        }
    }
    if (installState == LspInstallState.NOT_INSTALLED && spec.installCommand.isBlank()) {
        Text(stringResource(R.string.lsp_no_install_command, spec.binary), fontSize = 11.sp, color = colors.textSecondary)
    }
}

private val REMOVE_RED = Color(0xFFF85149)

/** Asks before removing a language server from Debian. */
@Composable
fun LspRemoveDialog(key: String, actions: LspSettingsActions, colors: SlayerColors) {
    val spec = actions.serverFor(key)
    if (spec == null || spec.uninstallCommand.isBlank()) {
        LaunchedEffect(key) { actions.onDismissRemove() }
        return
    }
    AlertDialog(
        onDismissRequest = actions.onDismissRemove,
        containerColor = colors.surface,
        title = { Text(stringResource(R.string.lsp_remove_title), color = colors.text) },
        text = {
            Column {
                Text(stringResource(R.string.lsp_remove_message, spec.binary), color = colors.text, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.lsp_install_command_label), color = colors.textSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    spec.uninstallCommand,
                    color = colors.text,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.editorBackground)
                        .padding(8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { actions.onRemove(key) }) {
                Text(stringResource(R.string.lsp_remove), color = REMOVE_RED, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = actions.onDismissRemove) {
                Text(stringResource(R.string.cancel), color = colors.textSecondary)
            }
        },
    )
}

@Composable
private fun LspChip(label: String, selected: Boolean, colors: SlayerColors, onClick: () -> Unit) {
    // Same look as the theme chips above in Settings.
    Text(
        text = label,
        fontSize = 11.sp,
        color = if (selected) colors.editorBackground else colors.text,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .then(
                if (selected) Modifier.background(colors.primary)
                else Modifier.border(1.dp, colors.divider, RoundedCornerShape(6.dp)),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** Asks before installing a language server (downloads packages into Debian). */
@Composable
fun LspInstallDialog(key: String, actions: LspSettingsActions, colors: SlayerColors) {
    val spec = actions.serverFor(key)
    if (spec == null) {
        LaunchedEffect(key) { actions.onDismissInstall() }
        return
    }
    AlertDialog(
        onDismissRequest = actions.onDismissInstall,
        containerColor = colors.surface,
        title = { Text(stringResource(R.string.lsp_install_title), color = colors.text) },
        text = {
            Column {
                Text(stringResource(R.string.lsp_install_message, spec.binary), color = colors.text, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.lsp_install_command_label), color = colors.textSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    spec.installCommand,
                    color = colors.text,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.editorBackground)
                        .padding(8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { actions.onInstall(key) }) {
                Text(stringResource(R.string.lsp_install), color = colors.primary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = actions.onDismissInstall) {
                Text(stringResource(R.string.cancel), color = colors.textSecondary)
            }
        },
    )
}
