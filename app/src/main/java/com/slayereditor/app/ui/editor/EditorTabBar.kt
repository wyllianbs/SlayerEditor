package com.slayereditor.app.ui.editor

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.slayereditor.app.R
import com.slayereditor.app.data.EditorTab
import com.slayereditor.app.ui.theme.SlayerTheme

@Composable
fun EditorTabBar(
    tabs: List<EditorTab>,
    activeTabId: String?,
    onTabSelected: (String) -> Unit,
    onTabClosed: (String) -> Unit,
    onTabRenamed: (String, String) -> Unit,
    onTabReorder: (Int, Int) -> Unit = { _, _ -> },
    onTabShare: (String) -> Unit = {},
    onTabSaveAsTemplate: (String) -> Unit = {},
    onTabBuildGroups: (String) -> Unit = {},
    onTabMove: (String) -> Unit = {},
    onMenuClick: () -> Unit = {},
    onNewTab: () -> Unit,
    buttonScale: Float = 1f,
) {
    // The drag gesture outlives recompositions: it must see the tabs as they are now.
    val currentTabs by rememberUpdatedState(tabs)
    val currentReorder by rememberUpdatedState(onTabReorder)
    val colors = SlayerTheme.colors
    var renamingTab by remember { mutableStateOf<EditorTab?>(null) }
    var menuTabId by remember { mutableStateOf<String?>(null) }
    var draggingTabId by remember { mutableStateOf<String?>(null) }
    var dragOffsetX by remember { mutableStateOf(0f) }

    val tabHeight = (44 * buttonScale).dp
    val actionSize = (28 * buttonScale).dp
    val iconSize = (16 * buttonScale).dp
    val addBtnSize = (44 * buttonScale).dp
    val addIconSize = (22 * buttonScale).dp

    val topGap = (6 * buttonScale).dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(tabHeight + topGap)
            .background(colors.background)
            .padding(top = topGap)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onMenuClick,
                modifier = Modifier.size(addBtnSize)
            ) {
                Icon(Icons.Default.Menu, stringResource(R.string.menu), tint = colors.primary, modifier = Modifier.size(addIconSize))
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(rememberScrollState(), enabled = draggingTabId == null),
                verticalAlignment = Alignment.Bottom
            ) {
                tabs.forEach { tab -> key(tab.id) {
                    val isActive = tab.id == activeTabId
                    val isDragging = draggingTabId == tab.id

                    val tabShape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)
                    val dragScale by animateFloatAsState(if (isDragging) 1.1f else 1f, label = "drag")

                    Box(
                        modifier = Modifier
                            .padding(start = 2.dp, top = if (isActive) 0.dp else 5.dp)
                            .then(if (isActive || isDragging) Modifier.zIndex(if (isDragging) 2f else 1f) else Modifier)
                            .then(
                                if (isActive) Modifier.shadow(
                                    elevation = if (isDragging) 8.dp else 4.dp,
                                    shape = tabShape,
                                    clip = false
                                ) else Modifier
                            )
                            .graphicsLayer {
                                if (isDragging) {
                                    translationX = dragOffsetX
                                    scaleX = dragScale
                                    scaleY = dragScale
                                }
                            }
                            .clip(tabShape)
                            .background(
                                if (isActive) colors.surface
                                else colors.background
                            )
                            .pointerInput(tab.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingTabId = tab.id
                                        dragOffsetX = 0f
                                        onTabSelected(tab.id)
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetX += dragAmount.x
                                        val threshold = size.width.toFloat() * 0.6f
                                        if (kotlin.math.abs(dragOffsetX) > threshold) {
                                            val direction = if (dragOffsetX > 0) 1 else -1
                                            val now = currentTabs
                                            val currentIdx = now.indexOfFirst { it.id == tab.id }
                                            val targetIdx = (currentIdx + direction).coerceIn(0, now.size - 1)
                                            if (currentIdx >= 0 && currentIdx != targetIdx) {
                                                currentReorder(currentIdx, targetIdx)
                                                dragOffsetX -= direction * threshold
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        draggingTabId = null
                                        dragOffsetX = 0f
                                    },
                                    onDragCancel = {
                                        draggingTabId = null
                                        dragOffsetX = 0f
                                    }
                                )
                            }
                            .semantics { role = Role.Tab; selected = isActive; onClick { onTabSelected(tab.id); true } }
                            .pointerInput(tab.id) {
                                detectTapGestures(
                                    onTap = { onTabSelected(tab.id) }
                                )
                            }
                            .fillMaxHeight()
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(start = 10.dp)
                                .fillMaxHeight(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Leading "*" marks a file with unsaved edits, like most editors.
                            Text(
                                text = (if (tab.isModified) "*" else "") + tab.fileName,
                                color = if (isActive) colors.text else colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                            )
                            // Only the active tab shows actions; inactive tabs stay clean.
                            if (isActive) {
                                Spacer(modifier = Modifier.width(2.dp))
                                Box {
                                    TabActionIcon(
                                        icon = Icons.Default.MoreVert,
                                        description = stringResource(R.string.file_actions),
                                        tint = colors.textSecondary,
                                        onClick = { menuTabId = tab.id },
                                        tabId = tab.id,
                                        size = actionSize,
                                        iconSize = iconSize,
                                    )
                                    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(surface = colors.surface, surfaceContainer = colors.surface)) {
                                        DropdownMenu(
                                            expanded = menuTabId == tab.id,
                                            onDismissRequest = { menuTabId = null },
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.rename), color = colors.text) },
                                                leadingIcon = { Icon(Icons.Default.Edit, null, tint = colors.textSecondary) },
                                                onClick = { menuTabId = null; renamingTab = tab },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.share), color = colors.text) },
                                                leadingIcon = { Icon(Icons.Default.Share, null, tint = colors.textSecondary) },
                                                onClick = { menuTabId = null; onTabShare(tab.id) },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.save_as_template), color = colors.text) },
                                                leadingIcon = { Icon(Icons.Default.Bookmark, null, tint = colors.textSecondary) },
                                                onClick = { menuTabId = null; onTabSaveAsTemplate(tab.id) },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.move), color = colors.text) },
                                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null, tint = colors.textSecondary) },
                                                onClick = { menuTabId = null; onTabMove(tab.id) },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.build_groups), color = colors.text) },
                                                leadingIcon = { Icon(Icons.Default.Build, null, tint = colors.textSecondary) },
                                                onClick = { menuTabId = null; onTabBuildGroups(tab.id) },
                                            )
                                        }
                                    }
                                }
                                TabActionIcon(
                                    icon = Icons.Default.Close,
                                    description = stringResource(R.string.close),
                                    tint = colors.textSecondary,
                                    onClick = { onTabClosed(tab.id) },
                                    tabId = tab.id,
                                    size = actionSize,
                                    iconSize = iconSize,
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }

                        if (isActive) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(colors.primary)
                            )
                        }
                    }
                } }
            }

            IconButton(
                onClick = onNewTab,
                modifier = Modifier.size(addBtnSize)
            ) {
                Icon(Icons.Default.Add, stringResource(R.string.new_tab), tint = colors.primary, modifier = Modifier.size(addIconSize))
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.divider)
        )
    }

    if (renamingTab != null) {
        val tab = renamingTab!!
        var newName by remember(tab.id) { mutableStateOf(tab.fileName) }

        AlertDialog(
            onDismissRequest = { renamingTab = null },
            title = { Text(stringResource(R.string.rename_tab), color = colors.text) },
            text = {
                LockableOutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.divider,
                        cursorColor = colors.primary,
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = newName.trim()
                    if (trimmed.isNotEmpty() && trimmed != tab.fileName) {
                        onTabRenamed(tab.id, trimmed)
                    }
                    renamingTab = null
                }) {
                    Text(stringResource(R.string.rename), color = colors.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingTab = null }) {
                    Text(stringResource(R.string.cancel), color = colors.textSecondary)
                }
            },
            containerColor = colors.surface,
            shape = RoundedCornerShape(16.dp),
        )
    }
}

@Composable
private fun TabActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    tabId: String,
    size: androidx.compose.ui.unit.Dp = 28.dp,
    iconSize: androidx.compose.ui.unit.Dp = 16.dp,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    Box(
        modifier = Modifier
            .size(size)
            // A labeled button for TalkBack and Switch Access (the tap detector alone is not).
            .semantics(mergeDescendants = true) { role = Role.Button; onClick(description) { currentOnClick(); true } }
            .pointerInput(tabId) {
                detectTapGestures(onTap = { currentOnClick() })
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(iconSize))
    }
}
