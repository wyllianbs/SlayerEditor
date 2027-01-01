package com.slayereditor.app.ui.install

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.slayereditor.app.R
import com.slayereditor.app.ui.theme.SlayerTheme

/** Language/tool names shown in the popup (proper names, not translated). */
private fun labelFor(id: String): String = when (id) {
    "c" -> "C"; "cpp" -> "C++"; "python" -> "Python 3"; "js" -> "JavaScript"
    // "LLVM tools" (llc/opt/lli) is the CLI toolset — not the "LLVM IR" (.ll) editor
    // language (that one is enabled by Clang). The long label keeps them distinct.
    "clang" -> "Clang"; "llvm" -> "LLVM tools (llc, opt, lli)"; "go" -> "Go"; "r" -> "R"; "kotlin" -> "Kotlin"; "rust" -> "Rust"
    else -> id
}

/**
 * Lets the user pick which languages/toolchains to install. Items already installed
 * are checked and locked. Picking a native compiler (Clang/Rust) forces its C
 * dependency on and locks it, with an inline note. Rust offers a minimal/full choice.
 */
@Composable
fun PackageManagerDialog(
    installed: Set<String>,
    isKeyboardEnabled: Boolean,
    onDismiss: () -> Unit,
    onInstall: (selected: Set<String>, rustFull: Boolean, jsNode: Boolean, manual: String) -> Unit,
) {
    val colors = SlayerTheme.colors
    val defaults = remember { InstallCatalog.options.filter { it.defaultChecked }.map { it.id }.toSet() }
    var selected by remember { mutableStateOf(InstallCatalog.withRequired(defaults + installed)) }
    var rustFull by remember { mutableStateOf(true) }
    var jsNode by remember { mutableStateOf(true) }
    var manual by remember { mutableStateOf("") }

    fun toggle(id: String) {
        if (id in installed) return                              // already installed: locked on
        if (id in selected) {
            if (InstallCatalog.isLockedBy(id, selected)) return  // a dependent needs it: can't remove
            selected = selected - id
        } else {
            selected = InstallCatalog.withRequired(selected + id)
        }
    }

    val checkboxColors = CheckboxDefaults.colors(
        checkedColor = colors.primary, uncheckedColor = colors.textSecondary, checkmarkColor = Color.White,
        disabledCheckedColor = colors.primary.copy(alpha = 0.5f), disabledUncheckedColor = colors.divider,
    )
    val hasNew = (InstallCatalog.withRequired(selected) - installed).isNotEmpty() || manual.isNotBlank()

    Dialog(onDismissRequest = onDismiss) {
      com.slayereditor.app.ui.editor.KeyboardSuppressionProvider(hideKeyboard = !isKeyboardEnabled, hideAssistantBar = true) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .padding(24.dp)
                .widthIn(max = 420.dp),
        ) {
            Text(stringResource(R.string.package_manager_title), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.text)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.package_manager_subtitle), fontSize = 12.sp, color = colors.textSecondary)
            Spacer(Modifier.height(8.dp))

            val allIds = InstallCatalog.options.map { it.id }.toSet()
            val selectableIds = allIds - installed
            val allSelected = selectableIds.all { it in selected }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = {
                    selected = if (allSelected) {
                        InstallCatalog.withRequired(installed + defaults)
                    } else {
                        InstallCatalog.withRequired(allIds)
                    }
                }) {
                    Text(
                        stringResource(if (allSelected) R.string.package_deselect_all else R.string.package_select_all),
                        color = colors.primary,
                        fontSize = 13.sp,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))

            // The list takes what is left once the title and buttons are laid out (up to
            // 360dp), so on a short screen (a tablet in landscape) it scrolls in less
            // space instead of pushing Cancel/Install off the dialog.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                for (opt in InstallCatalog.options) {
                    val id = opt.id
                    val isInstalled = id in installed
                    val checked = isInstalled || id in selected
                    val lockedByDep = InstallCatalog.isLockedBy(id, selected)
                    val enabled = !isInstalled && !lockedByDep

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .let { if (enabled) it.clickable { toggle(id) } else it }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = if (enabled) { _ -> toggle(id) } else null, enabled = enabled, colors = checkboxColors)
                        Spacer(Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(labelFor(id), color = colors.text, fontSize = 15.sp)
                            val hint = when (id) {
                                "rust" -> if (rustFull) InstallCatalog.RUST_FULL else InstallCatalog.RUST_MINIMAL
                                "js" -> if (jsNode) InstallCatalog.JS_NODE else InstallCatalog.JS_GJS
                                else -> opt.packages.joinToString(", ")
                            }
                            Text(hint, color = colors.textSecondary, fontSize = 11.sp)
                            val note = when {
                                isInstalled -> stringResource(R.string.package_installed)
                                lockedByDep -> stringResource(
                                    R.string.package_required_by,
                                    InstallCatalog.dependentsOf(id, selected).joinToString(", ") { labelFor(it) },
                                )
                                else -> null
                            }
                            if (note != null) Text(note, color = colors.primary, fontSize = 11.sp)
                        }
                    }

                    // Rust: minimal (rustc) vs full (rust-all), shown when Rust is selected.
                    if (id == "rust" && checked) {
                        Column(modifier = Modifier.padding(start = 40.dp, bottom = 4.dp)) {
                            RustVariantRow(stringResource(R.string.package_rust_minimal), selected = !rustFull, colors) { rustFull = false }
                            RustVariantRow(stringResource(R.string.package_rust_full), selected = rustFull, colors) { rustFull = true }
                        }
                    }
                    // JavaScript: gjs (no REPL) vs Node.js (enables the interactive console).
                    if (id == "js" && checked) {
                        Column(modifier = Modifier.padding(start = 40.dp, bottom = 4.dp)) {
                            RustVariantRow(stringResource(R.string.package_js_gjs), selected = !jsNode, colors) { jsNode = false }
                            RustVariantRow(stringResource(R.string.package_js_node), selected = jsNode, colors) { jsNode = true }
                        }
                    }
                }

                // Advanced: extra apt packages typed by hand (installed separately,
                // so a typo there doesn't break the selection above).
                Spacer(Modifier.height(8.dp))
                com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                    value = manual,
                    onValueChange = { manual = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.package_manual_label), color = colors.textSecondary) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.text, unfocusedTextColor = colors.text,
                        focusedBorderColor = colors.primary, unfocusedBorderColor = colors.divider, cursorColor = colors.primary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.package_manual_caveat), color = colors.textSecondary, fontSize = 11.sp)
            }

            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = colors.textSecondary) }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onInstall(selected, rustFull, jsNode, manual) },
                    enabled = hasNew,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, disabledContainerColor = colors.divider),
                    shape = RoundedCornerShape(8.dp),
                ) { Text(stringResource(R.string.package_install), color = if (hasNew) Color.White else colors.textSecondary) }
            }
        }
      }
    }
}

@Composable
private fun RustVariantRow(label: String, selected: Boolean, colors: com.slayereditor.app.ui.theme.SlayerColors, onSelect: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, onClick = onSelect).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect, colors = RadioButtonDefaults.colors(selectedColor = colors.primary, unselectedColor = colors.textSecondary))
        Text(label, color = colors.text, fontSize = 13.sp)
    }
}
