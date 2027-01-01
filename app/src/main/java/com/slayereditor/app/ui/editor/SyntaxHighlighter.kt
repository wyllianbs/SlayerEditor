package com.slayereditor.app.ui.editor

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.slayereditor.app.data.Language
import com.slayereditor.app.ui.theme.SlayerColors

class SyntaxHighlighter(private val colors: SlayerColors) {
    private val keywordStyle = SpanStyle(color = colors.keyword, fontWeight = FontWeight.Bold)
    private val typeStyle = SpanStyle(color = colors.type)
    private val commentStyle = SpanStyle(color = colors.comment)
    private val stringStyle = SpanStyle(color = colors.string)
    /** The " … " standing in for a folded block. */
    val foldStyle = SpanStyle(color = colors.primary, background = colors.primary.copy(alpha = 0.15f))

    /**
     * Single left-to-right pass: each token is classified once, so strings inside
     * comments (and vice versa) are never styled twice.
     */
    fun highlight(text: String, language: Language): AnnotatedString {
        // Highlighting runs on the main thread on every edit; past this size it would
        // make typing lag, so a very large file is shown plain.
        if (text.length > MAX_HIGHLIGHT_CHARS || language == Language.TEXT) return AnnotatedString(text)
        val builder = AnnotatedString.Builder(text)
        // A very long token (e.g. a 700+ char string literal on one line) used to
        // overflow the regex engine's stack mid-layout, aborting composition and
        // leaving the editor blank. The patterns are now stack-safe (possessive
        // quantifiers), but keep a catch-all so a pathological file can never again
        // blank the screen: it just loses highlighting for that pass.
        try {
            tokenPattern(language).findAll(text).forEach { m ->
                val style = when {
                    m.groups[COMMENT] != null -> commentStyle
                    m.groups[STRING] != null -> stringStyle
                    m.value in language.keywords -> keywordStyle
                    m.value in language.types -> typeStyle
                    else -> null
                }
                if (style != null) builder.addStyle(style, m.range.first, m.range.last + 1)
            }
        } catch (_: Throwable) {
            return AnnotatedString(text)
        }
        return builder.toAnnotatedString()
    }

    companion object {
        const val MAX_HIGHLIGHT_CHARS = 200_000
        private const val COMMENT = 1
        private const val STRING = 2

        private const val WORD = """\b[A-Za-z_]\w*\b"""
        // Possessive quantifiers (*+): an alternation inside a greedy '*' makes the
        // Java/Android regex engine recurse once per repetition, so a long string
        // (~600+ chars on one line) overflowed the stack and crashed highlighting.
        // '*+' matches identically here (the branches are mutually exclusive, so no
        // backtracking is ever needed) but runs iteratively, with no stack growth.
        private const val DQ_STRING = """"(?:\\.|[^"\\\n])*+"?"""
        private const val SQ_STRING = """'(?:\\.|[^'\\\n])*+'?"""
        // C-family / Rust char literal: exactly one (possibly escaped) char, so
        // Rust lifetimes like 'a are not mistaken for strings.
        private const val CHAR_LITERAL = """'(?:\\[^\n]{1,8}?|[^'\\\n])'"""
        private const val C_COMMENT = """//[^\n]*|/\*[\s\S]*?(?:\*/|\z)"""

        private val patterns: Map<Language, Regex> = Language.entries.associateWith { lang ->
            val (comment, string) = when (lang) {
                Language.PYTHON -> "#[^\\n]*" to
                    "(?:[rRbBuUfF]{0,2})(?:\"\"\"[\\s\\S]*?(?:\"\"\"|\\z)|'''[\\s\\S]*?(?:'''|\\z)|$DQ_STRING|$SQ_STRING)"
                Language.JAVASCRIPT -> C_COMMENT to "$DQ_STRING|$SQ_STRING|`(?:\\\\.|[^`\\\\])*+`?"
                Language.GO -> C_COMMENT to "$DQ_STRING|`[^`]*`?|$CHAR_LITERAL"
                Language.C, Language.CPP, Language.RUST -> C_COMMENT to "$DQ_STRING|$CHAR_LITERAL"
                Language.TEXT -> "(?!)" to "(?!)" // never used: plain text is not tokenized
            }
            Regex("($comment)|($string)|$WORD")
        }

        private fun tokenPattern(language: Language): Regex = patterns.getValue(language)
    }
}

/**
 * Highlights the text and, when [fold] has folded blocks, shows each one as a
 * placeholder. The offset mapping comes from [FoldView], so the caret, taps and
 * selections line up with the real text.
 */
class SyntaxHighlightTransformation(
    private val highlighter: SyntaxHighlighter,
    private val language: Language,
    private val fold: FoldView? = null,
) : VisualTransformation {
    // filter() runs on every recomposition; only re-tokenize when the text changes.
    private var lastText: String? = null
    private var lastResult: AnnotatedString = AnnotatedString("")
    private var foldedResult: AnnotatedString? = null

    private val foldMapping = fold?.let { f ->
        object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = f.toTransformed(offset)
            override fun transformedToOriginal(offset: Int): Int = f.toOriginal(offset)
        }
    }

    override fun filter(text: AnnotatedString): TransformedText {
        if (text.text != lastText) {
            lastResult = highlighter.highlight(text.text, language)
            lastText = text.text
            foldedResult = null
        }
        // A fold view built for another text (mid-update) is ignored rather than risk bad offsets.
        if (fold == null || foldMapping == null || fold.hidden.isEmpty() || fold.text != text.text) {
            return TransformedText(lastResult, OffsetMapping.Identity)
        }
        val shown = foldedResult ?: buildAnnotatedString {
            var last = 0
            for (r in fold.hidden) {
                append(lastResult.subSequence(last, r.hideStart))
                withStyle(highlighter.foldStyle) { append(CodeFolding.PLACEHOLDER) }
                last = r.hideEnd
            }
            append(lastResult.subSequence(last, lastResult.length))
        }.also { foldedResult = it }
        return TransformedText(shown, foldMapping)
    }

    override fun equals(other: Any?): Boolean =
        other is SyntaxHighlightTransformation && other.highlighter === highlighter &&
            other.language == language && other.fold === fold

    override fun hashCode(): Int =
        (31 * System.identityHashCode(highlighter) + language.hashCode()) * 31 + System.identityHashCode(fold)
}
