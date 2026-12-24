// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.content;

import yuphy.engine.document.content.Markdown.Block;
import yuphy.engine.document.content.Markdown.Code;
import yuphy.engine.document.content.Markdown.Heading;
import yuphy.engine.document.content.Markdown.Image;
import yuphy.engine.document.content.Markdown.Item;
import yuphy.engine.document.content.Markdown.PageBreak;
import yuphy.engine.document.content.Markdown.Paragraph;
import yuphy.engine.document.content.Markdown.Quote;
import yuphy.engine.document.content.Markdown.Rule;
import yuphy.engine.document.content.Markdown.Run;
import yuphy.engine.document.content.Markdown.Table;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads a Markdown text line by line into blocks. */
public final class MarkdownParser {
    private static final Pattern FENCE = Pattern.compile("^\\s*(`{3,}|~{3,})\\s*([^\\s`]*).*$");
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.+?)\\s*#*$");
    private static final Pattern ITEM =
            Pattern.compile("^(\\s*)(?:([-*+])|(\\d{1,4})[.)])\\s+(.*)$");
    private static final Pattern RULE = Pattern.compile("^\\s*([-*_])(\\s*\\1){2,}\\s*$");
    private static final Pattern UNDER_HEADER =
            Pattern.compile("^\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*$");
    private static final Pattern IMAGE =
            Pattern.compile(
                    "^\\s*!\\[([^\\]]*)]\\(\\s*<?([^)>]+?)>?(?:\\s+\"[^\"]*\")?\\s*\\)\\s*$");
    private static final Pattern BREAK =
            Pattern.compile(
                    "^\\s*(?:\\\\(?:newpage|pagebreak)|<!--\\s*page\\s*break\\s*-->)\\s*$",
                    Pattern.CASE_INSENSITIVE);
    private static final int MAX_DEPTH = 8;

    private final String[] lines;
    private final boolean keepsLines;
    private final List<Block> out = new ArrayList<>();
    private final StringBuilder paragraph = new StringBuilder();
    private int at;

    private MarkdownParser(String text, boolean keepsLines) {
        this.lines = text.replace("\r\n", "\n").split("\n", -1);
        this.keepsLines = keepsLines;
    }

    public static List<Block> parse(String text) {
        return new MarkdownParser(text, false).blocks();
    }

    /** Every line of a paragraph stays a line of its own, as on a slide. */
    public static List<Block> parseLines(String text) {
        return new MarkdownParser(text, true).blocks();
    }

    /** The pieces of one line with their look. */
    public static List<Run> inline(String text) {
        return InlineParser.parse(text);
    }

    private List<Block> blocks() {
        while (at < lines.length) block(lines[at]);
        endParagraph();
        return out;
    }

    private void block(String line) {
        Matcher m;
        if ((m = FENCE.matcher(line)).matches()) code(m.group(1), m.group(2));
        else if (line.isBlank()) blank();
        else if (BREAK.matcher(line).matches()) single(new PageBreak());
        else if ((m = HEADING.matcher(line)).matches())
            single(new Heading(m.group(1).length(), inline(m.group(2))));
        else if (RULE.matcher(line).matches()) single(new Rule());
        else if ((m = IMAGE.matcher(line)).matches())
            single(new Image(m.group(2).trim(), m.group(1)));
        else if (isQuote(line)) quote();
        else if (beginsTable(line)) table();
        else if ((m = ITEM.matcher(line)).matches()) item(m);
        else text(line);
    }

    private void blank() {
        endParagraph();
        at++;
    }

    /** A block of one line. */
    private void single(Block block) {
        endParagraph();
        out.add(block);
        at++;
    }

    private void text(String line) {
        // two spaces or a backslash at the end keep the line break
        boolean breaks = keepsLines || line.endsWith("  ") || line.endsWith("\\");
        paragraph.append(line.strip().replaceAll("\\\\$", "")).append(breaks ? "\n" : " ");
        at++;
    }

    private void endParagraph() {
        String s = paragraph.toString().strip();
        if (!s.isEmpty()) out.add(new Paragraph(inline(s)));
        paragraph.setLength(0);
    }

    private void code(String fence, String language) {
        endParagraph();
        List<String> code = new ArrayList<>();
        for (at++; at < lines.length && !closes(lines[at].trim(), fence); at++) code.add(lines[at]);
        at++;
        out.add(new Code(language, String.join("\n", code)));
    }

    private static boolean closes(String line, String fence) {
        return line.startsWith(fence) && line.chars().allMatch(c -> c == fence.charAt(0));
    }

    private static boolean isQuote(String line) {
        return line.stripLeading().startsWith(">");
    }

    private void quote() {
        endParagraph();
        List<String> quoted = new ArrayList<>();
        for (; at < lines.length && isQuote(lines[at]); at++)
            quoted.add(lines[at].stripLeading().substring(1).strip());
        for (String part : String.join("\n", quoted).stripLeading().split("\n\\s*\n"))
            if (!part.isBlank()) out.add(new Quote(inline(part)));
    }

    private void item(Matcher first) {
        endParagraph();
        int depth = Math.min(MAX_DEPTH, first.group(1).replace("\t", "    ").length() / 2);
        int number = first.group(3) == null ? 0 : Math.max(1, Integer.parseInt(first.group(3)));
        StringBuilder body = new StringBuilder(first.group(4));
        for (at++; at < lines.length && continuesItem(lines[at]); at++)
            body.append(' ').append(lines[at].trim());
        out.add(new Item(depth, number, inline(withBox(body.toString()))));
    }

    private static boolean continuesItem(String line) {
        return !line.isBlank()
                && line.startsWith("  ")
                && !ITEM.matcher(line).matches()
                && !FENCE.matcher(line).matches();
    }

    /** "[x] done" with a box that can be seen on paper. */
    private static String withBox(String item) {
        if (item.startsWith("[ ] ")) return "☐ " + item.substring(4);
        if (item.startsWith("[x] ") || item.startsWith("[X] ")) return "☑ " + item.substring(4);
        return item;
    }

    // -------------------------------------------------------------- tables --

    private boolean beginsTable(String line) {
        if (!line.contains("|") || at + 1 >= lines.length) return false;
        String under = lines[at + 1];
        return under.contains("-")
                && UNDER_HEADER.matcher(under).matches()
                && (under.contains("|") || line.strip().startsWith("|"));
    }

    private void table() {
        endParagraph();
        List<List<List<Run>>> rows = new ArrayList<>();
        rows.add(cells(lines[at]));
        for (at += 2; at < lines.length && lines[at].contains("|"); at++)
            rows.add(cells(lines[at]));
        int width = rows.stream().mapToInt(List::size).max().orElse(0);
        for (List<List<Run>> row : rows) while (row.size() < width) row.add(List.of());
        out.add(new Table(rows));
    }

    private static List<List<Run>> cells(String line) {
        List<List<Run>> out = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        String s = TableLine.withoutEdges(line);
        boolean code = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (TableLine.isEscapedBar(s, i)) {
                cell.append('|');
                i++;
            } else if (c == '|' && !code) {
                out.add(cell(cell));
            } else {
                if (c == '`') code = !code;
                cell.append(c);
            }
        }
        out.add(cell(cell));
        return out;
    }

    private static List<Run> cell(StringBuilder letters) {
        String s = TableLine.withBreaks(letters.toString().strip());
        letters.setLength(0);
        return inline(s);
    }
}
