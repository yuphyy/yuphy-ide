// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.util.List;

/** Writes one sheet of a new workbook: a header that stays in sight, a filter, fitting columns. */
final class SheetWriter {
    /** Longer texts go over to the next line of their cell. */
    private static final int LONG_TEXT = 60;

    private static final int NARROWEST = 9, WIDEST = 60;

    /** The result of a formula is not known here. */
    private static final int WIDTH_OF_FORMULA = 12;

    private final Sheet sheet;
    private final Column[] columns;

    /** What the cells under the header have in common. */
    private static final class Column {
        boolean numbers, words;

        /** A formula among percents or dates shows a percent or a date too. */
        CellStyle ofFormulas = CellStyle.ORDINARY;

        int longest;

        void take(CellValue v) {
            boolean number = v.kind() == CellValue.Kind.NUMBER;
            if (v.kind() == CellValue.Kind.FORMULA || number && !v.style().isDate()) numbers = true;
            else if (v.kind() != CellValue.Kind.TEXT || !v.text().isEmpty())
                words = true; // dates begin at the left too
            if (v.style().isPercent()) ofFormulas = CellStyle.EXACT_PERCENT;
            else if (v.style() != CellStyle.ORDINARY) ofFormulas = v.style();
        }

        CellStyle header() {
            return numbers && !words ? CellStyle.HEADER_OF_NUMBERS : CellStyle.HEADER;
        }

        int width() {
            return Math.max(NARROWEST, Math.min(WIDEST, longest + 3));
        }
    }

    SheetWriter(Sheet sheet) {
        this.sheet = sheet;
        this.columns = new Column[sheet.columns()];
        for (int x = 0; x < columns.length; x++) columns[x] = new Column();
        for (List<String> row : sheet.rows().subList(1, sheet.rows().size()))
            for (int x = 0; x < row.size(); x++) columns[x].take(CellValue.of(row.get(x)));
    }

    String xml() {
        String cells = rows(), all = "A1:" + Columns.name(columns.length) + sheet.rows().size();
        return """
        <worksheet xmlns="%s"><sheetViews><sheetView workbookViewId="0">\
        <pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>\
        </sheetView></sheetViews><cols>%s</cols><sheetData>%s</sheetData>%s</worksheet>\
        """
                .formatted(
                        Xml.WORKBOOK,
                        widths(),
                        cells,
                        sheet.rows().size() > 2 ? "<autoFilter ref=\"" + all + "\"/>" : "");
    }

    private String widths() {
        StringBuilder out = new StringBuilder();
        for (int x = 0; x < columns.length; x++)
            out.append(
                    "<col min=\"%1$s\" max=\"%1$s\" width=\"%2$s\" customWidth=\"1\"/>"
                            .formatted(x + 1, columns[x].width()));
        return out.toString();
    }

    private String rows() {
        StringBuilder out = new StringBuilder();
        for (int y = 0; y < sheet.rows().size(); y++) {
            out.append("<row r=\"").append(y + 1).append("\">");
            List<String> row = sheet.rows().get(y);
            for (int x = 0; x < row.size(); x++)
                if (!row.get(x).isBlank()) cell(out, x, y, row.get(x));
            out.append("</row>");
        }
        return out.toString();
    }

    private void cell(StringBuilder out, int x, int y, String raw) {
        Column column = columns[x];
        CellValue v = y == 0 ? CellValue.text(raw.strip(), column.header()) : CellValue.of(raw);
        boolean formula = v.kind() == CellValue.Kind.FORMULA;
        int longest = raw.lines().mapToInt(String::length).max().orElse(0);
        column.longest = Math.max(column.longest, formula ? WIDTH_OF_FORMULA : longest);
        CellStyle style = v.style();
        if (formula) style = column.ofFormulas;
        else if (v.kind() == CellValue.Kind.TEXT
                && y > 0
                && (longest > LONG_TEXT || raw.contains("\n"))) style = CellStyle.LONG_TEXT;
        out.append("<c r=\"").append(Columns.name(x + 1)).append(y + 1).append('"');
        if (style != CellStyle.ORDINARY) out.append(" s=\"").append(style.ordinal()).append('"');
        String text = Xml.escape(v.text());
        out.append(
                switch (v.kind()) {
                    case FORMULA -> "><f>" + text + "</f></c>";
                    case NUMBER -> "><v>" + text + "</v></c>";
                    case BOOLEAN -> " t=\"b\"><v>" + text + "</v></c>";
                    case TEXT ->
                            " t=\"inlineStr\"><is><t xml:space=\"preserve\">"
                                    + text
                                    + "</t></is></c>";
                });
    }
}
