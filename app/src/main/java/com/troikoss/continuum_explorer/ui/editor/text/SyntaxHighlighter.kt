package com.troikoss.continuum_explorer.ui.editor.text

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import java.util.regex.Pattern

data class SyntaxColorPalette(
    val h1: Color,
    val h2: Color,
    val h3: Color,
    val h4: Color,
    val directive: Color,
    val todoPending: Color,
    val todoDone: Color,
    val bold: Color,
    val italic: Color,
    val strikethrough: Color,
    val inlineCodeFg: Color,
    val inlineCodeBg: Color,
    val codeBlockFg: Color,
    val codeBlockBg: Color,
    val link: Color,
    val blockquote: Color,
    val listMarker: Color,
    val tableRule: Color,
    val priorityB: Color,
    val priorityC: Color,
    val kvTag: Color,
    val comment: Color
)

private val LightSyntaxPalette = SyntaxColorPalette(
    h1 = Color(0xFF0D47A1),
    h2 = Color(0xFF1565C0),
    h3 = Color(0xFF0277BD),
    h4 = Color(0xFF00838F),
    directive = Color(0xFF00695C),
    todoPending = Color(0xFFC62828),
    todoDone = Color(0xFF2E7D32),
    bold = Color(0xFF00695C),
    italic = Color(0xFF6A1B9A),
    strikethrough = Color(0xFF616161),
    inlineCodeFg = Color(0xFFAD1457),
    inlineCodeBg = Color(0x1F64748B),
    codeBlockFg = Color(0xFF1B5E20),
    codeBlockBg = Color(0x140F172A),
    link = Color(0xFF1565C0),
    blockquote = Color(0xFF4E342E),
    listMarker = Color(0xFFE65100),
    tableRule = Color(0xFF6A1B9A),
    priorityB = Color(0xFFE65100),
    priorityC = Color(0xFFF57F17),
    kvTag = Color(0xFF283593),
    comment = Color(0xFF757575)
)

private val DarkSyntaxPalette = SyntaxColorPalette(
    h1 = Color(0xFF93C5FD),
    h2 = Color(0xFF60A5FA),
    h3 = Color(0xFF38BDF8),
    h4 = Color(0xFF22D3EE),
    directive = Color(0xFF5EEAD4),
    todoPending = Color(0xFFF87171),
    todoDone = Color(0xFF4ADE80),
    bold = Color(0xFF5EEAD4),
    italic = Color(0xFFD8B4FE),
    strikethrough = Color(0xFF94A3B8),
    inlineCodeFg = Color(0xFFF472B6),
    inlineCodeBg = Color(0x2E94A3B8),
    codeBlockFg = Color(0xFF86EFAC),
    codeBlockBg = Color(0x26000000),
    link = Color(0xFF60A5FA),
    blockquote = Color(0xFFD6D3D1),
    listMarker = Color(0xFFFB923C),
    tableRule = Color(0xFFC084FC),
    priorityB = Color(0xFFFB923C),
    priorityC = Color(0xFFFACC15),
    kvTag = Color(0xFFA5B4FC),
    comment = Color(0xFF94A3B8)
)

/**
 * Live regex-based dynamic syntax highlighter for TextStudioEngine & CodeEditorView.
 * Applies real-time visual token styling with Light & Dark WCAG-readable palettes.
 */
class SyntaxHighlighter(
    private val formatType: TextFormatType,
    private val isDarkTheme: Boolean = false
) : VisualTransformation {

    private var cachedRawText: String? = null
    private var cachedDarkFlag: Boolean? = null
    private var cachedTransformed: TransformedText? = null

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val currentCached = cachedTransformed
        if (raw == cachedRawText && isDarkTheme == cachedDarkFlag && currentCached != null) {
            return currentCached
        }
        val highlighted = highlightText(raw, formatType, isDarkTheme)
        val result = TransformedText(highlighted, OffsetMapping.Identity)
        cachedRawText = raw
        cachedDarkFlag = isDarkTheme
        cachedTransformed = result
        return result
    }

    companion object {
        @Volatile
        private var lastCompanionInput: Triple<String, TextFormatType, Boolean>? = null
        @Volatile
        private var lastCompanionOutput: AnnotatedString? = null

        fun highlightText(
            rawText: String,
            formatType: TextFormatType,
            isDarkTheme: Boolean = false
        ): AnnotatedString {
            if (rawText.isEmpty()) return AnnotatedString("")
            val key = Triple(rawText, formatType, isDarkTheme)
            if (lastCompanionInput == key) {
                lastCompanionOutput?.let { return it }
            }

            val palette = if (isDarkTheme) DarkSyntaxPalette else LightSyntaxPalette
            val builder = AnnotatedString.Builder(rawText)

            when (formatType) {
                TextFormatType.MARKDOWN, TextFormatType.ORG, TextFormatType.ASCIIDOC -> {
                    highlightMarkdown(builder, rawText, palette)
                }
                TextFormatType.TODO_TXT -> {
                    highlightTodoTxt(builder, rawText, palette)
                }
                TextFormatType.CSV -> {
                    highlightCsv(builder, rawText, palette)
                }
                TextFormatType.STRUCTURED_CONFIG -> {
                    highlightConfig(builder, rawText, palette)
                }
                TextFormatType.PLAIN_TEXT -> {
                    highlightPlainText(builder, rawText, palette)
                }
            }

            val out = builder.toAnnotatedString()
            lastCompanionInput = key
            lastCompanionOutput = out
            return out
        }

        private fun highlightMarkdown(
            builder: AnnotatedString.Builder,
            text: String,
            palette: SyntaxColorPalette
        ) {
            // H1: # Heading, = Heading (AsciiDoc), * Heading (Org-mode)
            applyRegex(builder, text, "(?m)^(#|=|\\*)\\s+.*$", SpanStyle(
                color = palette.h1,
                fontWeight = FontWeight.Bold
            ))
            // Org-mode / AsciiDoc metadata directives (#+TITLE:, :toc:, etc.)
            applyRegex(builder, text, "(?m)^(#\\+[A-Za-z0-9_]+:|:[A-Za-z0-9_-]+:).*$", SpanStyle(
                color = palette.directive,
                fontWeight = FontWeight.SemiBold
            ))
            // Org-mode TODO / DONE keywords
            applyRegex(builder, text, "\\b(TODO|NEXT|WAITING)\\b", SpanStyle(
                color = palette.todoPending,
                fontWeight = FontWeight.ExtraBold
            ))
            applyRegex(builder, text, "\\b(DONE|CANCELLED)\\b", SpanStyle(
                color = palette.todoDone,
                fontWeight = FontWeight.ExtraBold
            ))

            // H2: ## Heading
            applyRegex(builder, text, "(?m)^##\\s+.*$", SpanStyle(
                color = palette.h2,
                fontWeight = FontWeight.Bold
            ))

            // H3: ### Heading
            applyRegex(builder, text, "(?m)^###\\s+.*$", SpanStyle(
                color = palette.h3,
                fontWeight = FontWeight.SemiBold
            ))

            // H4 through H6: #### - ######
            applyRegex(builder, text, "(?m)^#{4,6}\\s+.*$", SpanStyle(
                color = palette.h4,
                fontWeight = FontWeight.SemiBold
            ))

            // Bold: **text** or __text__
            applyRegex(builder, text, "(\\*\\*|__)(.*?)\\1", SpanStyle(
                fontWeight = FontWeight.Bold,
                color = palette.bold
            ))

            // Italic: *text* or _text_
            applyRegex(builder, text, "(?<![\\*_])(\\*|_)(?![\\*_])(.*?)(?<![\\*_])\\1(?![\\*_])", SpanStyle(
                fontStyle = FontStyle.Italic,
                color = palette.italic
            ))

            // Strikethrough: ~~text~~
            applyRegex(builder, text, "~~(.*?)~~", SpanStyle(
                textDecoration = TextDecoration.LineThrough,
                color = palette.strikethrough
            ))

            // Inline code: `code`
            applyRegex(builder, text, "`([^`\n]+)`", SpanStyle(
                fontFamily = FontFamily.Monospace,
                background = palette.inlineCodeBg,
                color = palette.inlineCodeFg
            ))

            // Code blocks: ```code```
            applyRegex(builder, text, "(?s)```[a-zA-Z0-9_-]*\n.*?```", SpanStyle(
                fontFamily = FontFamily.Monospace,
                background = palette.codeBlockBg,
                color = palette.codeBlockFg
            ))

            // Links: [text](url)
            applyRegex(builder, text, "\\[(.*?)\\]\\((.*?)\\)", SpanStyle(
                color = palette.link,
                textDecoration = TextDecoration.Underline
            ))

            // Blockquotes: > quote
            applyRegex(builder, text, "(?m)^>.*$", SpanStyle(
                color = palette.blockquote,
                fontStyle = FontStyle.Italic
            ))

            // List Bullets: - or * or +
            applyRegex(builder, text, "(?m)^\\s*[-*+]\\s+", SpanStyle(
                color = palette.listMarker,
                fontWeight = FontWeight.Bold
            ))

            // Numbered List: 1.
            applyRegex(builder, text, "(?m)^\\s*\\d+\\.\\s+", SpanStyle(
                color = palette.listMarker,
                fontWeight = FontWeight.Bold
            ))

            // Task Checkbox Unchecked: [ ]
            applyRegex(builder, text, "(?m)^\\s*[-*+]\\s+\\[ \\]", SpanStyle(
                color = palette.todoPending,
                fontWeight = FontWeight.Bold
            ))

            // Task Checkbox Checked: [x] or [X]
            applyRegex(builder, text, "(?m)^\\s*[-*+]\\s+\\[[xX]\\]", SpanStyle(
                color = palette.todoDone,
                fontWeight = FontWeight.Bold
            ))

            // Markdown Table separators: | --- | :---: | ---: |
            applyRegex(builder, text, "(?m)^\\s*\\|?\\s*[-:]+[-| :]*\\|?\\s*$", SpanStyle(
                color = palette.tableRule,
                fontWeight = FontWeight.Bold
            ))
        }

        private fun highlightTodoTxt(
            builder: AnnotatedString.Builder,
            text: String,
            palette: SyntaxColorPalette
        ) {
            // Priority A: (A)
            applyRegex(builder, text, "(?m)^\\(A\\)", SpanStyle(
                color = palette.todoPending,
                fontWeight = FontWeight.ExtraBold
            ))

            // Priority B: (B)
            applyRegex(builder, text, "(?m)^\\(B\\)", SpanStyle(
                color = palette.priorityB,
                fontWeight = FontWeight.Bold
            ))

            // Priority C: (C)
            applyRegex(builder, text, "(?m)^\\(C\\)", SpanStyle(
                color = palette.priorityC,
                fontWeight = FontWeight.Bold
            ))

            // Priority D through Z: (D)-(Z)
            applyRegex(builder, text, "(?m)^\\([D-Z]\\)", SpanStyle(
                color = palette.h2,
                fontWeight = FontWeight.Bold
            ))

            // Completed task: x 2026-10-11 ...
            applyRegex(builder, text, "(?m)^x(\\s+\\d{4}-\\d{2}-\\d{2})?.*$", SpanStyle(
                textDecoration = TextDecoration.LineThrough,
                color = palette.strikethrough,
                fontStyle = FontStyle.Italic
            ))

            // Projects: +ProjectName
            applyRegex(builder, text, "\\+[a-zA-Z0-9_-]+", SpanStyle(
                color = palette.directive,
                fontWeight = FontWeight.Bold
            ))

            // Contexts: @ContextName
            applyRegex(builder, text, "@[a-zA-Z0-9_-]+", SpanStyle(
                color = palette.italic,
                fontWeight = FontWeight.Bold
            ))

            // Key-Value tags: due:2026-10-11, pri:A, etc.
            applyRegex(builder, text, "\\b[a-zA-Z0-9_-]+:[^\\s]+", SpanStyle(
                color = palette.kvTag,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.SemiBold
            ))
        }

        private fun highlightCsv(
            builder: AnnotatedString.Builder,
            text: String,
            palette: SyntaxColorPalette
        ) {
            // Delimiters: commas, semicolons, tabs, pipes
            applyRegex(builder, text, "[,;\t|]", SpanStyle(
                color = palette.todoPending,
                fontWeight = FontWeight.ExtraBold
            ))

            // Quoted text fields: "field"
            applyRegex(builder, text, "\"([^\"]*)\"", SpanStyle(
                color = palette.codeBlockFg,
                fontWeight = FontWeight.Normal
            ))

            // Numeric data (aligned numbers, currency, decimals, percentages)
            applyRegex(builder, text, "(?<=^|[,;\t|])\\s*[-+]?\\$?\\d+(\\.\\d+)?%?\\s*(?=[,;\t|]|$)", SpanStyle(
                color = palette.h1,
                fontWeight = FontWeight.SemiBold
            ))
        }

        private fun highlightConfig(
            builder: AnnotatedString.Builder,
            text: String,
            palette: SyntaxColorPalette
        ) {
            // Keys: "key": or key:
            applyRegex(builder, text, "(?m)^\\s*[\"']?[a-zA-Z0-9_.-]+[\"']?\\s*:", SpanStyle(
                color = palette.h2,
                fontWeight = FontWeight.Bold
            ))

            // Strings: "value" or 'value'
            applyRegex(builder, text, "\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*'", SpanStyle(
                color = palette.codeBlockFg
            ))

            // Numbers: integer or float
            applyRegex(builder, text, "\\b\\d+(\\.\\d+)?\\b", SpanStyle(
                color = palette.inlineCodeFg,
                fontWeight = FontWeight.SemiBold
            ))

            // Booleans & null: true, false, null
            applyRegex(builder, text, "\\b(true|false|null|TRUE|FALSE|NULL|yes|no)\\b", SpanStyle(
                color = palette.italic,
                fontWeight = FontWeight.Bold
            ))

            // Brackets & Braces: [], {}
            applyRegex(builder, text, "[\\[\\]{}]", SpanStyle(
                color = palette.listMarker,
                fontWeight = FontWeight.Bold
            ))

            // Comments: # or //
            applyRegex(builder, text, "(?m)(#|//).*$", SpanStyle(
                color = palette.comment,
                fontStyle = FontStyle.Italic
            ))
        }

        private fun highlightPlainText(
            builder: AnnotatedString.Builder,
            text: String,
            palette: SyntaxColorPalette
        ) {
            // Highlight URLs in plain text: http:// or https://
            applyRegex(builder, text, "https?://[^\\s]+", SpanStyle(
                color = palette.link,
                textDecoration = TextDecoration.Underline
            ))

            // Highlight email addresses
            applyRegex(builder, text, "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b", SpanStyle(
                color = palette.directive,
                textDecoration = TextDecoration.Underline
            ))
        }

        private val patternCache = java.util.concurrent.ConcurrentHashMap<String, Pattern>()

        private fun applyRegex(
            builder: AnnotatedString.Builder,
            text: String,
            regexPattern: String,
            style: SpanStyle
        ) {
            if (text.length > 60_000) return
            try {
                val pattern = patternCache.getOrPut(regexPattern) { Pattern.compile(regexPattern) }
                val matcher = pattern.matcher(text)
                while (matcher.find()) {
                    val start = matcher.start()
                    val end = matcher.end()
                    if (start in 0..text.length && end <= text.length && start < end) {
                        builder.addStyle(style, start, end)
                    }
                }
            } catch (_: Exception) {
                // Ignore regex pattern compile/matching exceptions safely
            }
        }
    }
}

