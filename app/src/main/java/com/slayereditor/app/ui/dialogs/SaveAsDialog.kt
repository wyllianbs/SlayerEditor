package com.slayereditor.app.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.slayereditor.app.R
import com.slayereditor.app.ui.editor.KeyboardSuppressionProvider
import com.slayereditor.app.ui.theme.SlayerTheme
import java.io.File

@Composable
fun SaveAsDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    isKeyboardEnabled: Boolean,
    rootfsDir: File? = null,
    defaultProotPath: String = "/root/SlayerEditor",
    onSaveToPath: ((path: String, fileName: String) -> Unit)? = null,
    /** True when saving [fileName] into [dir] (a proot path; null = the file's own folder) would replace another file. */
    wouldReplace: (dir: String?, fileName: String) -> Boolean = { _, _ -> false },
) {
    val colors = SlayerTheme.colors
    var fileName by remember { mutableStateOf(currentName) }
    var showBrowser by remember { mutableStateOf(false) }
    var currentPath by remember { mutableStateOf(defaultProotPath) }
    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    // The target the user was warned about; a second Save on the same target replaces it.
    var confirmedTarget by remember { mutableStateOf<String?>(null) }
    val target = (if (showBrowser) currentPath else "") + "|" + fileName.trim()

    Dialog(onDismissRequest = onDismiss) {
        KeyboardSuppressionProvider(
            hideKeyboard = !isKeyboardEnabled,
            hideAssistantBar = true
        ) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .padding(24.dp)
                    .widthIn(max = 400.dp)
            ) {
                Text(
                    stringResource(R.string.save_as_title),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.text
                )

                Spacer(Modifier.height(16.dp))

                com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text(stringResource(R.string.file_name), color = colors.textSecondary) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.divider,
                        cursorColor = colors.primary,
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (showBrowser && rootfsDir != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.save_location),
                        fontSize = 13.sp,
                        color = colors.textSecondary,
                    )
                    Spacer(Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            currentPath,
                            fontSize = 12.sp,
                            color = colors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { showNewFolder = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.CreateNewFolder, stringResource(R.string.new_folder), tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                        }
                    }

                    if (showNewFolder) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                                value = newFolderName,
                                onValueChange = { newFolderName = it },
                                label = { Text(stringResource(R.string.new_folder), color = colors.textSecondary) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = colors.text,
                                    unfocusedTextColor = colors.text,
                                    focusedBorderColor = colors.primary,
                                    unfocusedBorderColor = colors.divider,
                                    cursorColor = colors.primary,
                                ),
                            )
                            TextButton(onClick = {
                                // One plain folder name: "a/../.." would climb out of Debian.
                                val name = newFolderName.trim()
                                if (com.slayereditor.app.engine.FileOps.isValidName(name)) {
                                    val dir = File(rootfsDir, currentPath.removePrefix("/") + "/" + name)
                                    dir.mkdirs()
                                    currentPath = currentPath.removeSuffix("/") + "/" + name
                                    newFolderName = ""
                                    showNewFolder = false
                                }
                            }) {
                                Text(stringResource(R.string.create), color = colors.primary)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }

                    val realDir = File(rootfsDir, currentPath.removePrefix("/"))
                    val dirs = remember(currentPath) {
                        realDir.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name } ?: emptyList()
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.background)
                    ) {
                        if (currentPath != "/") {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            currentPath = currentPath.substringBeforeLast('/').ifEmpty { "/" }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Default.Folder, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("..", color = colors.text, fontSize = 14.sp)
                                }
                            }
                        }
                        items(dirs) { dir ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        currentPath = currentPath.removeSuffix("/") + "/" + dir.name
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Default.Folder, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(dir.name, color = colors.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                if (rootfsDir != null && onSaveToPath != null) {
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { showBrowser = !showBrowser }) {
                        Text(
                            if (showBrowser) stringResource(R.string.default_location) else stringResource(R.string.choose_location),
                            color = colors.primary,
                            fontSize = 13.sp,
                        )
                    }
                }

                if (confirmedTarget == target) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.file_exists_replace, fileName.trim()),
                        fontSize = 13.sp,
                        color = colors.ansiBrightRed,
                    )
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.cancel), color = colors.textSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val dir = if (showBrowser && onSaveToPath != null) currentPath else null
                            if (fileName.isNotBlank() && confirmedTarget != target && wouldReplace(dir, fileName.trim())) {
                                // First tap only warns: the file there would be lost.
                                confirmedTarget = target
                            } else if (fileName.isNotBlank()) {
                                if (showBrowser && onSaveToPath != null) {
                                    onSaveToPath(currentPath, fileName)
                                } else {
                                    onSave(fileName)
                                }
                            }
                        },
                        enabled = fileName.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            disabledContainerColor = colors.divider
                        ),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            stringResource(if (confirmedTarget == target) R.string.replace_one else R.string.save),
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }
}
