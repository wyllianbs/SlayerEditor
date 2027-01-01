package com.slayereditor.app.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slayereditor.app.R
import com.slayereditor.app.ui.theme.SlayerColors
import com.slayereditor.app.ui.theme.SlayerTheme
import java.text.Normalizer

private class ResolvedItem(val item: HelpItem, val title: String, val body: String, val searchText: String)
private class ResolvedSection(val index: Int, val title: String, val items: List<ResolvedItem>)

/** Lowercase without accents, so "configuracao" finds "Configuração". */
internal fun fold(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

@Composable
fun HelpSheet(onDismiss: () -> Unit) {
    val colors = SlayerTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    // The first section starts open; the rest are one tap away.
    var expanded by remember { mutableStateOf(setOf(0)) }

    // Resolved and folded once per language, not on every keystroke in the search field.
    val resources = androidx.compose.ui.platform.LocalResources.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val sections = remember(resources, configuration) {
        helpSections.mapIndexed { i, sec ->
            ResolvedSection(i, resources.getString(sec.title), sec.items.map { item ->
                val t = resources.getString(item.title)
                val b = resources.getString(item.body)
                ResolvedItem(item, t, b, fold(listOfNotNull(t, b, item.example, item.badge).joinToString(" ")))
            })
        }
    }
    val words = remember(query) { fold(query).split(' ').filter { it.isNotBlank() } }
    val searching = words.isNotEmpty()
    val shown = if (!searching) sections else sections.mapNotNull { sec ->
        val hits = sec.items.filter { r -> words.all { it in r.searchText } }
        if (hits.isEmpty()) null else ResolvedSection(sec.index, sec.title, hits)
    }
    val exampleLabel = stringResource(R.string.help_example)

    FullScreenSheet(
        onDismiss = onDismiss,
        header = {
            Text(stringResource(R.string.help), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = colors.primary)
        },
    ) {
        com.slayereditor.app.ui.editor.LockableOutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text(stringResource(R.string.help_search_hint), color = colors.textSecondary) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = colors.textSecondary) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Close, stringResource(R.string.close), tint = colors.textSecondary)
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = colors.text,
                unfocusedTextColor = colors.text,
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.divider,
                cursorColor = colors.primary,
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )

        if (shown.isEmpty()) {
            Text(
                stringResource(R.string.help_no_results),
                color = colors.textSecondary,
                fontSize = 14.sp,
                modifier = Modifier.padding(24.dp),
            )
            return@FullScreenSheet
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(shown, key = { it.index }) { sec ->
                val open = searching || sec.index in expanded
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.divider, RoundedCornerShape(12.dp)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !searching) {
                                expanded = if (sec.index in expanded) expanded - sec.index else expanded + sec.index
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(sec.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = colors.text, modifier = Modifier.weight(1f))
                        if (searching) {
                            Text("${sec.items.size}", fontSize = 12.sp, color = colors.textSecondary)
                        } else {
                            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = colors.textSecondary)
                        }
                    }
                    if (open) {
                        sec.items.forEach { r -> HelpTopic(r, exampleLabel, colors) }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HelpTopic(r: ResolvedItem, exampleLabel: String, colors: SlayerColors) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            val icon = r.item.icon
            if (icon != null) {
                Icon(icon, null, tint = colors.primary, modifier = Modifier.size(18.dp))
            } else {
                Text(r.item.badge.orEmpty(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = colors.primary, maxLines = 1)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(r.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
            Spacer(Modifier.height(2.dp))
            Text(r.body, fontSize = 13.sp, lineHeight = 19.sp, color = colors.textSecondary)
            val example = r.item.example
            if (example != null) {
                Spacer(Modifier.height(6.dp))
                Text(exampleLabel.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = colors.textSecondary)
                Spacer(Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.editorBackground)
                        .border(1.dp, colors.divider, RoundedCornerShape(8.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(example, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = colors.text, softWrap = false)
                }
            }
        }
    }
}
