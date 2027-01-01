package com.slayereditor.app.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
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

/** Lists recently opened files (full paths), newest first; tap to reopen. */
@Composable
fun RecentFilesDialog(
    recent: List<String>,
    isKeyboardEnabled: Boolean,
    onOpen: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = SlayerTheme.colors
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(colors.surface).padding(24.dp).widthIn(max = 420.dp),
        ) {
            Text(stringResource(R.string.open_recent), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.text)
            Spacer(Modifier.height(12.dp))
            if (recent.isEmpty()) {
                Text(stringResource(R.string.recent_empty), fontSize = 13.sp, color = colors.textSecondary, modifier = Modifier.padding(8.dp))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(RoundedCornerShape(8.dp)).background(colors.background),
                ) {
                    items(recent) { path ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onOpen(path) }.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Description, null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(path.substringAfterLast('/'), color = colors.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(path.substringBeforeLast('/'), color = colors.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (recent.isNotEmpty()) {
                    TextButton(onClick = onClear) { Text(stringResource(R.string.recent_clear), color = colors.textSecondary) }
                    Spacer(Modifier.width(8.dp))
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = colors.textSecondary) }
            }
        }
    }
}
