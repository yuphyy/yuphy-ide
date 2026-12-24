// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.text

/** Reads marks inside a line: code, links, bold, italic, strikethrough. */
internal class MarkdownSpans {
    private val spans = ArrayList<Span>()

    fun read(text: String): List<Span> {
        Reader(text, Span("")).read()
        return spans
    }

    /** Reads a part of the text that already has the marks of [style]. */
    private inner class Reader(private val s: String, private val style: Span) {
        private val plain = StringBuilder()
        private var i = 0

        fun read() {
            while (i < s.length) if (!(escaped() || code() || link() || address() || marked()))
                plain.append(s[i++])
            endPlain()
        }

        private fun endPlain() {
            if (plain.isNotEmpty()) spans.add(style.copy(text = plain.toString()))
            plain.clear()
        }

        // each of these reads what begins here, or returns false

        private fun escaped(): Boolean {
            if (s[i] != '\\' || i + 1 >= s.length || s[i + 1] !in "\\`*_{}[]()#+-.!|~<>")
                return false
            plain.append(s[i + 1])
            i += 2
            return true
        }

        private fun code(): Boolean {
            if (s[i] != '`') return false
            var n = 1
            while (i + n < s.length && s[i + n] == '`') n++
            val end = s.indexOf("`".repeat(n), i + n)
            if (end <= 0) return false
            endPlain()
            spans.add(
                style.copy(
                    text = s.substring(i + n, end).let { if (n > 1) it.trim() else it },
                    code = true,
                )
            )
            i = end + n
            return true
        }

        private fun link(): Boolean {
            if (s[i] != '[') return false
            val close = s.indexOf("](", i)
            val end = if (close > 0) linkEnd(close + 2) else -1
            if (end <= 0 || s.substring(i + 1, close).contains('[')) return false
            val destination = s.substring(close + 2, end).trim()
            val target =
                when {
                    destination.startsWith('<') -> destination.substring(1).substringBefore('>')
                    destination.startsWith("https://") || destination.startsWith("http://") ->
                        destination.substringBefore(' ')
                    else -> destination.substringBefore(" \"").substringBefore(" '")
                }
            endPlain()
            Reader(s.substring(i + 1, close), style.copy(link = target)).read()
            i = end + 1
            return true
        }

        /** Local filenames often include a version in parentheses. */
        private fun linkEnd(from: Int): Int {
            var depth = 0
            for (position in from until s.length) {
                when (s[position]) {
                    '(' -> depth++
                    ')' -> if (depth-- == 0) return position
                    '\n' -> return -1
                }
            }
            return -1
        }

        /** An address without any marks becomes a link too. */
        private fun address(): Boolean {
            if (
                style.link != null ||
                    !s.startsWith("https://", i) && !s.startsWith("http://", i) ||
                    i > 0 && s[i - 1].isLetterOrDigit()
            )
                return false
            var end = i
            while (end < s.length && !s[end].isWhitespace() && s[end] !in "<>\"`") end++
            while (end > i && s[end - 1] in ".,;:!?)*_") end--
            endPlain()
            spans.add(style.copy(text = s.substring(i, end), link = s.substring(i, end)))
            i = end
            return true
        }

        private fun marked(): Boolean {
            val mark = MARKS.firstOrNull { s.startsWith(it, i) } ?: return false
            val from = i + mark.length
            val insideWord = s[i] == '_' && i > 0 && s[i - 1].isLetterOrDigit() // snake_case
            val end =
                if (insideWord || from >= s.length || s[from].isWhitespace()) -1
                else closing(s, from, mark)
            if (end > 0) {
                endPlain()
                Reader(s.substring(from, end), with(mark)).read()
                i = end + mark.length
            } else {
                plain.append(mark)
                i = from
            }
            return true
        }

        private fun with(mark: String) =
            when (mark) {
                "**",
                "__" -> style.copy(bold = true)
                "~~" -> style.copy(strike = true)
                else -> style.copy(italic = true)
            }
    }

    /** Where the pair of a mark stands, or -1. */
    private fun closing(s: String, from: Int, mark: String): Int {
        var i = from
        while (i < s.length) {
            if (s[i] == '`') {
                val end = s.indexOf('`', i + 1)
                if (end > 0) {
                    i = end + 1
                    continue
                }
            }
            if (s.startsWith(mark, i) && !s[i - 1].isWhitespace() && i > from) {
                if (mark.length == 2 && i + 2 < s.length && s[i + 2] == mark[0])
                    i++ // "**a *b***": the inner mark goes first
                val after = i + mark.length
                if (
                    mark.length == 1 &&
                        (after < s.length && s[after] == mark[0] || s[i - 1] == mark[0])
                ) {
                    i += 2
                    continue
                }
                if (mark[0] != '_' || after >= s.length || !s[after].isLetterOrDigit()) return i
            }
            i++
        }
        return -1
    }

    private companion object {
        /** The long ones first. */
        val MARKS = listOf("**", "__", "~~", "*", "_")
    }
}
