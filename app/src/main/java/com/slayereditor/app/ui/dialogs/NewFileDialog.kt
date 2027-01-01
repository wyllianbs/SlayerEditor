package com.slayereditor.app.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.slayereditor.app.R
import com.slayereditor.app.ui.NewFileLang
import com.slayereditor.app.ui.editor.KeyboardSuppressionProvider
import com.slayereditor.app.ui.theme.SlayerTheme

@Composable
fun NewFileDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String?) -> Unit,
    isKeyboardEnabled: Boolean,
    // Only the languages actually installed (built-ins filtered + custom ones).
    languages: List<NewFileLang> = emptyList(),
    customLanguages: List<Pair<String, String>> = emptyList(),
    onAddCustomLanguage: (String, String, String, String) -> Unit = { _, _, _, _ -> },
) {
    val colors = SlayerTheme.colors
    var selectedIndex by remember { mutableIntStateOf(-1) }
    var fileName by remember { mutableStateOf("") }
    var isCustomExtension by remember { mutableStateOf(false) }
    var customName by remember { mutableStateOf("") }
    var customTool by remember { mutableStateOf("") }
    var customFlags by remember { mutableStateOf("") }

    val allLanguages = languages

    Dialog(onDismissRequest = onDismiss) {
        KeyboardSuppressionProvider(
            hideKeyboard = !isKeyboardEnabled,
            hideAssistantBar = true
        ) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                Text(
                    stringResource(R.string.new_file_title),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.text
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.choose_language),
                    fontSize = 14.sp,
                    color = colors.textSecondary
                )
                Spacer(Modifier.height(16.dp))

                Column {
                    allLanguages.forEachIndexed { i, lang ->
                        val isSelected = selectedIndex == i && !isCustomExtension
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) colors.primary.copy(alpha = 0.15f) else Color.Transparent)
                                .clickable {
                                    selectedIndex = i
                                    isCustomExtension = false
                                    fileName = lang.defaultName
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    selectedIndex = i
                                    isCustomExtension = false
                                    fileName = lang.defaultName
                                },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = colors.primary,
                                    unselectedColor = colors.textSecondary
                                ),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                lang.label,
                                fontSize = 15.sp,
                                color = if (isSelected) colors.primary else colors.text
                            )
                        }
                        if (i < allLanguages.size - 1) Spacer(Modifier.height(4.dp))
                    }

                    Spacer(Modifier.height(4.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isCustomExtension) colors.primary.copy(alpha = 0.15f) else Color.Transparent)
                            .clickable {
                                isCustomExtension = true
                                selectedIndex = -1
                                fileName = ""
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isCustomExtension,
                            onClick = {
                                isCustomExtension = true
                                selectedIndex = -1
                                fileName = ""
                            },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = colors.primary,
                                unselectedColor = colors.textSecondary
                            ),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(R.string.custom_extension),
                            fontSize = 15.sp,
                            color = if (isCustomExtension) colors.primary else colors.text
                        )
                    }
                }

                if (selectedIndex >= 0 || isCustomExtension) {
                    Spacer(Modifier.height(16.dp))
                    com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = {
                            Text(
                                if (isCustomExtension) stringResource(R.string.file_name_hint) else stringResource(R.string.file_name),
                                color = colors.textSecondary
                            )
                        },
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
                }

                if (isCustomExtension) {
                    Spacer(Modifier.height(8.dp))
                    com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text(stringResource(R.string.language_name), color = colors.textSecondary) },
                        placeholder = { Text(stringResource(R.string.language_name_hint), color = colors.textSecondary.copy(alpha = 0.5f)) },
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
                    Spacer(Modifier.height(4.dp))
                    com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                        value = customTool,
                        onValueChange = { customTool = it },
                        label = { Text(stringResource(R.string.tool_name), color = colors.textSecondary) },
                        placeholder = { Text(stringResource(R.string.tool_name_hint), color = colors.textSecondary.copy(alpha = 0.5f)) },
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
                    Spacer(Modifier.height(4.dp))
                    com.slayereditor.app.ui.editor.LockableOutlinedTextField(
                        value = customFlags,
                        onValueChange = { customFlags = it },
                        label = { Text(stringResource(R.string.flags), color = colors.textSecondary) },
                        placeholder = { Text(stringResource(R.string.flags_hint), color = colors.textSecondary.copy(alpha = 0.5f)) },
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
                }

                Spacer(Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.cancel), color = colors.textSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    val canCreate = fileName.isNotBlank() &&
                        (selectedIndex >= 0 || (isCustomExtension && customName.isNotBlank() && customTool.isNotBlank()))
                    Button(
                        onClick = {
                            if (canCreate) {
                                if (isCustomExtension) {
                                    val ext = fileName.substringAfterLast('.', "")
                                    val langName = customName.trim()
                                    val tool = customTool.trim()
                                    val existingCustom = customLanguages.any { it.first == langName }
                                    if (!existingCustom && langName.isNotBlank() && ext.isNotBlank()) {
                                        onAddCustomLanguage(langName, tool, ext, customFlags.trim())
                                    }
                                    onCreate(fileName, langName)
                                } else {
                                    onCreate(fileName, allLanguages[selectedIndex].customName)
                                }
                            }
                        },
                        enabled = canCreate,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            disabledContainerColor = colors.divider
                        ),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(stringResource(R.string.create), color = if (canCreate) Color.White else colors.textSecondary)
                    }
                }
            }
        }
    }
}
