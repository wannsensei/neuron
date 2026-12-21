package com.example.ui.components

/**
 * Recursive Kotlin Markdown block & inline parser designed for ChatGPT-grade formatting.
 * Safe by design: zero HTML/WebView evaluation and links accept strictly http/https URLs.
 */
sealed interface MdBlock {
    data class Heading(val level: Int, val spans: List<MdSpan>) : MdBlock
    data class Paragraph(val spans: List<MdSpan>) : MdBlock
    data class BulletItem(val indentLevel: Int, val checked: Boolean?, val spans: List<MdSpan>)
    data class BulletList(val items: List<BulletItem>) : MdBlock
    data class OrderedItem(val number: Int, val indentLevel: Int, val spans: List<MdSpan>)
    data class OrderedList(val items: List<OrderedItem>) : MdBlock
    data class Blockquote(val spans: List<MdSpan>) : MdBlock
    data class Table(
        val headers: List<List<MdSpan>>,
        val rows: List<List<List<MdSpan>>>,
    ) : MdBlock
    data object Divider : MdBlock
    data class CodeBlock(val lang: String, val code: String) : MdBlock
}

sealed interface MdSpan {
    data class Plain(val text: String) : MdSpan
    data class Bold(val children: List<MdSpan>) : MdSpan
    data class Italic(val children: List<MdSpan>) : MdSpan
    data class BoldItalic(val children: List<MdSpan>) : MdSpan
    data class Strike(val children: List<MdSpan>) : MdSpan
    data class InlineCode(val code: String) : MdSpan
    data class SafeLink(val labelSpans: List<MdSpan>, val url: String) : MdSpan
}

object RichMarkdownParser {
    private val headingRegex = Regex("^(#{1,4})\\s+(.+)$")
    private val bulletRegex = Regex("^(\\s*)[-*+]\\s+(.+)$")
    private val orderedRegex = Regex("^(\\s*)(\\d+)[.)]\\s+(.+)$")
    private val taskPrefixRegex = Regex("^\\[([ xX])]\\s+(.+)$")
    private val dividerRegex = Regex("^\\s*([-*_])\\1{2,}\\s*$")
    private val tableSeparatorRegex = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")
    private val bareUrlRegex = Regex("^https?://[^\\s<>()\\[\\]{}\"']+(?:\\([^\\s<>]*\\)[^\\s<>()\\[\\]{}\"']*)*")

    fun parseBlocks(raw: String): List<MdBlock> {
        if (raw.isBlank()) return emptyList()
        val lines = raw.replace("\r\n", "\n").split('\n')
        val blocks = mutableListOf<MdBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // Fenced code block ```lang ... ``` (tolerates unclosed fence during streaming)
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++
                blocks.add(MdBlock.CodeBlock(lang, codeLines.joinToString("\n")))
                continue
            }

            // Horizontal divider --- / *** / ___
            if (dividerRegex.matches(trimmed)) {
                blocks.add(MdBlock.Divider)
                i++
                continue
            }

            // Heading # .. ####
            val headingMatch = headingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                val level = headingMatch.groupValues[1].length
                val text = headingMatch.groupValues[2].trim().trimEnd('#').trim()
                blocks.add(MdBlock.Heading(level, parseInline(text)))
                i++
                continue
            }

            // Markdown table
            if (trimmed.contains('|') && i + 1 < lines.size && tableSeparatorRegex.matches(lines[i + 1].trim())) {
                val headers = splitTableRow(trimmed).map { parseInline(it) }
                val rows = mutableListOf<List<List<MdSpan>>>()
                i += 2
                while (i < lines.size) {
                    val rowLine = lines[i].trim()
                    if (rowLine.isEmpty() || !rowLine.contains('|')) break
                    val cells = splitTableRow(rowLine)
                    val normalized = List(headers.size) { colIdx ->
                        parseInline(cells.getOrElse(colIdx) { "" })
                    }
                    rows.add(normalized)
                    i++
                }
                blocks.add(MdBlock.Table(headers, rows))
                continue
            }

            // Blockquote > ...
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines.add(lines[i].trim().removePrefix(">").trimStart())
                    i++
                }
                blocks.add(MdBlock.Blockquote(parseInline(quoteLines.joinToString("\n"))))
                continue
            }

            // Bullet list (including nested indent, task checkboxes, and wrapped continuation lines)
            if (bulletRegex.matches(line)) {
                val items = mutableListOf<MdBlock.BulletItem>()
                while (i < lines.size) {
                    val m = bulletRegex.matchEntire(lines[i]) ?: break
                    val indent = (m.groupValues[1].length / 2).coerceIn(0, 3)
                    var itemText = m.groupValues[2].trim()
                    i++
                    while (i < lines.size && isListContinuation(lines[i])) {
                        itemText = "$itemText ${lines[i].trim()}"
                        i++
                    }
                    val taskMatch = taskPrefixRegex.matchEntire(itemText)
                    val checked = taskMatch?.let { !it.groupValues[1].equals(" ", ignoreCase = false) }
                    val cleanText = taskMatch?.groupValues?.get(2)?.trim() ?: itemText
                    items.add(MdBlock.BulletItem(indent, checked, parseInline(cleanText)))
                }
                blocks.add(MdBlock.BulletList(items))
                continue
            }

            // Ordered list (with wrapped continuation lines)
            if (orderedRegex.matches(line)) {
                val items = mutableListOf<MdBlock.OrderedItem>()
                while (i < lines.size) {
                    val m = orderedRegex.matchEntire(lines[i]) ?: break
                    val indent = (m.groupValues[1].length / 2).coerceIn(0, 3)
                    val num = m.groupValues[2].toIntOrNull() ?: (items.size + 1)
                    var itemText = m.groupValues[3].trim()
                    i++
                    while (i < lines.size && isListContinuation(lines[i])) {
                        itemText = "$itemText ${lines[i].trim()}"
                        i++
                    }
                    items.add(MdBlock.OrderedItem(num, indent, parseInline(itemText)))
                }
                blocks.add(MdBlock.OrderedList(items))
                continue
            }

            // Paragraph
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val current = lines[i]
                val curTrim = current.trim()
                if (curTrim.isEmpty() ||
                    curTrim.startsWith("```") ||
                    curTrim.startsWith(">") ||
                    dividerRegex.matches(curTrim) ||
                    headingRegex.matches(curTrim) ||
                    bulletRegex.matches(current) ||
                    orderedRegex.matches(current) ||
                    (curTrim.contains('|') && i + 1 < lines.size && tableSeparatorRegex.matches(lines[i + 1].trim()))
                ) {
                    break
                }
                paraLines.add(current)
                i++
            }
            if (paraLines.isNotEmpty()) {
                blocks.add(MdBlock.Paragraph(parseInline(paraLines.joinToString("\n"))))
            }
        }

        return blocks
    }

    private fun isListContinuation(line: String): Boolean {
        val trim = line.trim()
        if (trim.isEmpty()) return false
        if (!line.startsWith("  ") && !line.startsWith("\t")) return false
        if (bulletRegex.matches(line) || orderedRegex.matches(line)) return false
        if (trim.startsWith("```") || trim.startsWith(">") || headingRegex.matches(trim) || dividerRegex.matches(trim)) {
            return false
        }
        return true
    }

    fun isSafeWebUrl(rawUrl: String): Boolean {
        val u = rawUrl.trim().lowercase()
        return u.startsWith("https://") || u.startsWith("http://")
    }

    private fun splitTableRow(row: String): List<String> {
        val inner = row.trim().removePrefix("|").removeSuffix("|")
        return inner.split('|').map { it.trim() }
    }

    fun parseInline(input: String, depth: Int = 0): List<MdSpan> {
        if (input.isEmpty()) return emptyList()
        if (depth >= 4) return listOf(MdSpan.Plain(input))

        val spans = mutableListOf<MdSpan>()
        val plain = StringBuilder()
        var idx = 0

        fun flushPlain() {
            if (plain.isNotEmpty()) {
                spans.add(MdSpan.Plain(plain.toString()))
                plain.clear()
            }
        }

        while (idx < input.length) {
            val ch = input[idx]

            // Backslash escape \* \_ \` \[ \] \\ \~
            if (ch == '\\' && idx + 1 < input.length && input[idx + 1] in "\\*_`[]()~#>-") {
                plain.append(input[idx + 1])
                idx += 2
                continue
            }

            // Inline code `code` (also handles ``code``)
            if (ch == '`') {
                val doubleTick = input.startsWith("``", idx)
                val delim = if (doubleTick) "``" else "`"
                val offset = delim.length
                val end = input.indexOf(delim, idx + offset)
                if (end > idx + offset) {
                    flushPlain()
                    spans.add(MdSpan.InlineCode(input.substring(idx + offset, end).trim()))
                    idx = end + offset
                    continue
                }
            }

            // Bold + Italic ***text*** or ___text___
            if ((ch == '*' && input.startsWith("***", idx)) || (ch == '_' && input.startsWith("___", idx))) {
                val delim = if (ch == '*') "***" else "___"
                val end = input.indexOf(delim, idx + 3)
                if (end > idx + 3) {
                    val inner = input.substring(idx + 3, end)
                    if (inner.isNotBlank()) {
                        flushPlain()
                        spans.add(MdSpan.BoldItalic(parseInline(inner, depth + 1)))
                        idx = end + 3
                        continue
                    }
                }
            }

            // Bold **text** or __text__ (recursive so **[link](url)** works cleanly!)
            if ((ch == '*' && input.startsWith("**", idx)) || (ch == '_' && input.startsWith("__", idx))) {
                val delim = if (ch == '*') "**" else "__"
                val end = findBalancedDelim(input, idx + 2, delim)
                if (end > idx + 2) {
                    val inner = input.substring(idx + 2, end)
                    if (inner.isNotBlank()) {
                        flushPlain()
                        spans.add(MdSpan.Bold(parseInline(inner, depth + 1)))
                        idx = end + 2
                        continue
                    }
                }
            }

            // Strikethrough ~~text~~
            if (ch == '~' && input.startsWith("~~", idx)) {
                val end = input.indexOf("~~", idx + 2)
                if (end > idx + 2) {
                    val inner = input.substring(idx + 2, end)
                    if (inner.isNotBlank()) {
                        flushPlain()
                        spans.add(MdSpan.Strike(parseInline(inner, depth + 1)))
                        idx = end + 2
                        continue
                    }
                }
            }

            // Italic *text* or _text_ (avoids splitting snake_case)
            if (ch == '*' || (ch == '_' && (idx == 0 || !input[idx - 1].isLetterOrDigit()))) {
                val end = findSingleDelimiterEnd(input, idx + 1, ch)
                if (end > idx + 1) {
                    val inner = input.substring(idx + 1, end)
                    if (!inner.startsWith(" ") && !inner.endsWith(" ")) {
                        flushPlain()
                        spans.add(MdSpan.Italic(parseInline(inner, depth + 1)))
                        idx = end + 1
                        continue
                    }
                }
            }

            // Markdown link [label](https://...) allowing whitespace/newlines between ] and ( if any, or inline spans inside label
            if (ch == '[') {
                val closeBracket = findMatchingBracket(input, idx)
                if (closeBracket > idx + 1 && closeBracket + 1 < input.length && input[closeBracket + 1] == '(') {
                    val closeParen = findMatchingParen(input, closeBracket + 1)
                    if (closeParen > closeBracket + 2) {
                        val label = input.substring(idx + 1, closeBracket)
                        val rawUrl = input.substring(closeBracket + 2, closeParen).trim()
                            .removePrefix("<").removeSuffix(">")
                        if (isSafeWebUrl(rawUrl)) {
                            flushPlain()
                            spans.add(MdSpan.SafeLink(parseInline(label, depth + 1), rawUrl))
                            idx = closeParen + 1
                            continue
                        }
                    }
                }
            }

            // Bare http:// or https:// auto-link
            if (ch == 'h' && (input.startsWith("https://", idx) || input.startsWith("http://", idx))) {
                val prevOk = idx == 0 || !input[idx - 1].isLetterOrDigit()
                if (prevOk) {
                    val match = bareUrlRegex.find(input.substring(idx))
                    if (match != null) {
                        val cleaned = trimTrailingUrlPunctuation(match.value)
                        if (isSafeWebUrl(cleaned) && cleaned.length > 10) {
                            flushPlain()
                            spans.add(MdSpan.SafeLink(listOf(MdSpan.Plain(cleaned)), cleaned))
                            idx += cleaned.length
                            continue
                        }
                    }
                }
            }

            plain.append(ch)
            idx++
        }

        flushPlain()
        return spans
    }

    private fun findBalancedDelim(input: String, start: Int, delim: String): Int {
        var i = start
        while (i <= input.length - delim.length) {
            if (input[i] == '`') {
                val tickEnd = input.indexOf('`', i + 1)
                if (tickEnd > i) {
                    i = tickEnd + 1
                    continue
                }
            }
            if (input.startsWith(delim, i)) return i
            i++
        }
        return -1
    }

    private fun findMatchingBracket(input: String, openIdx: Int): Int {
        var depth = 0
        var i = openIdx
        while (i < input.length) {
            when (input[i]) {
                '\\' -> i++
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return -1
    }

    private fun findMatchingParen(input: String, openIdx: Int): Int {
        var depth = 0
        var i = openIdx
        while (i < input.length) {
            when (input[i]) {
                '\n' -> return -1
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return -1
    }

    private fun trimTrailingUrlPunctuation(url: String): String {
        var s = url
        while (s.isNotEmpty() && s.last() in listOf('.', ',', ';', ':', '!', '?', ')', ']')) {
            if (s.last() == ')' && s.count { it == '(' } >= s.count { it == ')' }) break
            s = s.dropLast(1)
        }
        return s
    }

    private fun findSingleDelimiterEnd(input: String, start: Int, delim: Char): Int {
        var i = start
        while (i < input.length) {
            if (input[i] == '\n') return -1
            if (input[i] == delim) {
                val prevIsSame = i > start && input[i - 1] == delim
                val nextIsSame = i + 1 < input.length && input[i + 1] == delim
                val nextIsWord = delim == '_' && i + 1 < input.length && input[i + 1].isLetterOrDigit()
                if (!prevIsSame && !nextIsSame && !nextIsWord) return i
            }
            i++
        }
        return -1
    }
}
