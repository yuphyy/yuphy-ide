// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import static yuphy.engine.document.office.TableRequest.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

import javax.xml.stream.XMLStreamReader;

/** A selected rectangle, resolving only the shared strings referenced by its visible cells. */
final class WorkbookRange extends XmlScanner {
    private static final java.util.regex.Pattern ADDRESS =
            java.util.regex.Pattern.compile("[A-Z]{1,3}[1-9][0-9]{0,6}");
    private final TableCells cells;
    private final Area area;
    private final TableStyles styles = new TableStyles();
    private final StringBuilder value = new StringBuilder();
    private int row, column, style;
    private boolean inRow, inCell, selected, formula, collect, phonetic, root, body, seen;
    private boolean epoch1904, hasValue;
    private int rowStyle;
    private String type;

    private WorkbookRange(TableCells cells) {
        this.cells = cells;
        area = cells.area;
    }

    static void read(Path path, TableCells cells) throws IOException {
        try (var zip = new OfficeArchive(path, cells.current)) {
            zip.validate();
            var pass = new WorkbookRange(cells);
            String part = pass.select(zip);
            String styles = resource(zip, "styles");
            if (styles != null) pass.styles.scan(zip, styles);
            zip.streamSheet(part);
            pass.scan(zip, part);
            if (!pass.root || !pass.seen || pass.row < pass.area.bottom()) throw invalid();
            if (!cells.strings.isEmpty()) {
                String strings = resource(zip, "sharedStrings");
                if (strings == null) throw invalid();
                new SelectedStrings(cells).scan(zip, strings);
            }
        }
    }

    private static String resource(OfficeArchive archive, String type) throws IOException {
        var parts = PartLinks.of(archive, WorkbookText.BOOK, type).all();
        if (parts.isEmpty()) return null;
        String expected = "xl/" + type + ".xml";
        if (parts.size() != 1 || !parts.contains(expected)) throw invalid();
        return expected;
    }

    private String select(OfficeArchive archive) throws IOException {
        var links = PartLinks.of(archive, WorkbookText.BOOK, "worksheet");
        Set<String> names = new HashSet<>(), targets = new HashSet<>();
        var book =
                new XmlScanner() {
                    String chosen;

                    @Override
                    void begin(String name, XMLStreamReader e) throws IOException {
                        if (!Xml.WORKBOOK.equals(e.getNamespaceURI())) return;
                        if (name.equals("workbookPr")) epoch1904 = flag(e, "date1904");
                        if (!name.equals("sheet")) return;
                        String label = e.getAttributeValue(null, "name"), part = links.target(e);
                        if (label == null
                                || label.length() > 31
                                || !names.add(label.toUpperCase(Locale.ROOT))
                                || names.size() > 4096) throw invalid();
                        if (part != null && !targets.add(part.toLowerCase(Locale.ROOT)))
                            throw invalid();
                        if (!label.equals(cells.request.sheet())) return;
                        String state = e.getAttributeValue(null, "state");
                        if (state != null && !state.equals("visible")) throw hidden();
                        if (part == null || !part.matches("xl/worksheets/[^/]+\\.xml"))
                            throw invalid();
                        chosen = part;
                    }
                };
        book.scan(archive, WorkbookText.BOOK);
        if (book.chosen == null) throw invalid();
        return book.chosen;
    }

    private static boolean flag(XMLStreamReader e, String name) {
        String value = e.getAttributeValue(null, name);
        return value != null && !value.equals("0") && !value.equalsIgnoreCase("false");
    }

    private static boolean invisible(XMLStreamReader e, String dimension) {
        String size = e.getAttributeValue(null, dimension);
        return flag(e, "hidden") || size != null && !(Double.parseDouble(size) > 0);
    }

    @Override
    void begin(String name, XMLStreamReader e) throws IOException {
        if (!root) {
            if (!name.equals("worksheet") || !Xml.WORKBOOK.equals(e.getNamespaceURI()))
                throw invalid();
            root = true;
        }
        if (!Xml.WORKBOOK.equals(e.getNamespaceURI())) {
            if (body || name.equals("col") || name.equals("sheetData")) throw invalid();
            return;
        }
        switch (name) {
            case "sheetFormatPr" -> {
                if (flag(e, "zeroHeight")) throw hidden();
            }
            case "col" -> {
                int min = Integer.parseInt(e.getAttributeValue(null, "min")),
                        max = Integer.parseInt(e.getAttributeValue(null, "max"));
                if (min < 1 || max < min || max > 16384 || seen) throw invalid();
                if (min <= area.right() && max >= area.left()) {
                    if (invisible(e, "width")) throw hidden();
                    String styleId = e.getAttributeValue(null, "style");
                    if (styleId != null
                            && !styles.get(Integer.parseInt(styleId))
                                    .equals(TableStyles.Style.STANDARD)) throw unclear();
                }
            }
            case "sheetData" -> {
                if (seen) throw invalid();
                seen = body = true;
            }
            case "row" -> {
                if (!body || inRow) throw invalid();
                String r = e.getAttributeValue(null, "r");
                int next = r == null ? row + 1 : Integer.parseInt(r);
                if (next <= row || next > 1048576) throw invalid();
                row = next;
                column = 0;
                inRow = true;
                if (row >= area.top() && row <= area.bottom()) {
                    if (invisible(e, "ht")) throw hidden();
                    String styleId = e.getAttributeValue(null, "s");
                    rowStyle = styleId == null ? 0 : Integer.parseInt(styleId);
                    styles.get(rowStyle);
                }
            }
            case "c" -> startCell(e);
            case "rPh" -> phonetic = true;
            case "t", "v" -> {
                if (selected && !phonetic) {
                    boolean inline = name.equals("t");
                    if (collect || inline != type.equals("inlineStr") || !inline && hasValue)
                        throw invalid();
                    hasValue = collect = true;
                }
            }
            case "f" -> {
                if (selected) {
                    if (formula || hasValue) throw invalid();
                    formula = true;
                }
            }
            default -> {}
        }
    }

    private void startCell(XMLStreamReader e) throws IOException {
        if (!inRow || inCell) throw invalid();
        inCell = true;
        selected = false;
        if (row < area.top() || row > area.bottom()) return;
        String address = e.getAttributeValue(null, "r");
        int next = column + 1;
        if (address != null) {
            if (!ADDRESS.matcher(address).matches() || !address.endsWith(Integer.toString(row)))
                throw invalid();
            next = Columns.number(address);
            if (!address.equals(Columns.name(next) + row)) throw invalid();
        }
        if (next <= column || next > 16384) throw invalid();
        column = next;
        selected = area.includes(row, column);
        if (!selected) return;
        type = Objects.requireNonNullElse(e.getAttributeValue(null, "t"), "n");
        String s = e.getAttributeValue(null, "s");
        style = s == null ? rowStyle : Integer.parseInt(s);
        value.setLength(0);
        formula = hasValue = false;
    }

    @Override
    void characters(XMLStreamReader e) throws IOException {
        if (collect) append(e, value);
    }

    private static void append(XMLStreamReader e, StringBuilder text) throws IOException {
        if (text.length() + e.getTextLength() > TableCells.FIELD_LIMIT) throw tooLarge();
        text.append(e.getTextCharacters(), e.getTextStart(), e.getTextLength());
    }

    @Override
    void end(String name) throws IOException {
        switch (name) {
            case "sheetData" -> body = false;
            case "row" -> inRow = false;
            case "rPh" -> phonetic = false;
            case "t", "v" -> collect = false;
            case "c" -> {
                if (selected) commit();
                selected = inCell = false;
            }
            default -> {}
        }
    }

    private void commit() throws IOException {
        var format = styles.get(style);
        String raw = value.toString();
        int index = -1;
        String kind;
        if (formula)
            kind = raw.isEmpty() ? "missing cache" : type.equals("e") ? "formula error" : "formula";
        else if (raw.isEmpty()) kind = "empty";
        else
            switch (type) {
                case "s" -> {
                    index = Integer.parseInt(raw);
                    if (index < 0) throw invalid();
                    raw = "";
                    kind = "text";
                }
                case "b" -> kind = "boolean";
                case "str", "inlineStr" -> kind = "text";
                case "d" -> kind = "date";
                case "e" -> kind = "error";
                case "n" -> {
                    if (!TableCells.NUMBER.matcher(raw).matches()) throw invalid();
                    kind = format.type();
                    if (kind.equals("date serial") && !epoch1904) {
                        double days = Double.parseDouble(raw);
                        if (days >= 61 && days < 2958466) {
                            raw = SheetText.date(days, raw);
                            kind = "date";
                        }
                    }
                }
                default -> throw invalid();
            }
        cells.add(row, column, kind, raw, index, format.code());
    }

    private static final class SelectedStrings extends XmlScanner {
        private final TableCells cells;
        private final StringBuilder value = new StringBuilder();
        private int index = -1;
        private boolean item, needed, letters, phonetic;

        SelectedStrings(TableCells cells) {
            this.cells = cells;
        }

        @Override
        void begin(String name, XMLStreamReader e) throws IOException {
            if (!Xml.WORKBOOK.equals(e.getNamespaceURI())) throw invalid();
            switch (name) {
                case "si" -> {
                    if (item) throw invalid();
                    item = true;
                    needed = cells.strings.containsKey(++index);
                    value.setLength(0);
                }
                case "rPh" -> phonetic = true;
                case "t" -> letters = needed && !phonetic;
                default -> {}
            }
        }

        @Override
        void end(String name) throws IOException {
            switch (name) {
                case "si" -> {
                    if (needed) cells.resolve(index, value.toString());
                    item = needed = false;
                }
                case "rPh" -> phonetic = false;
                case "t" -> letters = false;
                default -> {}
            }
        }

        @Override
        void characters(XMLStreamReader e) throws IOException {
            if (letters) append(e, value);
        }
    }
}
