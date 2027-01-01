package com.slayereditor.app.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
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

/**
 * Asks for a new folder's name and, like Save As, lets the user pick where it
 * goes in the same modal: a collapsible folder browser starting at [defaultPath].
 * [onCreate] gets the chosen parent path and the name.
 */
@Composable
fun NewFolderDialog(
    rootfsDir: File,
    defaultPath: String,
    isKeyboardEnabled: Boolean,
    onDismiss: () -> Unit,
    onCreate: (parentPath: String, name: String) -> Unit,
) {
    val colors = SlayerTheme.colors
    var name by remember { mutableStateOf("") }
    var showBrowser by remember { mutableStateOf(false) }
    var currentPath by remember { mutableStateOf(defaultPath) }

    Dialog(onDismissRequest = onDismiss) {
        KeyboardSuppressionProvider(hideKeyboard = !isKeyboardEnabled, hideAssistantBar = true) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .padding(24.dp)
                    .widthIn(max = 400.dp),
            ) {
                Text(
                    stringResource(R.string.new_folder),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.text,
                )

                Spacer(Modifier.height(16.dp))

                com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.new_folder_name), color = colors.textSecondary) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.divider,
                        cursorColor = colors.primary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                // Where it will be created (always visible), with a toggle to browse.
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.new_folder_location),
                    fontSize = 13.sp,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    currentPath,
                    fontSize = 12.sp,
                    color = colors.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (showBrowser) {
                    val realDir = File(rootfsDir, currentPath.removePrefix("/"))
                    val dirs = remember(currentPath) {
                        realDir.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name } ?: emptyList()
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.background),
                    ) {
                        if (currentPath != "/") {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { currentPath = currentPath.substringBeforeLast('/').ifEmpty { "/" } }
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
                                    .clickable { currentPath = currentPath.removeSuffix("/") + "/" + dir.name }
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

                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { showBrowser = !showBrowser }) {
                    Text(
                        if (showBrowser) stringResource(R.string.default_location) else stringResource(R.string.choose_location),
                        color = colors.primary,
                        fontSize = 13.sp,
                    )
                }

                Spacer(Modifier.height(12.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = colors.textSecondary) }
                    Spacer(Modifier.width(8.dp))
                    val canCreate = name.isNotBlank()
                    Button(
                        onClick = { if (canCreate) onCreate(currentPath, name.trim()) },
                        enabled = canCreate,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary, disabledContainerColor = colors.divider),
                        shape = RoundedCornerShape(8.dp),
                    ) { Text(stringResource(R.string.create), color = if (canCreate) Color.White else colors.textSecondary) }
                }
            }
        }
    }
}
