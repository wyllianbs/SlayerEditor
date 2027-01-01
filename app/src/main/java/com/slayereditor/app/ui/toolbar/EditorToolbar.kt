package com.slayereditor.app.ui.toolbar

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slayereditor.app.R
import com.slayereditor.app.data.ToolbarItem
import com.slayereditor.app.ui.theme.SlayerTheme
import com.slayereditor.app.ui.theme.actionGreen
import com.slayereditor.app.ui.theme.actionRed

/** A trailing shortcut hint for a DropdownMenuItem. */
@Composable
private fun ShortcutHint(shortcut: String?, colors: com.slayereditor.app.ui.theme.SlayerColors) {
    if (shortcut != null) {
        Text(shortcut, fontSize = 11.sp, color = colors.textSecondary.copy(alpha = 0.6f), textAlign = TextAlign.End)
    }
}

/** Everything the toolbar needs to render one action, in either place. */
private data class ToolbarAction(
    val icon: ImageVector,
    val label: String,
    val tint: Color,
    val onClick: () -> Unit,
)

@Composable
fun EditorToolbar(
    isDarkTheme: Boolean,
    onUndoClick: () -> Unit,
    onRedoClick: () -> Unit,
    onFindClick: () -> Unit = {},
    onReplaceClick: () -> Unit = {},
    onCutClick: () -> Unit = {},
    onCopyClick: () -> Unit = {},
    onPasteClick: () -> Unit = {},
    onSelectAllClick: () -> Unit = {},
    onFormatClick: () -> Unit = {},
    isLspEnabled: Boolean = false,
    onToggleLsp: () -> Unit = {},
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onRunClick: () -> Unit,
    onInteractiveClick: () -> Unit,
    onSaveClick: () -> Unit,
    onSaveAsClick: () -> Unit,
    onOpenFileClick: () -> Unit = {},
    onOpenFolderClick: () -> Unit = {},
    onNewFileClick: () -> Unit = {},
    onNewFolderClick: () -> Unit = {},
    onOpenRecentClick: () -> Unit = {},
    onMoveFileClick: () -> Unit = {},
    onCloseFileClick: () -> Unit = {},
    onSettingsClick: () -> Unit,
    isScreenKeyboardLocked: Boolean = false,
    onScreenKeyboardLockToggle: () -> Unit = {},
    onAboutClick: () -> Unit,
    onHelpClick: () -> Unit = {},
    onThemeToggle: () -> Unit,
    order: List<ToolbarItem> = ToolbarItem.DEFAULT,
    overflow: Set<ToolbarItem> = ToolbarItem.DEFAULT_OVERFLOW,
    spacing: Float = 1f,
    uiScale: Float = 1f,
    buttonScale: Float = 1f,
    spacerMin: Float = 0f,
    spacingAuto: Boolean = true,
    onEffectiveSpacing: (Float) -> Unit = {},
) {
    val colors = SlayerTheme.colors
    val scale = uiScale * buttonScale
    val sz = (44 * scale).dp
    val iconSz = (20 * scale).dp
    var overflowOpen by remember { mutableStateOf(false) }

    // Resolve labels here (Composable context); actionFor stays non-composable.
    val labels = mapOf(
        ToolbarItem.RUN to stringResource(R.string.run),
        ToolbarItem.INTERACTIVE to stringResource(R.string.interactive),
        ToolbarItem.FILES to stringResource(R.string.files),
        ToolbarItem.SAVE to stringResource(R.string.save),
        ToolbarItem.SAVE_AS to stringResource(R.string.save_as),
        ToolbarItem.EDIT to stringResource(R.string.edit_tools),
        ToolbarItem.UNDO to stringResource(R.string.undo),
        ToolbarItem.REDO to stringResource(R.string.redo),
        ToolbarItem.KEYBOARD_LOCK to stringResource(R.string.toggle_keyboard),
        ToolbarItem.THEME to stringResource(R.string.toggle_theme),
        ToolbarItem.SETTINGS to stringResource(R.string.settings),
        ToolbarItem.ABOUT to stringResource(R.string.help) + " / " + stringResource(R.string.about),
    )
    val moreLabel = stringResource(R.string.more)
    val newFileLabel = stringResource(R.string.new_file_title)
    val openFileLabel = stringResource(R.string.open_file)
    val openFolderLabel = stringResource(R.string.open_folder)
    val newFolderLabel = stringResource(R.string.new_folder)
    val openRecentLabel = stringResource(R.string.open_recent)
    val moveFileLabel = stringResource(R.string.move)
    val closeFileLabel = stringResource(R.string.close_file)
    val saveLabel = stringResource(R.string.save)
    val saveAsLabel = stringResource(R.string.save_as)
    var filesMenuOpen by remember { mutableStateOf(false) }
    var infoMenuOpen by remember { mutableStateOf(false) }
    var editMenuOpen by remember { mutableStateOf(false) }
    val helpLabel = stringResource(R.string.help)
    val aboutLabel = stringResource(R.string.about)
    val undoLabel = stringResource(R.string.undo)
    val redoLabel = stringResource(R.string.redo)
    val findLabel = stringResource(R.string.find)
    val replaceLabel = stringResource(R.string.find_replace)
    val cutLabel = stringResource(R.string.cut)
    val copyLabel = stringResource(R.string.copy)
    val pasteLabel = stringResource(R.string.paste)
    val selectAllLabel = stringResource(R.string.select_all)

    val runGreen = remember(colors) { colors.actionGreen() }
    val lockRed = remember(colors) { colors.actionRed() }

    fun actionFor(item: ToolbarItem): ToolbarAction = when (item) {
        ToolbarItem.RUN -> ToolbarAction(Icons.Default.PlayArrow, labels.getValue(item), runGreen, onRunClick)
        ToolbarItem.INTERACTIVE -> ToolbarAction(Icons.Default.Terminal, labels.getValue(item), colors.textSecondary, onInteractiveClick)
        ToolbarItem.FILES -> ToolbarAction(Icons.Default.Folder, labels.getValue(item), colors.textSecondary) { filesMenuOpen = true }
        ToolbarItem.EDIT -> ToolbarAction(Icons.Default.Edit, labels.getValue(item), colors.textSecondary) { editMenuOpen = true }
        ToolbarItem.SAVE -> ToolbarAction(Icons.Default.Save, labels.getValue(item), colors.textSecondary, onSaveClick)
        ToolbarItem.SAVE_AS -> ToolbarAction(Icons.Default.SaveAs, labels.getValue(item), colors.textSecondary, onSaveAsClick)
        ToolbarItem.UNDO -> ToolbarAction(Icons.AutoMirrored.Filled.Undo, labels.getValue(item), colors.textSecondary, onUndoClick)
        ToolbarItem.REDO -> ToolbarAction(Icons.AutoMirrored.Filled.Redo, labels.getValue(item), colors.textSecondary, onRedoClick)
        ToolbarItem.KEYBOARD_LOCK -> ToolbarAction(
            if (isScreenKeyboardLocked) Icons.Default.KeyboardHide else Icons.Default.Keyboard,
            labels.getValue(item),
            if (isScreenKeyboardLocked) lockRed else runGreen, onScreenKeyboardLockToggle
        )
        ToolbarItem.THEME -> ToolbarAction(
            if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
            labels.getValue(item), colors.textSecondary, onThemeToggle
        )
        ToolbarItem.SETTINGS -> ToolbarAction(Icons.Default.Settings, labels.getValue(item), colors.textSecondary, onSettingsClick)
        ToolbarItem.ABOUT -> ToolbarAction(Icons.Default.Info, labels.getValue(item), colors.textSecondary) { infoMenuOpen = true }
    }

    // Left group items (always visible, never overflow).
    val leftItems = listOf(ToolbarItem.RUN, ToolbarItem.INTERACTIVE)
    val rightOrder = order.filter { it !in leftItems }
    val hPad = 2.dp

    BoxWithConstraints(modifier = Modifier.fillMaxWidth().background(colors.surface)) {
        // Available content width after padding.
        val avail = (maxWidth - hPad * 2).value
        // Automatic spacing: the widest spacing (90–100%) that fits every button,
        // recomputed whenever the width changes (rotation, split screen...).
        val gapCount = (leftItems.size - 1).coerceAtLeast(0) + (rightOrder.size - 1).coerceAtLeast(0)
        val effSpacing = if (spacingAuto) {
            autoSpacing(avail, spacerMin, 44 * scale * (leftItems.size + rightOrder.size) + 2 * buttonScale * gapCount)
        } else spacing
        LaunchedEffect(effSpacing) { onEffectiveSpacing(effSpacing) }
        val btnW = (44 * scale * effSpacing).dp
        val gap = (2 * buttonScale * effSpacing).dp
        val bw = btnW.value
        val g = gap.value
        // Width needed to show every button (left group + right group + gaps).
        val leftNeeded = leftItems.size * bw + (leftItems.size - 1).coerceAtLeast(0) * g
        val rightNeeded = rightOrder.size * bw + (rightOrder.size - 1).coerceAtLeast(0) * g
        // The spacer between the groups stretches, but never below spacerMin (Settings).
        val sp = spacerMin
        val allFit = (leftNeeded + sp + rightNeeded) <= avail

        // Overflow applies to the right group only; left group never collapses.
        val effectiveOverflow: Set<ToolbarItem> = if (allFit) {
            emptySet()
        } else {
            // How many right-side buttons fit next to the left group + ⋮?
            val fixedLeft = leftNeeded + sp  // left group + minimum spacer
            val moreBtn = bw                 // ⋮ button
            val rightAvail = avail - fixedLeft - moreBtn
            val rightSlots = if (rightAvail > 0) ((rightAvail + g) / (bw + g)).toInt() else 0
            collapsedItems(rightOrder, overflow, rightSlots)
        }
        val overflowItemsList = rightOrder.filter { it in effectiveOverflow }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = hPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left group: Run + Interactive, equally spaced
            Row(
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                leftItems.forEach { item ->
                    val a = actionFor(item)
                    ToolBtn(a.icon, a.label, a.tint, sz, btnW, iconSz, a.onClick)
                }
            }

            Spacer(Modifier.weight(1f).widthIn(min = spacerMin.dp))

            // Right group: equally spaced
            Row(
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                rightOrder.forEach { item ->
                    if (item in effectiveOverflow) {
                        if (item == rightOrder.firstOrNull { it in effectiveOverflow } && overflowItemsList.isNotEmpty()) {
                            Box {
                                ToolBtn(Icons.Default.MoreVert, moreLabel, colors.textSecondary, sz, btnW, iconSz) {
                                    overflowOpen = true
                                }
                                MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(surface = colors.surface, surfaceContainer = colors.surface)) {
                                    DropdownMenu(
                                        expanded = overflowOpen,
                                        onDismissRequest = { overflowOpen = false },
                                    ) {
                                        overflowItemsList.forEach { oItem ->
                                            if (oItem == ToolbarItem.ABOUT) {
                                                DropdownMenuItem(
                                                    text = { Text(helpLabel, color = colors.text) },
                                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.HelpOutline, null, tint = colors.textSecondary) },
                                                    onClick = { overflowOpen = false; onHelpClick() },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(aboutLabel, color = colors.text) },
                                                    leadingIcon = { Icon(Icons.Default.Info, null, tint = colors.textSecondary) },
                                                    onClick = { overflowOpen = false; onAboutClick() },
                                                )
                                                return@forEach
                                            }
                                            // Its submenu is anchored to the bar button, which is not
                                            // shown when collapsed: list the file actions here instead.
                                            if (oItem == ToolbarItem.EDIT) {
                                                EditMenuItems(
                                                    colors = colors,
                                                    canUndo = canUndo, canRedo = canRedo,
                                                    undoLabel = undoLabel, redoLabel = redoLabel,
                                                    findLabel = findLabel, replaceLabel = replaceLabel,
                                                    cutLabel = cutLabel, copyLabel = copyLabel,
                                                    pasteLabel = pasteLabel, selectAllLabel = selectAllLabel,
                                                    onUndo = onUndoClick, onRedo = onRedoClick,
                                                    onFind = onFindClick, onReplace = onReplaceClick,
                                                    onCut = onCutClick, onCopy = onCopyClick,
                                                    onPaste = onPasteClick, onSelectAll = onSelectAllClick,
                                                    formatLabel = stringResource(R.string.format_document),
                                                    onFormat = { overflowOpen = false; onFormatClick() },
                                                    lspLabel = stringResource(R.string.toggle_lsp),
                                                    isLspEnabled = isLspEnabled,
                                                    onToggleLsp = { overflowOpen = false; onToggleLsp() },
                                                    onClose = { overflowOpen = false },
                                                    showShortcuts = isScreenKeyboardLocked,
                                                )
                                                return@forEach
                                            }
                                            if (oItem == ToolbarItem.FILES) {
                                                val sk = if (isScreenKeyboardLocked) "Ctrl+" else null
                                                data class FileItem(val label: String, val icon: ImageVector, val onClick: () -> Unit, val shortcut: String?)
                                                listOf(
                                                    FileItem(newFileLabel, Icons.AutoMirrored.Filled.NoteAdd, onNewFileClick, sk?.let { "${it}N" }),
                                                    FileItem(openFileLabel, Icons.AutoMirrored.Filled.InsertDriveFile, onOpenFileClick, sk?.let { "${it}O" }),
                                                    FileItem(openFolderLabel, Icons.Default.FolderOpen, onOpenFolderClick, sk?.let { "Ctrl+Shift+O" }),
                                                    FileItem(openRecentLabel, Icons.Default.History, onOpenRecentClick, sk?.let { "${it}E" }),
                                                    FileItem(newFolderLabel, Icons.Default.CreateNewFolder, onNewFolderClick, null),
                                                    FileItem(moveFileLabel, Icons.AutoMirrored.Filled.DriveFileMove, onMoveFileClick, null),
                                                    FileItem(closeFileLabel, Icons.Default.Close, onCloseFileClick, sk?.let { "${it}W" }),
                                                    FileItem(saveLabel, Icons.Default.Save, onSaveClick, sk?.let { "${it}S" }),
                                                    FileItem(saveAsLabel, Icons.Default.SaveAs, onSaveAsClick, sk?.let { "Ctrl+Shift+S" }),
                                                ).forEach { fi ->
                                                    DropdownMenuItem(
                                                        text = { Text(fi.label, color = colors.text) },
                                                        leadingIcon = { Icon(fi.icon, null, tint = colors.textSecondary) },
                                                        trailingIcon = { ShortcutHint(fi.shortcut, colors) },
                                                        onClick = { overflowOpen = false; fi.onClick() },
                                                    )
                                                }
                                                return@forEach
                                            }
                                            val a = actionFor(oItem)
                                            val oShortcut = if (isScreenKeyboardLocked) when (oItem) {
                                                ToolbarItem.RUN -> "Ctrl+R"
                                                ToolbarItem.INTERACTIVE -> "Ctrl+Shift+R"
                                                ToolbarItem.KEYBOARD_LOCK -> "Ctrl+K"
                                                ToolbarItem.THEME -> "Ctrl+T"
                                                ToolbarItem.SETTINGS -> "Ctrl+,"
                                                ToolbarItem.SAVE -> "Ctrl+S"
                                                ToolbarItem.SAVE_AS -> "Ctrl+Shift+S"
                                                else -> null
                                            } else null
                                            DropdownMenuItem(
                                                text = { Text(a.label, color = colors.text) },
                                                leadingIcon = { Icon(a.icon, null, tint = a.tint) },
                                                trailingIcon = { ShortcutHint(oShortcut, colors) },
                                                onClick = { overflowOpen = false; a.onClick() },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val a = actionFor(item)
                        if (item == ToolbarItem.FILES) {
                            Box {
                                ToolBtn(a.icon, a.label, a.tint, sz, btnW, iconSz, a.onClick)
                                MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(surface = colors.surface, surfaceContainer = colors.surface)) {
                                    DropdownMenu(
                                        expanded = filesMenuOpen,
                                        onDismissRequest = { filesMenuOpen = false },
                                    ) {
                                        val sk = if (isScreenKeyboardLocked) "Ctrl+" else null
                                        DropdownMenuItem(
                                            text = { Text(newFileLabel, color = colors.text) },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.NoteAdd, null, tint = colors.textSecondary) },
                                            trailingIcon = { ShortcutHint(sk?.let { "${it}N" }, colors) },
                                            onClick = { filesMenuOpen = false; onNewFileClick() },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(openFileLabel, color = colors.text) },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = colors.textSecondary) },
                                            trailingIcon = { ShortcutHint(sk?.let { "${it}O" }, colors) },
                                            onClick = { filesMenuOpen = false; onOpenFileClick() },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(openFolderLabel, color = colors.text) },
                                            leadingIcon = { Icon(Icons.Default.FolderOpen, null, tint = colors.textSecondary) },
                                            trailingIcon = { ShortcutHint(sk?.let { "Ctrl+Shift+O" }, colors) },
                                            onClick = { filesMenuOpen = false; onOpenFolderClick() },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(openRecentLabel, color = colors.text) },
                                            leadingIcon = { Icon(Icons.Default.History, null, tint = colors.textSecondary) },
                                            trailingIcon = { ShortcutHint(sk?.let { "${it}E" }, colors) },
                                            onClick = { filesMenuOpen = false; onOpenRecentClick() },
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(newFolderLabel, color = colors.text) },
                                            leadingIcon = { Icon(Icons.Default.CreateNewFolder, null, tint = colors.textSecondary) },
                                            onClick = { filesMenuOpen = false; onNewFolderClick() },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(moveFileLabel, color = colors.text) },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null, tint = colors.textSecondary) },
                                            onClick = { filesMenuOpen = false; onMoveFileClick() },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(closeFileLabel, color = colors.text) },
                                            leadingIcon = { Icon(Icons.Default.Close, null, tint = colors.textSecondary) },
                                            trailingIcon = { ShortcutHint(sk?.let { "${it}W" }, colors) },
                                            onClick = { filesMenuOpen = false; onCloseFileClick() },
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(saveLabel, color = colors.text) },
                                            leadingIcon = { Icon(Icons.Default.Save, null, tint = colors.textSecondary) },
                                            trailingIcon = { ShortcutHint(sk?.let { "${it}S" }, colors) },
                                            onClick = { filesMenuOpen = false; onSaveClick() },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(saveAsLabel, color = colors.text) },
                                            leadingIcon = { Icon(Icons.Default.SaveAs, null, tint = colors.textSecondary) },
                                            trailingIcon = { ShortcutHint(sk?.let { "Ctrl+Shift+S" }, colors) },
                                            onClick = { filesMenuOpen = false; onSaveAsClick() },
                                        )
                                    }
                                }
                            }
                        } else if (item == ToolbarItem.EDIT) {
                            Box {
                                ToolBtn(a.icon, a.label, a.tint, sz, btnW, iconSz, a.onClick)
                                MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(surface = colors.surface, surfaceContainer = colors.surface)) {
                                    DropdownMenu(
                                        expanded = editMenuOpen,
                                        onDismissRequest = { editMenuOpen = false },
                                    ) {
                                        EditMenuItems(
                                            colors = colors,
                                            canUndo = canUndo, canRedo = canRedo,
                                            undoLabel = undoLabel, redoLabel = redoLabel,
                                            findLabel = findLabel, replaceLabel = replaceLabel,
                                            cutLabel = cutLabel, copyLabel = copyLabel,
                                            pasteLabel = pasteLabel, selectAllLabel = selectAllLabel,
                                            onUndo = onUndoClick, onRedo = onRedoClick,
                                            onFind = onFindClick, onReplace = onReplaceClick,
                                            onCut = onCutClick, onCopy = onCopyClick,
                                            onPaste = onPasteClick, onSelectAll = onSelectAllClick,
                                            formatLabel = stringResource(R.string.format_document),
                                            onFormat = { editMenuOpen = false; onFormatClick() },
                                            lspLabel = stringResource(R.string.toggle_lsp),
                                            isLspEnabled = isLspEnabled,
                                            onToggleLsp = { editMenuOpen = false; onToggleLsp() },
                                            onClose = { editMenuOpen = false },
                                            showShortcuts = isScreenKeyboardLocked,
                                        )
                                    }
                                }
                            }
                        } else if (item == ToolbarItem.ABOUT) {
                            Box {
                                ToolBtn(a.icon, a.label, a.tint, sz, btnW, iconSz, a.onClick)
                                MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(surface = colors.surface, surfaceContainer = colors.surface)) {
                                    DropdownMenu(
                                        expanded = infoMenuOpen,
                                        onDismissRequest = { infoMenuOpen = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(helpLabel, color = colors.text) },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.HelpOutline, null, tint = colors.textSecondary) },
                                            onClick = { infoMenuOpen = false; onHelpClick() },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(aboutLabel, color = colors.text) },
                                            leadingIcon = { Icon(Icons.Default.Info, null, tint = colors.textSecondary) },
                                            onClick = { infoMenuOpen = false; onAboutClick() },
                                        )
                                    }
                                }
                            }
                        } else {
                            ToolBtn(a.icon, a.label, a.tint, sz, btnW, iconSz, a.onClick)
                        }
                    }
                }
            }
        }
    }
}

/** Undo / Redo / Find / Find & Replace, shown in the Edit-group menu (on the bar or in overflow). */
@Composable
private fun EditMenuItems(
    colors: com.slayereditor.app.ui.theme.SlayerColors,
    canUndo: Boolean,
    canRedo: Boolean,
    undoLabel: String,
    redoLabel: String,
    findLabel: String,
    replaceLabel: String,
    cutLabel: String,
    copyLabel: String,
    pasteLabel: String,
    selectAllLabel: String,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onFind: () -> Unit,
    onReplace: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onSelectAll: () -> Unit,
    formatLabel: String = "",
    onFormat: () -> Unit = {},
    lspLabel: String = "",
    isLspEnabled: Boolean = false,
    onToggleLsp: () -> Unit = {},
    onClose: () -> Unit,
    showShortcuts: Boolean = false,
) {
    val s = if (showShortcuts) "Ctrl+" else null
    DropdownMenuItem(
        text = { Text(undoLabel, color = if (canUndo) colors.text else colors.textSecondary.copy(alpha = 0.5f)) },
        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, null, tint = if (canUndo) colors.textSecondary else colors.textSecondary.copy(alpha = 0.5f)) },
        trailingIcon = { ShortcutHint(s?.let { "${it}Z" }, colors) },
        enabled = canUndo,
        onClick = { onClose(); onUndo() },
    )
    DropdownMenuItem(
        text = { Text(redoLabel, color = if (canRedo) colors.text else colors.textSecondary.copy(alpha = 0.5f)) },
        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Redo, null, tint = if (canRedo) colors.textSecondary else colors.textSecondary.copy(alpha = 0.5f)) },
        trailingIcon = { ShortcutHint(s?.let { "Ctrl+Shift+Z" }, colors) },
        enabled = canRedo,
        onClick = { onClose(); onRedo() },
    )
    HorizontalDivider()
    DropdownMenuItem(
        text = { Text(findLabel, color = colors.text) },
        leadingIcon = { Icon(Icons.Default.Search, null, tint = colors.textSecondary) },
        trailingIcon = { ShortcutHint(s?.let { "${it}F" }, colors) },
        onClick = { onClose(); onFind() },
    )
    DropdownMenuItem(
        text = { Text(replaceLabel, color = colors.text) },
        leadingIcon = { Icon(Icons.Default.FindReplace, null, tint = colors.textSecondary) },
        trailingIcon = { ShortcutHint(s?.let { "${it}H" }, colors) },
        onClick = { onClose(); onReplace() },
    )
    HorizontalDivider()
    DropdownMenuItem(
        text = { Text(cutLabel, color = colors.text) },
        leadingIcon = { Icon(Icons.Default.ContentCut, null, tint = colors.textSecondary) },
        trailingIcon = { ShortcutHint(s?.let { "${it}X" }, colors) },
        onClick = { onClose(); onCut() },
    )
    DropdownMenuItem(
        text = { Text(copyLabel, color = colors.text) },
        leadingIcon = { Icon(Icons.Default.ContentCopy, null, tint = colors.textSecondary) },
        trailingIcon = { ShortcutHint(s?.let { "${it}C" }, colors) },
        onClick = { onClose(); onCopy() },
    )
    DropdownMenuItem(
        text = { Text(pasteLabel, color = colors.text) },
        leadingIcon = { Icon(Icons.Default.ContentPaste, null, tint = colors.textSecondary) },
        trailingIcon = { ShortcutHint(s?.let { "${it}V" }, colors) },
        onClick = { onClose(); onPaste() },
    )
    DropdownMenuItem(
        text = { Text(selectAllLabel, color = colors.text) },
        leadingIcon = { Icon(Icons.Default.SelectAll, null, tint = colors.textSecondary) },
        trailingIcon = { ShortcutHint(s?.let { "${it}A" }, colors) },
        onClick = { onClose(); onSelectAll() },
    )
    if (formatLabel.isNotEmpty()) {
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(formatLabel, color = colors.text) },
            leadingIcon = { Icon(Icons.Default.AutoFixHigh, null, tint = colors.textSecondary) },
            trailingIcon = { ShortcutHint(s?.let { "Ctrl+Shift+F" }, colors) },
            onClick = { onClose(); onFormat() },
        )
    }
    if (lspLabel.isNotEmpty()) {
        DropdownMenuItem(
            text = { Text(lspLabel, color = colors.text) },
            leadingIcon = {
                Icon(
                    if (isLspEnabled) Icons.Default.Code else Icons.Default.CodeOff,
                    null,
                    tint = if (isLspEnabled) colors.primary else colors.textSecondary,
                )
            },
            trailingIcon = { ShortcutHint(s?.let { "Ctrl+Shift+L" }, colors) },
            onClick = { onClose(); onToggleLsp() },
        )
    }
}

@Composable
private fun ToolBtn(
    icon: ImageVector,
    desc: String,
    tint: Color,
    size: Dp,
    width: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    val colors = SlayerTheme.colors
    var isPressed by remember { mutableStateOf(false) }
    val currentOnClick by rememberUpdatedState(onClick)
    val scale by animateFloatAsState(if (isPressed) 0.9f else 1f, label = "press")
    // Subtle chip background so icons read as tappable buttons; darkens on press.
    val chipBg by androidx.compose.animation.animateColorAsState(
        if (isPressed) colors.primary.copy(alpha = 0.22f) else colors.primary.copy(alpha = 0.08f),
        label = "chipBg"
    )

    Box(
        modifier = Modifier
            .size(width = width, height = size)
            .scale(scale)
            // A button for TalkBack, Switch Access and accessibility tools (the tap detector alone is not).
            .semantics(mergeDescendants = true) { role = Role.Button; onClick(desc) { currentOnClick(); true } }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        try { awaitRelease() } finally { isPressed = false }
                    },
                    onTap = { currentOnClick() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = minOf(width, size) * 0.82f, height = size * 0.82f)
                .clip(RoundedCornerShape(9.dp))
                .background(chipBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, desc, tint = tint, modifier = Modifier.size(iconSize))
        }
    }
}
