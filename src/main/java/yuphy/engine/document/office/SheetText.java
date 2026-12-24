// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.time.LocalDateTime;
import java.util.List;
import java.util.TreeMap;

import javax.xml.stream.XMLStreamReader;

/** Rows of one sheet as text. */
final class SheetText extends XmlScanner {
    /** Excel has no dates before 1900 and after 9999. */
    private static final double FIRST_DAY = 1, LAST_DAY = 2_958_465;

    private final List<String> sharedStrings;
    private final List<Boolean> dateStyles;
    private final int limit;
    private final StringBuilder rows = new StringBuilder();
    private int width;

    private final TreeMap<Integer, String> row = new TreeMap<>();
    private int rowNumber, column, style;
    private String type = "";

    /** Null when the cell has none. */
    private StringBuilder value, formula;

    /** Where the letters go now. */
    private StringBuilder into;

    /**
     * @param dateStyles whether a style shows a number as a date
     * @param limit how many letters are enough
     */
    SheetText(List<String> sharedStrings, List<Boolean> dateStyles, int limit) {
        this.sharedStrings = sharedStrings;
        this.dateStyles = dateStyles;
        this.limit = limit;
    }

    CharSequence rows() {
        return rows;
    }

    /** Number of the last column that has something. */
    int width() {
        return width;
    }

    @Override
    boolean enough() {
        return rows.length() > limit;
    }

    @Override
    void begin(String name, XMLStreamReader e) {
        switch (name) {
            case "row" -> {
                String number = e.getAttributeValue(null, "r");
                rowNumber = number == null ? rowNumber + 1 : Integer.parseInt(number);
                column = 0;
                row.clear();
            }
            case "c" -> beginCell(e);
            case "f" -> into = formula = new StringBuilder();
            case "v" -> into = value = new StringBuilder();
            case "t" -> {
                if (value == null) value = new StringBuilder();
                into = value;
            }
            default -> {}
        }
    }

    private void beginCell(XMLStreamReader e) {
        String address = e.getAttributeValue(null, "r"),
                kind = e.getAttributeValue(null, "t"),
                look = e.getAttributeValue(null, "s");
        column = address == null ? column + 1 : Columns.number(address);
        type = kind == null ? "" : kind;
        style = look == null ? 0 : Integer.parseInt(look);
        value = null;
        formula = null;
    }

    @Override
    void text(String s) {
        if (into != null) into.append(s);
    }

    @Override
    void end(String name) {
        switch (name) {
            case "f", "v", "t" -> into = null;
            case "c" -> endCell();
            case "row" -> endRow();
            default -> {}
        }
    }

    private void endCell() {
        String text = value == null ? "" : shown(value.toString());
        if (formula != null)
            text +=
                    (text.isEmpty() ? "" : " ")
                            + (formula.isEmpty() ? "{=…}" : "{=" + formula + "}");
        if (!text.isEmpty()) row.put(column, text.replaceAll("[\\t\\r\\n]+", " "));
    }

    private void endRow() {
        if (row.isEmpty()) return;
        width = Math.max(width, row.lastKey());
        rows.append(rowNumber);
        for (int i = 1; i <= row.lastKey(); i++) rows.append('\t').append(row.getOrDefault(i, ""));
        rows.append('\n');
        row.clear();
    }

    /** What Excel shows for a value. */
    private String shown(String v) {
        try {
            return switch (type) {
                case "s" -> {
                    int i = Integer.parseInt(v.trim());
                    yield i >= 0 && i < sharedStrings.size() ? sharedStrings.get(i) : v;
                }
                case "b" -> v.equals("1") ? "TRUE" : "FALSE";
                case "", "n" ->
                        style < dateStyles.size() && dateStyles.get(style)
                                ? date(Double.parseDouble(v), v)
                                : v;
                default -> v;
            };
        } catch (NumberFormatException e) {
            return v;
        }
    }

    private static String date(double days, String otherwise) {
        if (days < FIRST_DAY || days > LAST_DAY) return otherwise;
        LocalDateTime t =
                CellValue.DAY_ZERO
                        .atStartOfDay()
                        .plusSeconds(Math.round(days * CellValue.SECONDS_IN_DAY));
        boolean onlyDay = t.toLocalTime().toSecondOfDay() == 0;
        return onlyDay ? t.toLocalDate().toString() : t.toString().replace('T', ' ');
    }
}
