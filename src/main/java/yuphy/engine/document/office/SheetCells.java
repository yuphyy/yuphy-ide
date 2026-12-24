// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import com.google.gson.JsonElement;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Cells of a sheet that already exists. */
final class SheetCells {
    /** Such a text fits into an ordinary column. */
    private static final int ORDINARY_WIDTH = 8;

    private static final int WIDTH_OF_DAY = 11, WIDTH_OF_TIME = 18;

    /** The element with the rows. */
    private final Element data;

    private final WorkbookStyles styles;

    SheetCells(Document sheet, WorkbookStyles styles) throws IOException {
        this.data = Xml.first(sheet.getDocumentElement(), Xml.WORKBOOK, "sheetData");
        this.styles = styles;
        if (data == null) throw new IOException("the sheet has no cells");
    }

    /** The last row that has something in it, or null. */
    Element lastRow() {
        Element last = null;
        for (Element row : Xml.children(data, Xml.WORKBOOK, "row"))
            for (Element cell : Xml.children(row, Xml.WORKBOOK, "c"))
                if (cell.getFirstChild() != null) last = row;
        return last;
    }

    /** Styles by column for new rows: they look like the row above, unless that is the header. */
    Map<Integer, String> looksUnder(Element row) {
        Map<Integer, String> out = new LinkedHashMap<>();
        if (row == null || Integer.parseInt(row.getAttribute("r")) <= 1) return out;
        for (Element cell : Xml.children(row, Xml.WORKBOOK, "c"))
            if (cell.hasAttribute("s"))
                out.put(Columns.number(cell.getAttribute("r")), cell.getAttribute("s"));
        return out;
    }

    /**
     * @param look style of the cell when it has to be made, or null
     */
    void put(int x, int y, JsonElement json, String look) throws IOException {
        String address = Columns.name(x) + y;
        Element cell = cell(row(y), x, address, look);
        checkSharedFormula(cell, address);
        while (cell.getFirstChild() != null) cell.removeChild(cell.getFirstChild());
        cell.removeAttribute("t");
        if (json == null || json.isJsonNull()) return;
        if (!json.isJsonPrimitive())
            throw new IOException(
                    "The value of " + address + " must be a number, a text, true or false.");
        CellValue value = CellValue.of(json.getAsJsonPrimitive());
        if (value.style() != CellStyle.ORDINARY) {
            String style = styles.fitting(cell.getAttribute("s"), value.style());
            if (style == null)
                value = CellValue.text(json.getAsString().strip(), CellStyle.ORDINARY);
            else {
                if (!style.isEmpty()) cell.setAttribute("s", style);
                widen(x, width(value.style(), json.getAsString()));
            }
        }
        fill(cell, value);
    }

    private Element row(int y) {
        Element next = null;
        for (Element row : Xml.children(data, Xml.WORKBOOK, "row")) {
            String number = row.getAttribute("r");
            int n = number.isEmpty() ? 0 : Integer.parseInt(number);
            if (n == y) return withoutSpans(row);
            if (n > y) {
                next = row;
                break;
            }
        }
        Element row = Xml.create(data, "row");
        row.setAttribute("r", String.valueOf(y));
        data.insertBefore(row, next);
        return row;
    }

    /** The numbers of the first and the last cell only help to read faster. */
    private static Element withoutSpans(Element row) {
        row.removeAttribute("spans");
        return row;
    }

    private Element cell(Element row, int x, String address, String look) {
        Element next = null;
        for (Element cell : Xml.children(row, Xml.WORKBOOK, "c")) {
            int n = Columns.number(cell.getAttribute("r"));
            if (n == x) return cell;
            if (n > x) {
                next = cell;
                break;
            }
        }
        Element cell = Xml.create(data, "c");
        cell.setAttribute("r", address);
        if (look != null) cell.setAttribute("s", look);
        row.insertBefore(cell, next);
        return cell;
    }

    private static void checkSharedFormula(Element cell, String address) throws IOException {
        Element formula = Xml.first(cell, Xml.WORKBOOK, "f");
        if (formula == null || !formula.hasAttribute("ref")) return;
        String range = formula.getAttribute("ref");
        if (!range.equals(address))
            throw new IOException(
                    "The formula in %s also fills %s. Change all these cells by hand in Excel."
                            .formatted(address, range));
    }

    private static void fill(Element cell, CellValue value) {
        switch (value.kind()) {
            case FORMULA -> child(cell, "f", value.text());
            case NUMBER -> child(cell, "v", value.text());
            case BOOLEAN -> {
                cell.setAttribute("t", "b");
                child(cell, "v", value.text());
            }
            case TEXT -> {
                cell.setAttribute("t", "inlineStr");
                Element holder = Xml.create(cell, "is");
                cell.appendChild(holder);
                child(holder, "t", value.text())
                        .setAttributeNS(
                                "http://www.w3.org/XML/1998/namespace", "xml:space", "preserve");
            }
        }
    }

    private static Element child(Element parent, String name, String text) {
        Element e = Xml.create(parent, name);
        e.setTextContent(text);
        parent.appendChild(e);
        return e;
    }

    // ------------------------------------------------------------- columns --

    private static int width(CellStyle style, String typed) {
        return switch (style) {
            case TIME -> WIDTH_OF_TIME;
            case DAY -> WIDTH_OF_DAY;
            default -> typed.length() + 2;
        };
    }

    /** Instead of a date that does not fit Excel shows a row of # signs. */
    private void widen(int x, int width) {
        Element columns = Xml.first(data.getParentNode(), Xml.WORKBOOK, "cols"), next = null;
        if (columns != null)
            for (Element column : Xml.children(columns, Xml.WORKBOOK, "col")) {
                int from = Integer.parseInt(column.getAttribute("min")),
                        to = Integer.parseInt(column.getAttribute("max"));
                if (from <= x && x <= to) {
                    if (from == to && isNarrower(column, width)) setWidth(column, width);
                    return;
                }
                if (from > x) {
                    next = column;
                    break;
                }
            }
        if (width <= ORDINARY_WIDTH) return;
        if (columns == null) {
            columns = Xml.create(data, "cols");
            data.getParentNode().insertBefore(columns, data);
        }
        Element column = Xml.create(data, "col");
        column.setAttribute("min", String.valueOf(x));
        column.setAttribute("max", String.valueOf(x));
        setWidth(column, width);
        columns.insertBefore(column, next);
    }

    private static boolean isNarrower(Element column, int width) {
        String now = column.getAttribute("width");
        return !now.isEmpty() && Double.parseDouble(now) < width;
    }

    private static void setWidth(Element column, int width) {
        column.setAttribute("width", String.valueOf(width));
        column.setAttribute("customWidth", "1");
    }
}
