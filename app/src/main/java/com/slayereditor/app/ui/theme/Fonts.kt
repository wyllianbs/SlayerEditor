package com.slayereditor.app.ui.theme

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import java.io.File

data class SystemFont(val displayName: String, val filePath: String)

private val cache = mutableMapOf<String, FontFamily>()
private var scannedFonts: List<SystemFont>? = null

/** The fonts in Debian's /usr/share/fonts (cached; [clearFontCache] reads them again). Thread-safe. */
@Synchronized
fun scanSystemFonts(rootfsDir: File): List<SystemFont> {
    scannedFonts?.let { return it }
    val fontsDir = File(rootfsDir, "usr/share/fonts")
    if (!fontsDir.exists()) return listOf(SystemFont("Monospace", ""))
    val fonts = mutableListOf<SystemFont>()
    // Links are not followed (a link to a folder above would loop).
    fontsDir.walkTopDown().onEnter { !java.nio.file.Files.isSymbolicLink(it.toPath()) }
        .filter { it.isFile && (it.extension.equals("ttf", true) || it.extension.equals("otf", true)) }
        .forEach { file ->
            val name = file.nameWithoutExtension
                .replace("-Regular", "")
                .replace("-Bold", " Bold")
                .replace("-Italic", " Italic")
                .replace("-BoldItalic", " Bold Italic")
                .replace("_", " ")
                .replace("-", " ")
                .trim()
            if (name.isNotEmpty() && !name.contains("Bold", true) && !name.contains("Italic", true)) {
                fonts.add(SystemFont(name, file.absolutePath))
            }
        }
    fonts.add(SystemFont("Monospace", ""))
    val result = fonts
        .distinctBy { it.displayName }
        .sortedBy { it.displayName.lowercase() }
    scannedFonts = result
    return result
}

/**
 * The list is read again on the next [scanSystemFonts] (fonts installed with apt show up).
 * Fonts already loaded stay loaded: the editor keeps drawing with them meanwhile, instead
 * of reading their files again on the main thread.
 */
@Synchronized
fun clearFontCache() {
    scannedFonts = null
}

/** The names of the fonts found by the last scan, or null before any; reads nothing. */
@Synchronized
fun cachedFontNames(): List<String>? = scannedFonts?.map { it.displayName }

/** The font family for [name] when it is already loaded (or built in); reads nothing. */
@Synchronized
fun cachedFontFamily(name: String): FontFamily? =
    if (name == "Monospace" || name.isEmpty()) FontFamily.Monospace else cache[name]

@Synchronized
fun fontFamilyFromName(name: String, rootfsDir: File? = null): FontFamily {
    if (name == "Monospace" || name.isEmpty()) return FontFamily.Monospace
    cache[name]?.let { return it }
    val fonts = if (rootfsDir != null) scanSystemFonts(rootfsDir) else scannedFonts ?: return FontFamily.Monospace
    val entry = fonts.find { it.displayName == name } ?: return FontFamily.Monospace
    if (entry.filePath.isEmpty()) return FontFamily.Monospace
    return try {
        val typeface = Typeface.createFromFile(entry.filePath)
        val ff = FontFamily(androidx.compose.ui.text.font.Typeface(typeface))
        cache[name] = ff
        ff
    } catch (_: Exception) {
        FontFamily.Monospace
    }
}
