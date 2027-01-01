package com.slayereditor.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val LocalSlayerColors = staticCompositionLocalOf<SlayerColors> {
    error("No SlayerColors provided")
}

object SlayerTheme {
    val colors: SlayerColors
        @Composable
        @ReadOnlyComposable
        get() = LocalSlayerColors.current
}

@Composable
fun SlayerTheme(
    darkTheme: Boolean = true,
    themePreset: ThemePreset = ThemePreset.CATPPUCCIN,
    content: @Composable () -> Unit
) {
    val colors = getColors(themePreset, darkTheme)
    CompositionLocalProvider(
        LocalSlayerColors provides colors,
        content = content
    )
}
