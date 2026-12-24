// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import yuphy.engine.document.content.Markdown;
import yuphy.engine.document.content.MarkdownParser;
import yuphy.engine.document.content.TableLine;

import java.util.ArrayList;
import java.util.List;

/** Finds tables in a text: Markdown ones, each for its own sheet, or CSV. */
final class SheetParser {
    private static final String HEADING = "#{1,6}\\s+.*";
    private static final String UNDER_HEADER = "\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*";

    private SheetParser() {}

    /** Empty when there is no table. */
    static List<Sheet> parse(String text) {
        String s = text.replace("\r\n", "\n");
        List<Sheet> sheets = markdown(s.split("\n"));
        return sheets.isEmpty() ? csv(s) : sheets;
    }

    // ------------------------------------------------------------ Markdown --

    private static List<Sheet> markdown(String[] lines) {
        List<Sheet> out = new ArrayList<>();
        String heading = "";
        int i = 0;
        while (i < lines.length) {
            if (lines[i].matches(HEADING))
                heading = lines[i].replaceFirst("#+\\s+", "").replaceAll("[*`]", "").strip();
            if (!beginsTable(lines, i)) {
                i++;
                continue;
            }
            List<List<String>> rows = new ArrayList<>();
            rows.add(cells(lines[i]));
            for (i += 2; i < lines.length && lines[i].contains("|"); i++) rows.add(cells(lines[i]));
            out.add(new Sheet(heading, rows));
            heading = "";
        }
        return out;
    }

    private static boolean beginsTable(String[] lines, int i) {
        return lines[i].contains("|")
                && i + 1 < lines.length
                && lines[i + 1].contains("|")
                && lines[i + 1].matches(UNDER_HEADER);
    }

    /** Cells as they are written: a formula may contain any of the marks of Markdown. */
    private static List<String> cells(String line) {
        String s = TableLine.withoutEdges(line);
        List<String> out = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (TableLine.isEscapedBar(s, i)) {
                cell.append('|');
                i++;
            } else if (c == '|' && !quoted) {
                out.add(withoutMarks(cell.toString()));
                cell.setLength(0);
            } else {
                if (c == '"' && isFormula(cell)) quoted = !quoted;
                cell.append(c);
            }
        }
        out.add(withoutMarks(cell.toString()));
        return out;
    }

    private static boolean isFormula(CharSequence cell) {
        return cell.toString().stripLeading().startsWith("=");
    }

    private static String withoutMarks(String cell) {
        String s = cell.strip();
        if (s.length() > 1 && s.startsWith("`") && s.endsWith("`"))
            s = s.substring(1, s.length() - 1).strip();
        if (isFormula(s)) return s;
        return Markdown.text(MarkdownParser.inline(TableLine.withBreaks(s)));
    }

    // ----------------------------------------------------------------- CSV --

    /** A line "# Name" begins another sheet. */
    private static List<Sheet> csv(String text) {
        List<Sheet> out = new ArrayList<>();
        String heading = "";
        StringBuilder part = new StringBuilder();
        for (String line : (text + "\n# ").split("\n")) {
            if (!line.startsWith("# ")) {
                part.append(line).append('\n');
                continue;
            }
            List<List<String>> rows = csvRows(part.toString().strip());
            if (rows.stream().anyMatch(r -> r.size() > 1)) out.add(new Sheet(heading, rows));
            heading = line.substring(2).strip();
            part.setLength(0);
        }
        return out;
    }

    private static List<List<String>> csvRows(String s) {
        List<List<String>> rows = new ArrayList<>();
        if (s.isEmpty()) return rows;
        char separator = separator(s.split("\n", 2)[0]);
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i <= s.length(); i++) {
            boolean end = i == s.length();
            char c = end ? '\n' : s.charAt(i);
            if (quoted && !end) {
                if (s.startsWith("\"\"", i)) {
                    cell.append('"');
                    i++;
                } else if (c == '"') quoted = false;
                else cell.append(c);
            } else if (c == '"' && cell.toString().isBlank()) {
                quoted = true;
                cell.setLength(0);
            } else if (c == separator || c == '\n') {
                row.add(cell.toString());
                cell.setLength(0);
                if (c != '\n') continue;
                rows.add(row);
                row = new ArrayList<>();
            } else cell.append(c);
        }
        return rows;
    }

    private static char separator(String header) {
        if (header.contains("\t")) return '\t';
        return count(header, ';') > count(header, ',') ? ';' : ',';
    }

    private static long count(String s, char wanted) {
        return s.chars().filter(c -> c == wanted).count();
    }
}
