package com.slayereditor.app.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import com.slayereditor.app.data.DockPosition
import com.slayereditor.app.ui.theme.SlayerTheme

@Composable
fun DockableLayout(
    dockPosition: DockPosition,
    terminalRatio: Float,
    onDockChange: (DockPosition) -> Unit,
    onDividerDrag: (Float) -> Unit,
    editorContent: @Composable (Modifier) -> Unit,
    terminalContent: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier
) {
    val editorWeight = 1f - terminalRatio
    val terminalWeight = terminalRatio

    if (dockPosition.isVertical) {
        Column(modifier = modifier) {
            if (dockPosition.isReversed) {
                terminalContent(Modifier.weight(terminalWeight))
                TerminalDivider(orientation = Orientation.Vertical, onDrag = { onDividerDrag(-it) })
                editorContent(Modifier.weight(editorWeight))
            } else {
                editorContent(Modifier.weight(editorWeight))
                TerminalDivider(orientation = Orientation.Vertical, onDrag = onDividerDrag)
                terminalContent(Modifier.weight(terminalWeight))
            }
        }
    } else {
        Row(modifier = modifier) {
            if (dockPosition.isReversed) {
                terminalContent(Modifier.weight(terminalWeight))
                TerminalDivider(orientation = Orientation.Horizontal, onDrag = { onDividerDrag(-it) })
                editorContent(Modifier.weight(editorWeight))
            } else {
                editorContent(Modifier.weight(editorWeight))
                TerminalDivider(orientation = Orientation.Horizontal, onDrag = onDividerDrag)
                terminalContent(Modifier.weight(terminalWeight))
            }
        }
    }
}

@Composable
private fun TerminalDivider(
    orientation: Orientation,
    onDrag: (Float) -> Unit
) {
    val colors = SlayerTheme.colors
    var dragging by remember { mutableStateOf(false) }

    // Grip grows and picks up the accent color while active, so touching the
    // bar clearly reads as grabbing a handle.
    val stripBg by animateColorAsState(
        if (dragging) colors.primary.copy(alpha = 0.18f) else Color.Gray.copy(alpha = 0.15f),
        label = "stripBg"
    )
    val gripColor by animateColorAsState(
        if (dragging) colors.primary else Color.Gray.copy(alpha = 0.5f),
        label = "gripColor"
    )
    val gripLong by animateDpAsState(if (dragging) 64.dp else 48.dp, label = "gripLong")
    val gripThick by animateDpAsState(if (dragging) 6.dp else 4.dp, label = "gripThick")

    Box(
        modifier = Modifier
            .then(
                if (orientation == Orientation.Vertical)
                    Modifier.fillMaxWidth().height(24.dp)
                else
                    Modifier.fillMaxHeight().width(24.dp)
            )
            .background(stripBg)
            .draggable(
                state = rememberDraggableState { onDrag(it) },
                orientation = orientation,
                onDragStarted = { dragging = true },
                onDragStopped = { dragging = false }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .then(
                    if (orientation == Orientation.Vertical)
                        Modifier.width(gripLong).height(gripThick)
                    else
                        Modifier.height(gripLong).width(gripThick)
                )
                .background(gripColor, shape = RoundedCornerShape(3.dp))
        )
    }
}
