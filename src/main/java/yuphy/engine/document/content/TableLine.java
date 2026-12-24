// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.content;

/** What the lines of all Markdown tables have in common. */
public final class TableLine {
    private TableLine() {}

    /** The line without the bars at its ends. */
    public static String withoutEdges(String line) {
        String s = line.strip();
        if (s.startsWith("|")) s = s.substring(1);
        return s.endsWith("|") && !s.endsWith("\\|") ? s.substring(0, s.length() - 1) : s;
    }

    /** "\|" is a letter of the cell and does not end it. */
    public static boolean isEscapedBar(String line, int at) {
        return line.startsWith("\\|", at);
    }

    /** Inside a table a line can be broken only by a tag. */
    public static String withBreaks(String cell) {
        return cell.replaceAll("(?i)<br\\s*/?>", "\n");
    }
}
