// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.text

import yuphy.desktop.testing.same
import yuphy.desktop.testing.test

internal fun textTests() {
    test("markdown: blocks") {
        val b =
            Markdown.parse(
                "# Title\n\ntext **bold** and `code`\nnext\n\n- one\n  more\n  - two\n1. three\n- [x] done\n\n```kt\nval a = 1\n\n```\n\n| A | B |\n|---|:-:|\n| `a|b` | c\\|d |\n| x |\n\n> quote\n> more\n\n---\n"
            )
        same(Block.Heading(1, listOf(Span("Title"))), b[0])
        same(
            Block.Paragraph(
                listOf(
                    Span("text "),
                    Span("bold", bold = true),
                    Span(" and "),
                    Span("code", code = true),
                    Span("\nnext"),
                )
            ),
            b[1],
        )
        same(Block.Item(0, "•", listOf(Span("one\nmore"))), b[2])
        same(1, (b[3] as Block.Item).depth)
        same("1.", (b[4] as Block.Item).mark)
        same("☑", (b[5] as Block.Item).mark)
        same(Block.Code("kt", "val a = 1\n"), b[6])
        val t = b[7] as Block.Table
        same(3, t.rows.size)
        same(listOf(Span("a|b", code = true)), t.rows[1][0])
        same(listOf(Span("c|d")), t.rows[1][1])
        same(emptyList<Span>(), t.rows[2][1])
        same(1, (b[8] as Block.Quote).blocks.size)
        same(Block.Rule, b[9])
        same(10, b.size)
    }

    test("markdown: marks inside a line") {
        fun one(s: String) = Markdown.inline(s)
        same(listOf(Span("snake_case_name and 2 * 3 * 4")), one("snake_case_name and 2 * 3 * 4"))
        same(listOf(Span("a "), Span("b", italic = true), Span(" c")), one("a *b* c"))
        same(
            listOf(Span("a ", bold = true), Span("b", bold = true, italic = true)),
            one("**a *b***"),
        )
        same(listOf(Span("site", link = "https://a.b/c"), Span(".")), one("[site](https://a.b/c)."))
        same(listOf(Span("PDF", link = "Отчёт (2).pdf")), one("[PDF](Отчёт (2).pdf)"))
        same(listOf(Span("PDF", link = "A B.pdf")), one("[PDF](<A B.pdf> \"title\")"))
        same(
            listOf(Span("see "), Span("https://a.b/c", link = "https://a.b/c"), Span(").")),
            one("see https://a.b/c)."),
        )
        same(
            listOf(Span("not closed **bold")),
            one("not closed **bold").let { l -> listOf(Span(l.joinToString("") { it.text })) },
        )
        same(listOf(Span("*x*")), one("\\*x\\*"))
        same(listOf(Span("`")), one("`"))
        same(listOf(Span("a`b", code = true)), one("``a`b``"))
        same(emptyList<Span>(), one(""))
        // anything a model may cut in the middle must not break the parser
        val text =
            "# A **b `c` _d_ [e](f) ~~g~~**\n```java\nint a;\n```\n| a | b |\n|--|--|\n| 1 | 2 |\n> - q\n"
        for (i in 0..text.length) Markdown.parse(text.substring(0, i))
    }

    test("colors of code") {
        fun kinds(s: String, ext: String) =
            Highlight.lines(s.split('\n'), ext).mapIndexed { i, l ->
                l.map { it.token.name.take(3) + ":" + s.split('\n')[i].substring(it.start, it.end) }
            }
        same(
            listOf(
                listOf("KEY:public", "KEY:int", "NUM:1", "COM:// it's"),
                listOf("COM:/* a"),
                listOf("COM:b */", "KEY:return", "STR:\"x\\\"y\""),
            ),
            kinds("public int a = 1; // it's\n/* a\nb */ return \"x\\\"y\";", "java"),
        )
        same(listOf("NAM:@Test", "KEY:fun"), kinds("@Test fun a1()", "kt")[0])
        same(listOf("STR:\"\"\"a"), kinds("\"\"\"a\nb\"\"\"", "kt")[0])
        same(listOf("STR:b\"\"\""), kinds("\"\"\"a\nb\"\"\"", "kt")[1])
        same(listOf("KEY:SELECT", "KEY:from", "STR:'a'"), kinds("SELECT x from t 'a'", "sql")[0])
        same(
            listOf("KEY:div", "STR:\"a\"", "KEY:div"),
            kinds("<div id=\"a\">don't</div>", "html")[0],
        )
        same(listOf("NAM:server", "NUM:80", "COM:# c"), kinds("server: 80 # c", "yml")[0])
        same(emptyList<String>(), kinds("some text", "txt")[0])
        for (ext in
            listOf(
                "java",
                "kt",
                "js",
                "py",
                "go",
                "rs",
                "cs",
                "sql",
                "sh",
                "yml",
                "json",
                "xml",
                "css",
                "rb",
            )) for (l in
            listOf(
                "",
                "\"",
                "'",
                "\"\\",
                "/*",
                "*/",
                "`",
                "\"\"\"",
                "@",
                "a\\",
                "1.",
                "<",
                "</",
            )) Highlight.lines(listOf(l, l), ext)
    }
}
