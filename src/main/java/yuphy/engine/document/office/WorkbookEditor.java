// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Changes cells of an Excel workbook; everything else in it stays as it was. */
public final class WorkbookEditor {
    private static final String BOOK = "xl/workbook.xml",
            BOOK_RELATIONS = "xl/_rels/workbook.xml.rels";
    private static final Pattern ADDRESS =
            Pattern.compile("\\$?([A-Za-z]{1,3})\\$?([1-9]\\d{0,6})");
    private static final Pattern END_OF_RANGE = Pattern.compile("(.*\\D)(\\d+)");

    /**
     * @param count how many cells were changed
     */
    public record Changed(byte[] data, int count) {}

    private final OfficeFile file;
    private final Document book, relations;
    private final String sheetName;
    private final Document sheet;
    private final SheetCells cells;
    private final WorkbookStyles styles;

    private WorkbookEditor(OfficeFile file, String wantedSheet) throws IOException {
        this.file = file;
        this.book = file.read(BOOK);
        this.relations = file.read(BOOK_RELATIONS);
        this.sheetName = partOf(find(wantedSheet));
        this.sheet = file.read(sheetName);
        this.styles = new WorkbookStyles(file);
        this.cells = new SheetCells(sheet, styles);
    }

    /**
     * @param sheet null for the first one
     * @param cells "B3" to a value: a number, a text, true, "=SUM(B1:B2)" or null to clear
     * @param rows rows to add under the last one
     */
    public static Changed change(byte[] file, String sheet, JsonObject cells, JsonArray rows)
            throws IOException {
        WorkbookEditor editor = new WorkbookEditor(OfficeFile.of(file), sheet);
        int count =
                (cells == null ? 0 : editor.put(cells)) + (rows == null ? 0 : editor.append(rows));
        if (count == 0) throw new IOException("Nothing to change: give cells or rows.");
        editor.save();
        return new Changed(editor.file.zip(), count);
    }

    // ----------------------------------------------------------- the sheet --

    private Element find(String wanted) throws IOException {
        List<Element> sheets = Xml.all(book, Xml.WORKBOOK, "sheet");
        if (sheets.isEmpty()) throw new IOException("the workbook has no sheets");
        if (wanted == null || wanted.isBlank()) return sheets.get(0);
        for (Element s : sheets)
            if (s.getAttribute("name").equalsIgnoreCase(wanted.strip())) return s;
        throw new IOException(
                "There is no sheet \"%s\". The sheets are: %s."
                        .formatted(
                                wanted,
                                String.join(
                                        ", ",
                                        sheets.stream()
                                                .map(s -> s.getAttribute("name"))
                                                .toList())));
    }

    private String partOf(Element sheet) throws IOException {
        String id = sheet.getAttributeNS(Xml.RELATIONSHIPS, "id");
        for (Element r : Xml.all(relations, Xml.PACKAGE, "Relationship"))
            if (r.getAttribute("Id").equals(id)) {
                String target = r.getAttribute("Target");
                return target.startsWith("/") ? target.substring(1) : "xl/" + target;
            }
        throw new IOException("the workbook is damaged");
    }

    private int put(JsonObject values) throws IOException {
        for (Map.Entry<String, JsonElement> e : values.entrySet()) {
            Matcher m = ADDRESS.matcher(e.getKey().strip());
            if (!m.matches())
                throw new IOException(
                        "\"%s\" is not the address of a cell. Use addresses like B3."
                                .formatted(e.getKey()));
            cells.put(Columns.number(m.group(1)), Integer.parseInt(m.group(2)), e.getValue(), null);
        }
        return values.size();
    }

    private int append(JsonArray rows) throws IOException {
        if (rows.isEmpty()) return 0;
        Element last = cells.lastRow();
        int before = last == null ? 0 : Integer.parseInt(last.getAttribute("r")), y = before;
        Map<Integer, String> looks = cells.looksUnder(last);
        int count = 0;
        for (JsonElement row : rows) {
            y++;
            if (!row.isJsonArray())
                throw new IOException("rows must be a list of lists of values.");
            int x = 0;
            for (JsonElement value : row.getAsJsonArray()) {
                x++;
                if (value.isJsonNull()) continue;
                cells.put(x, y, value, looks.get(x));
                count++;
            }
        }
        extendRanges(before, y);
        return count;
    }

    /** A filter and a table that ended at the old last row take in the new rows. */
    private void extendRanges(int from, int to) throws IOException {
        extendFilter(sheet.getDocumentElement(), from, to);
        String links = OfficeFile.relationsOf(sheetName);
        if (!file.has(links)) return;
        for (Element r : Xml.all(file.read(links), Xml.PACKAGE, "Relationship")) {
            if (!r.getAttribute("Type").endsWith("/table")) continue;
            String name = OfficeFile.resolve(sheetName, r.getAttribute("Target"));
            if (!file.has(name)) continue;
            Document document = file.read(name);
            Element table = document.getDocumentElement();
            if (hasTotals(table) || !extend(table, from, to)) continue;
            extendFilter(table, from, to);
            file.put(name, document);
        }
    }

    private static boolean hasTotals(Element table) {
        String totals = table.getAttribute("totalsRowCount");
        return !totals.isEmpty() && !totals.equals("0");
    }

    private static void extendFilter(Element parent, int from, int to) {
        Element filter = Xml.first(parent, Xml.WORKBOOK, "autoFilter");
        if (filter != null) extend(filter, from, to);
    }

    /**
     * @return false when the range ends at another row
     */
    private static boolean extend(Element range, int from, int to) {
        Matcher m = END_OF_RANGE.matcher(range.getAttribute("ref"));
        if (!m.matches() || Integer.parseInt(m.group(2)) != from) return false;
        range.setAttribute("ref", m.group(1) + to);
        return true;
    }

    // -------------------------------------------------------------- saving --

    private void save() throws IOException {
        Element size = Xml.first(sheet.getDocumentElement(), Xml.WORKBOOK, "dimension");
        if (size != null) Xml.remove(size);
        file.put(sheetName, sheet);
        styles.save();
        forgetResults();
        countEverythingAgain();
        file.put(BOOK, book);
        if (file.remove("xl/calcChain.xml")) forgetOrderOfCounting();
    }

    /** Results that were counted before the change are wrong now, on the other sheets too. */
    private void forgetResults() throws IOException {
        for (String name : file.names()) {
            if (!name.matches("xl/worksheets/[^/]+\\.xml")
                    || !new String(file.bytes(name), StandardCharsets.UTF_8).contains("f>"))
                continue;
            Document document = file.read(name);
            boolean changed = false;
            for (Element formula : Xml.all(document, Xml.WORKBOOK, "f")) {
                Element cell = (Element) formula.getParentNode();
                Element result = Xml.first(cell, Xml.WORKBOOK, "v");
                if (result == null) continue;
                cell.removeChild(result);
                cell.removeAttribute("t");
                changed = true;
            }
            if (changed) file.put(name, document);
        }
    }

    private void countEverythingAgain() {
        Element root = book.getDocumentElement();
        Element settings = Xml.first(root, Xml.WORKBOOK, "calcPr");
        if (settings == null) {
            settings = Xml.create(root, "calcPr");
            Element before = null; // Excel is strict about the order
            for (String name :
                    List.of("sheets", "functionGroups", "externalReferences", "definedNames")) {
                Element e = Xml.first(root, Xml.WORKBOOK, name);
                if (e != null) before = e;
            }
            root.insertBefore(settings, before == null ? null : before.getNextSibling());
        }
        settings.setAttribute("fullCalcOnLoad", "1");
    }

    /** The old order may name cells that are no formulas now. */
    private void forgetOrderOfCounting() throws IOException {
        for (Element r : Xml.all(relations, Xml.PACKAGE, "Relationship"))
            if (r.getAttribute("Target").endsWith("calcChain.xml")) Xml.remove(r);
        file.put(BOOK_RELATIONS, relations);
        Document types = file.read(ContentTypes.NAME);
        for (Element o : Xml.all(types, "*", "Override"))
            if (o.getAttribute("PartName").endsWith("/calcChain.xml")) Xml.remove(o);
        file.put(ContentTypes.NAME, types);
    }
}
