package com.slayereditor.app.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.slayereditor.app.R
import com.slayereditor.app.ui.theme.SlayerTheme
import java.io.File

@Composable
fun FileBrowserDialog(
    rootfsDir: File,
    initialPath: String = "/root/SlayerEditor",
    onDismiss: () -> Unit,
    onFileSelected: (File) -> Unit,
    // When set, a "Use this folder" button appears and taps on folders only navigate.
    pickDirectory: Boolean = false,
    onDirectorySelected: (File) -> Unit = {},
    title: String? = null,
) {
    val colors = SlayerTheme.colors
    var currentPath by remember { mutableStateOf(initialPath) }

    val entries = remember(currentPath) {
        val dir = File(rootfsDir, currentPath.removePrefix("/"))
        if (dir.exists() && dir.isDirectory) {
            dir.listFiles()
                ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name })
                ?: emptyList()
        } else emptyList()
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .padding(24.dp)
                .widthIn(max = 400.dp)
        ) {
            Text(
                title ?: stringResource(if (pickDirectory) R.string.open_folder else R.string.open_file),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = colors.text,
            )

            Spacer(Modifier.height(8.dp))

            Text(
                currentPath,
                fontSize = 12.sp,
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 350.dp)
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
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Folder, null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("..", color = colors.text, fontSize = 14.sp)
                        }
                    }
                }
                items(entries) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (entry.isDirectory) {
                                    currentPath = currentPath.removeSuffix("/") + "/" + entry.name
                                } else if (!pickDirectory) {
                                    onFileSelected(entry)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (entry.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                            null,
                            tint = if (entry.isDirectory) colors.primary else colors.textSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            entry.name,
                            color = colors.text,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (entries.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.empty_folder),
                            color = colors.textSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel), color = colors.textSecondary)
                }
                if (pickDirectory) {
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onDirectorySelected(File(rootfsDir, currentPath.removePrefix("/"))) },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(stringResource(R.string.use_this_folder), color = androidx.compose.ui.graphics.Color.White)
                    }
                }
            }
        }
    }
}
