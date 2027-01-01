package com.slayereditor.app.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slayereditor.app.R
import com.slayereditor.app.ui.theme.SlayerTheme

/** All (start,end) ranges where [query] occurs in [text], left to right, non-overlapping. */
private fun findMatches(text: String, query: String, caseSensitive: Boolean): List<IntRange> {
    if (query.isEmpty()) return emptyList()
    val out = ArrayList<IntRange>()
    var from = 0
    while (true) {
        val idx = text.indexOf(query, from, ignoreCase = !caseSensitive)
        if (idx < 0) break
        out.add(idx until idx + query.length)
        from = idx + query.length
    }
    return out
}

/**
 * Search / replace bar shown above the editor. It drives the editor through
 * [onValueChange]: navigating selects the match (highlighting it), and replacing
 * edits the text. Kept literal (not regex) so it is predictable and safe.
 */
@Composable
fun FindReplaceBar(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    showReplace: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SlayerTheme.colors
    var query by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf(0) }
    val focusRequester = remember { FocusRequester() }

    val matches = remember(value.text, query, caseSensitive) { findMatches(value.text, query, caseSensitive) }

    // Keep the index in range and jump to the first match at/after the cursor when the query changes.
    LaunchedEffect(matches) {
        if (matches.isEmpty()) { current = 0; return@LaunchedEffect }
        current = current.coerceIn(0, matches.size - 1)
    }

    fun select(index: Int) {
        if (matches.isEmpty()) return
        val i = ((index % matches.size) + matches.size) % matches.size
        current = i
        val r = matches[i]
        onValueChange(value.copy(selection = TextRange(r.first, r.last + 1)))
    }

    // Typing (or toggling Aa) jumps to the first match at or after the caret, so the
    // counter always points at a selected match. It also opens a fold hiding it.
    LaunchedEffect(query, caseSensitive) {
        if (matches.isEmpty()) return@LaunchedEffect
        val caret = minOf(value.selection.start, value.selection.end)
        select(matches.indexOfFirst { it.first >= caret }.let { if (it < 0) 0 else it })
    }

    fun replaceCurrent() {
        if (matches.isEmpty()) return
        val i = current.coerceIn(0, matches.size - 1)
        val r = matches[i]
        val newText = value.text.substring(0, r.first) + replaceText + value.text.substring(r.last + 1)
        val caret = r.first + replaceText.length
        onValueChange(value.copy(text = newText, selection = TextRange(caret)))
    }

    fun replaceAll() {
        if (matches.isEmpty()) return
        val sb = StringBuilder()
        var last = 0
        for (r in matches) {
            sb.append(value.text, last, r.first)
            sb.append(replaceText)
            last = r.last + 1
        }
        sb.append(value.text, last, value.text.length)
        onValueChange(value.copy(text = sb.toString(), selection = TextRange(0)))
    }

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    val fieldBg = colors.editorBackground
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SearchField(
                value = query,
                onValueChange = { query = it },
                hint = stringResource(R.string.find_hint),
                bg = fieldBg,
                modifier = Modifier.weight(1f).focusRequester(focusRequester),
                onImeAction = { select(current + 1) },
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (query.isEmpty()) "" else if (matches.isEmpty()) stringResource(R.string.no_results)
                    else stringResource(R.string.match_count, current + 1, matches.size),
                color = if (matches.isEmpty() && query.isNotEmpty()) colors.ansiRed else colors.textSecondary,
                fontSize = 12.sp,
            )
            Spacer(Modifier.width(4.dp))
            BarIcon(Icons.Default.KeyboardArrowUp, stringResource(R.string.find_previous), colors.textSecondary) { select(current - 1) }
            BarIcon(Icons.Default.KeyboardArrowDown, stringResource(R.string.find_next), colors.textSecondary) { select(current + 1) }
            // "Aa" toggles case sensitivity (no dedicated icon in the icon set).
            val matchCaseLabel = stringResource(R.string.match_case)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .semantics {
                        contentDescription = matchCaseLabel
                        role = Role.Switch
                        toggleableState = androidx.compose.ui.state.ToggleableState(caseSensitive)
                        onClick(matchCaseLabel) { caseSensitive = !caseSensitive; true }
                    }
                    .clip(RoundedCornerShape(8.dp))
                    .then(if (caseSensitive) Modifier.background(colors.primary.copy(alpha = 0.18f)) else Modifier)
                    .pointerInput(Unit) { detectTapGestures(onTap = { caseSensitive = !caseSensitive }) },
                contentAlignment = Alignment.Center,
            ) {
                Text("Aa", color = if (caseSensitive) colors.primary else colors.textSecondary, fontSize = 13.sp)
            }
            BarIcon(Icons.Default.Close, stringResource(R.string.close), colors.textSecondary) { onClose() }
        }

        if (showReplace) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SearchField(
                    value = replaceText,
                    onValueChange = { replaceText = it },
                    hint = stringResource(R.string.replace_hint),
                    bg = fieldBg,
                    modifier = Modifier.weight(1f),
                    onImeAction = { replaceCurrent() },
                )
                Spacer(Modifier.width(8.dp))
                BarButton(stringResource(R.string.replace_one), enabled = matches.isNotEmpty()) { replaceCurrent() }
                Spacer(Modifier.width(6.dp))
                BarButton(stringResource(R.string.replace_all), enabled = matches.isNotEmpty()) { replaceAll() }
            }
        }
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    bg: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onImeAction: () -> Unit,
) {
    val colors = SlayerTheme.colors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(hint, color = colors.textSecondary.copy(alpha = 0.6f), fontSize = 13.sp)
        // Keyboard-lock aware: with the screen keyboard locked it never opens (or flashes).
        LockableBasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(color = colors.text, fontSize = 13.sp),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onEnter = onImeAction,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun BarIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    // pointerInput(Unit) keeps its first lambda; read the latest onClick, or the
    // buttons would act on the matches from when the bar first appeared (none).
    val currentOnClick by rememberUpdatedState(onClick)
    Box(
        modifier = Modifier
            .size(34.dp)
            // A button for TalkBack and Switch Access too (the tap detector alone is not).
            .semantics(mergeDescendants = true) { role = Role.Button; onClick(desc) { currentOnClick(); true } }
            .pointerInput(Unit) { detectTapGestures(onTap = { currentOnClick() }) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun BarButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = SlayerTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) colors.primary.copy(alpha = 0.15f) else colors.textSecondary.copy(alpha = 0.08f))
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) colors.primary else colors.textSecondary.copy(alpha = 0.5f), fontSize = 13.sp)
    }
}
