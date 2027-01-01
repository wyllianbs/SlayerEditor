package com.slayereditor.app.ui.filetree

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slayereditor.app.R
import com.slayereditor.app.ui.theme.SlayerTheme
import java.io.File

private val LocalDeleteRed = androidx.compose.ui.graphics.Color(0xFFF85149)

@Composable
fun FileTreeDrawer(
    projectDir: File,
    refreshKey: Int,
    onFileOpen: (File) -> Unit,
    onFileDelete: (File) -> Unit,
    onFileShare: (File) -> Unit,
    onFileRename: (File, String) -> Unit = { _, _ -> },
    onFileMove: (File) -> Unit = {},
    onNewFolder: (File) -> Unit = {},
    buttonScale: Float = 1f,
    topInset: Dp = 0.dp,
) {
    val colors = SlayerTheme.colors
    // Current folder relative to the project root; navigating into subfolders.
    var subPath by remember(projectDir) { mutableStateOf("") }
    val currentDir = remember(projectDir, subPath) { File(projectDir, subPath) }
    val files = remember(currentDir, subPath, refreshKey) {
        currentDir.listFiles()?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() }) ?: emptyList()
    }
    var renamingFile by remember { mutableStateOf<File?>(null) }
    var menuFile by remember { mutableStateOf<File?>(null) }
    // Deleting is permanent (no trash), so it is confirmed first.
    var deletingFile by remember { mutableStateOf<File?>(null) }

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(300.dp)
    ) {
        // Transparent gap so the toolbar + tab bar above stay visible; the
        // drawer's own surface starts right below them.
        if (topInset > 0.dp) Spacer(modifier = Modifier.height(topInset))
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .background(colors.background)
                .padding(16.dp)
        ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.project_files), style = MaterialTheme.typography.titleMedium, color = colors.primary, modifier = Modifier.weight(1f))
            IconButton(onClick = { onNewFolder(currentDir) }) {
                Icon(Icons.Default.CreateNewFolder, stringResource(R.string.new_folder), tint = colors.primary)
            }
        }
        if (subPath.isNotEmpty()) {
            Text(subPath, color = colors.textSecondary, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
        }
        Spacer(modifier = Modifier.height(8.dp))

        val btnSz = (48 * buttonScale).dp
        val icnSz = (22 * buttonScale).dp
        LazyColumn {
            if (subPath.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable { subPath = subPath.substringBeforeLast('/', "") }
                            .padding(start = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = colors.textSecondary, modifier = Modifier.size(icnSz))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("..", color = colors.text, fontSize = 14.sp)
                    }
                }
            }
            items(files) { file ->
                val isDir = file.isDirectory
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { if (isDir) subPath = (if (subPath.isEmpty()) file.name else "$subPath/${file.name}") else onFileOpen(file) }
                        .padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (isDir) Icons.Default.Folder else Icons.Default.Description,
                        null, tint = if (isDir) colors.primary else colors.textSecondary, modifier = Modifier.size(icnSz),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(file.name, color = colors.text, fontSize = 14.sp, modifier = Modifier.weight(1f))

                    Box {
                        IconButton(onClick = { menuFile = file }, modifier = Modifier.size(btnSz)) {
                            Icon(Icons.Default.MoreVert, stringResource(R.string.file_actions), tint = colors.textSecondary, modifier = Modifier.size(icnSz))
                        }
                        MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(surface = colors.surface, surfaceContainer = colors.surface)) {
                            DropdownMenu(
                                expanded = menuFile == file,
                                onDismissRequest = { menuFile = null },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.rename), color = colors.text) },
                                    leadingIcon = { Icon(Icons.Default.Edit, null, tint = colors.textSecondary) },
                                    onClick = { menuFile = null; renamingFile = file },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.move), color = colors.text) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null, tint = colors.textSecondary) },
                                    onClick = { menuFile = null; onFileMove(file) },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (isDir) R.string.share_folder_zip else R.string.share), color = colors.text) },
                                    leadingIcon = { Icon(Icons.Default.Share, null, tint = colors.textSecondary) },
                                    onClick = { menuFile = null; onFileShare(file) },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.delete), color = LocalDeleteRed) },
                                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = LocalDeleteRed) },
                                    onClick = { menuFile = null; deletingFile = file },
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }

    deletingFile?.let { file ->
        val colors2 = SlayerTheme.colors
        val folder = file.isDirectory
        AlertDialog(
            onDismissRequest = { deletingFile = null },
            title = { Text(stringResource(R.string.delete_confirm_title, file.name), color = colors2.text) },
            text = {
                Text(
                    stringResource(if (folder) R.string.delete_confirm_folder else R.string.delete_confirm_file),
                    color = colors2.text,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deletingFile = null
                    onFileDelete(file)
                }) {
                    Text(stringResource(R.string.delete), color = LocalDeleteRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingFile = null }) {
                    Text(stringResource(R.string.cancel), color = colors2.textSecondary)
                }
            },
            containerColor = colors2.surface,
            shape = RoundedCornerShape(16.dp),
        )
    }

    if (renamingFile != null) {
        val file = renamingFile!!
        var newName by remember(file) { mutableStateOf(file.name) }
        val colors2 = SlayerTheme.colors

        AlertDialog(
            onDismissRequest = { renamingFile = null },
            title = { Text(stringResource(R.string.rename_file), color = colors2.text) },
            text = {
                com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors2.text,
                        unfocusedTextColor = colors2.text,
                        focusedBorderColor = colors2.primary,
                        unfocusedBorderColor = colors2.divider,
                        cursorColor = colors2.primary,
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = newName.trim()
                    if (trimmed.isNotEmpty() && trimmed != file.name) {
                        onFileRename(file, trimmed)
                    }
                    renamingFile = null
                }) {
                    Text(stringResource(R.string.rename), color = colors2.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingFile = null }) {
                    Text(stringResource(R.string.cancel), color = colors2.textSecondary)
                }
            },
            containerColor = colors2.surface,
            shape = RoundedCornerShape(16.dp),
        )
    }
}
