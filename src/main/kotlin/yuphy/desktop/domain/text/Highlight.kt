// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.text

/** What a piece of code is: the interface gives each kind its color. */
enum class Token {
    PLAIN,
    KEYWORD,
    STRING,
    NUMBER,
    COMMENT,
    NAME,
}

data class Piece(val start: Int, val end: Int, val token: Token)

/**
 * Colors for code, line by line. It knows comments, strings, numbers and words of the common
 * languages, no more.
 */
object Highlight {
    private class Language(
        val words: Set<String>,
        val line: List<String> = listOf("//"),
        val block: Pair<String, String>? = "/*" to "*/",
        val triple: Boolean = false,
    )

    private fun words(s: String) = s.split(' ').toSet()

    private val JAVA =
        Language(
            words(
                "abstract assert boolean break byte case catch char class const continue default do double else enum extends final finally float for if implements import " +
                    "instanceof int interface long native new null package permits private protected public record return sealed short static strictfp super switch synchronized this throw throws transient true false try var void volatile while yield"
            ),
            triple = true,
        )
    private val KOTLIN =
        Language(
            words(
                "abstract actual annotation as break by catch class companion const constructor continue crossinline data do else enum expect external false final finally for fun get if import in infix init " +
                    "inline inner interface internal is lateinit noinline null object open operator out override package private protected public reified return sealed set super suspend tailrec this throw true try typealias val var vararg when where while"
            ),
            triple = true,
        )
    private val JS =
        Language(
            words(
                "abstract any as async await boolean break case catch class const continue debugger declare default delete do else enum export extends false finally for from function get if implements import in " +
                    "instanceof interface keyof let namespace never new null number of private protected public readonly return set static string super switch symbol this throw true try type typeof undefined unknown var void while with yield"
            )
        )
    private val PYTHON =
        Language(
            words(
                "False None True and as assert async await break case class continue def del elif else except finally for from global if import in is lambda match nonlocal not or pass raise return self try while with yield"
            ),
            listOf("#"),
            null,
            true,
        )
    private val GO =
        Language(
            words(
                "break case chan const continue default defer else fallthrough false for func go goto if import interface map nil package range return select struct switch true type var"
            )
        )
    private val RUST =
        Language(
            words(
                "as async await break const continue crate dyn else enum extern false fn for if impl in let loop match mod move mut pub ref return self Self static struct super trait true type unsafe use where while"
            )
        )
    private val C =
        Language(
            words(
                "abstract as auto base bool break case catch char class const constexpr continue decimal default delegate delete do double else enum explicit extern false final finally float for foreach friend if in include inline int interface " +
                    "internal is long namespace new null nullptr object operator out override private protected public readonly ref return sbyte sealed short signed sizeof static string struct switch template this throw true try typedef typename uint ulong union unsigned using var virtual void volatile while"
            )
        )
    private val SQL =
        Language(
            words(
                "add all alter and as asc begin between by case cast check column commit constraint create cross current default delete desc distinct drop else end exists explain false foreign from full function group having if in index inner insert into is join key left like limit " +
                    "not null offset on or order outer over partition primary references returning right rollback select set table then true truncate union unique update using values view when where with"
            ),
            listOf("--"),
        )
    private val SHELL =
        Language(
            words(
                "case do done elif else esac export fi for function if in local return select set source then until while"
            ),
            listOf("#"),
            null,
        )
    private val CONFIG = Language(words("true false null yes no on off"), listOf("#", ";"), null)
    private val JSON = Language(words("true false null"), listOf("//"))
    private val XML = Language(emptySet(), emptyList(), "<!--" to "-->")
    private val CSS = Language(words("important inherit initial none auto"), emptyList())
    private val OTHER =
        Language(
            words(
                "class function if else for while return import from public private static new null true false"
            ),
            listOf("//", "#"),
        )

    private fun language(ext: String): Language? =
        when (ext.lowercase()) {
            "java" -> JAVA
            "kt",
            "kts",
            "kotlin",
            "gradle",
            "groovy",
            "scala" -> KOTLIN
            "js",
            "jsx",
            "ts",
            "tsx",
            "mjs",
            "cjs",
            "vue",
            "svelte",
            "javascript",
            "typescript" -> JS
            "py",
            "pyi",
            "python" -> PYTHON
            "go",
            "golang" -> GO
            "rs",
            "rust" -> RUST
            "c",
            "h",
            "cpp",
            "hpp",
            "cc",
            "cxx",
            "cs",
            "csharp",
            "m",
            "swift",
            "dart",
            "php" -> C
            "sql" -> SQL
            "sh",
            "bash",
            "zsh",
            "shell",
            "ps1",
            "powershell",
            "bat",
            "dockerfile",
            "makefile" -> SHELL
            "yaml",
            "yml",
            "toml",
            "ini",
            "properties",
            "conf",
            "env",
            "gitignore" -> CONFIG
            "json",
            "jsonc" -> JSON
            "xml",
            "html",
            "htm",
            "svg",
            "xsd",
            "fxml" -> XML
            "css",
            "scss",
            "less" -> CSS
            "rb",
            "ruby",
            "lua",
            "pl",
            "r" -> OTHER
            else -> null
        }

    /** Pieces of every line; a line that is all plain has none. */
    fun lines(lines: List<String>, ext: String): List<List<Piece>> {
        val read = scanner(ext) ?: return List(lines.size) { emptyList() }
        return lines.map(read)
    }

    /** One reader per document, in source order, including lines above the visible area. */
    internal fun scanner(ext: String): ((String) -> List<Piece>)? {
        val reader = LineReader(language(ext) ?: return null)
        return { if (it.length > MAX_LINE) emptyList() else reader.read(it) }
    }

    internal const val MAX_LINE = 5000

    /**
     * Goes through the lines one after another: a comment or a string may go on to the next one.
     */
    private class LineReader(private val language: Language) {
        /** The end of what has begun in an earlier line, and what it is. */
        private var open: Pair<String, Token>? = null
        private var pieces = ArrayList<Piece>()
        private var s = ""
        private var i = 0

        fun read(line: String): List<Piece> {
            pieces = ArrayList()
            s = line
            i = 0
            while (i < s.length) if (
                !(goOn() || block() || comment() || longString() || string() || number() || word())
            )
                i++
            return pieces
        }

        private fun add(end: Int, token: Token) {
            if (end > i) pieces.add(Piece(i, end, token))
            i = end
        }

        /** Reads until [end], or to the end of the line: then the next one goes on with it. */
        private fun addUntil(end: String, token: Token, from: Int) {
            val at = s.indexOf(end, from)
            open = if (at < 0) end to token else null
            add(if (at < 0) s.length else at + end.length, token)
        }

        // each of these reads what begins here, or returns false

        private fun goOn(): Boolean {
            val (end, token) = open ?: return false
            addUntil(end, token, i)
            return true
        }

        private fun block(): Boolean {
            val (begin, end) = language.block ?: return false
            if (!s.startsWith(begin, i)) return false
            addUntil(end, Token.COMMENT, i + begin.length)
            return true
        }

        /** "#" and ";" begin a comment only after a space. */
        private fun comment(): Boolean {
            if (
                language.line.none {
                    s.startsWith(it, i) &&
                        (it != "#" && it != ";" || i == 0 || s[i - 1].isWhitespace())
                }
            )
                return false
            add(s.length, Token.COMMENT)
            return true
        }

        private fun longString(): Boolean {
            if (
                !language.triple ||
                    !s.startsWith("\"\"\"", i) && !(language === PYTHON && s.startsWith("'''", i))
            )
                return false
            addUntil(s.substring(i, i + 3), Token.STRING, i + 3)
            return true
        }

        private fun string(): Boolean {
            val quote = s[i]
            if (quote != '"' && quote != '\'' && !(quote == '`' && language === JS)) return false
            var end = i + 1
            while (end < s.length && s[end] != quote) end += if (s[end] == '\\') 2 else 1
            end = minOf(s.length, end + 1)
            // an apostrophe in a text is not a string
            if (quote == '\'' && (language === XML || end - i > MAX_APOSTROPHES)) return false
            add(end, Token.STRING)
            return true
        }

        private fun number(): Boolean {
            if (!s[i].isDigit() || i > 0 && isWordPart(s[i - 1])) return false
            var end = i + 1
            while (
                end < s.length &&
                    (isWordPart(s[end]) || s[end] == '.' && s.getOrNull(end + 1)?.isDigit() == true)
            ) end++
            add(end, Token.NUMBER)
            return true
        }

        private fun word(): Boolean {
            val c = s[i]
            if (!c.isLetter() && c != '_' && !(c == '@' && s.getOrNull(i + 1)?.isLetter() == true))
                return false
            var end = i + 1
            while (
                end < s.length && (isWordPart(s[end]) || language === CSS && s[end] == '-')
            ) end++
            val token = tokenOf(s.substring(i, end))
            if (token == null) i = end else add(end, token)
            return true
        }

        private fun isWordPart(c: Char) = c.isLetterOrDigit() || c == '_'

        private fun tokenOf(word: String): Token? =
            when {
                word[0] == '@' -> Token.NAME
                language === XML && (s.startsWith("<", i - 1) || s.startsWith("</", i - 2)) ->
                    Token.KEYWORD
                (if (language === SQL) word.lowercase() else word) in language.words ->
                    Token.KEYWORD
                (language === CONFIG || language === JSON) &&
                    s.substring(0, i).isBlank() &&
                    SETTING.matches(s.substring(i)) -> Token.NAME
                else -> null
            }

        private companion object {
            const val MAX_APOSTROPHES = 200
            /** "server: 80" or "name = x" */
            val SETTING = Regex("^\\S*\\s*[:=].*")
        }
    }
}
