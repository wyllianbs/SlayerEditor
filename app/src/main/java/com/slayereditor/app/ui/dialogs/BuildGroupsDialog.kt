package com.slayereditor.app.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.slayereditor.app.R
import com.slayereditor.app.ui.BuildGroup
import com.slayereditor.app.ui.editor.KeyboardSuppressionProvider
import com.slayereditor.app.ui.theme.SlayerTheme
import java.io.File

/**
 * Manage build groups: named sets of source files (full paths, possibly across
 * folders) compiled together. Files are added with a picker and their path can be
 * edited. When the file being run is in a group, Run uses only that group's files.
 */
@Composable
fun BuildGroupsDialog(
    groups: List<BuildGroup>,
    rootfsDir: File,
    browsePath: String,
    activeFilePath: String?,
    onSave: (name: String, files: List<String>) -> Unit,
    onDelete: (name: String) -> Unit,
    onDismiss: () -> Unit,
    isKeyboardEnabled: Boolean,
) {
    val colors = SlayerTheme.colors
    var groupName by remember { mutableStateOf("") }
    val files = remember { mutableStateListOf<String>() }
    var editingName by remember { mutableStateOf<String?>(null) }
    var showPicker by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { if (activeFilePath != null && files.isEmpty()) files.add(activeFilePath) }

    fun reset() { groupName = ""; files.clear(); editingName = null }
    fun loadForEdit(g: BuildGroup) { groupName = g.name; files.clear(); files.addAll(g.files); editingName = g.name }
    fun prootOf(f: File): String =
        "/" + (runCatching { f.relativeTo(rootfsDir).path }.getOrDefault(f.absolutePath)).trimStart('/')

    Dialog(onDismissRequest = onDismiss) {
        KeyboardSuppressionProvider(hideKeyboard = !isKeyboardEnabled, hideAssistantBar = true) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(stringResource(R.string.build_groups), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.text)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.build_groups_desc), fontSize = 12.sp, color = colors.textSecondary)
                Spacer(Modifier.height(12.dp))

                if (groups.isNotEmpty()) {
                    Text(stringResource(R.string.build_groups_existing), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colors.textSecondary)
                    Spacer(Modifier.height(4.dp))
                    groups.forEach { g ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { loadForEdit(g) }.padding(2.dp),
                            ) {
                                Text(g.name, fontSize = 13.sp, color = if (editingName == g.name) colors.primary else colors.text)
                                Text(g.files.joinToString("\n"), fontSize = 10.sp, color = colors.textSecondary, maxLines = 4)
                            }
                            IconButton(onClick = { loadForEdit(g) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Edit, stringResource(R.string.build_group_edit), tint = colors.primary, modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { if (editingName == g.name) reset(); onDelete(g.name) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, stringResource(R.string.remove), tint = Color(0xFFF85149), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    HorizontalDivider(color = colors.divider, modifier = Modifier.padding(vertical = 10.dp))
                }

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (editingName != null) stringResource(R.string.build_group_edit) else stringResource(R.string.build_groups_new),
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colors.textSecondary, modifier = Modifier.weight(1f),
                    )
                    if (editingName != null) TextButton(onClick = { reset() }) { Text(stringResource(R.string.cancel), color = colors.primary, fontSize = 12.sp) }
                }
                Spacer(Modifier.height(6.dp))
                val tfColors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.text, unfocusedTextColor = colors.text,
                    focusedBorderColor = colors.primary, unfocusedBorderColor = colors.divider, cursorColor = colors.primary,
                )
                com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                    value = groupName, onValueChange = { groupName = it },
                    label = { Text(stringResource(R.string.build_group_name), color = colors.textSecondary) },
                    singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    colors = tfColors, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))

                files.forEachIndexed { i, pathValue ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                            value = pathValue, onValueChange = { files[i] = it },
                            singleLine = true, textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = colors.text),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), colors = tfColors,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { files.removeAt(i) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, stringResource(R.string.remove), tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                TextButton(onClick = { showPicker = true }) {
                    Icon(Icons.Default.Add, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.build_group_add_file), color = colors.primary, fontSize = 13.sp)
                }

                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = colors.textSecondary) }
                    Spacer(Modifier.width(8.dp))
                    val selected = files.map { it.trim() }.filter { it.isNotEmpty() }
                    val canSave = groupName.isNotBlank() && selected.isNotEmpty()
                    Button(
                        onClick = {
                            val original = editingName
                            if (original != null && original != groupName.trim()) onDelete(original)
                            onSave(groupName.trim(), selected)
                            reset()
                        },
                        enabled = canSave,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary, disabledContainerColor = colors.divider),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(stringResource(R.string.save), color = if (canSave) Color.White else colors.textSecondary)
                    }
                }
            }
        }
    }

    if (showPicker) {
        FileBrowserDialog(
            rootfsDir = rootfsDir,
            initialPath = browsePath,
            onDismiss = { showPicker = false },
            onFileSelected = { f -> files.add(prootOf(f)); showPicker = false },
        )
    }
}
