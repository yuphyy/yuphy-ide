// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Styles of a workbook that already exists: a date written into an ordinary cell needs one that
 * shows it as a date.
 */
final class WorkbookStyles {
    private static final String NAME = "xl/styles.xml";

    private final OfficeFile file;
    private final Map<String, String> made = new HashMap<>();

    /** Read when the first value needs a style. */
    private Document document;

    private Element cells;

    WorkbookStyles(OfficeFile file) {
        this.file = file;
    }

    /**
     * The style for a value: the one the cell has when that shows it well, otherwise a copy of it
     * with another format.
     *
     * @param now the style of the cell, may be empty
     * @return null when the workbook does not have what is needed
     */
    String fitting(String now, CellStyle wanted) throws IOException {
        if (document == null) {
            if (!file.has(NAME)) return null;
            document = file.read(NAME);
            cells = Xml.first(document.getDocumentElement(), Xml.WORKBOOK, "cellXfs");
        }
        if (cells == null) return null;
        List<Element> all = Xml.children(cells, Xml.WORKBOOK, "xf");
        int number = now.isEmpty() ? 0 : Integer.parseInt(now);
        if (number >= all.size()) return null;
        Element own = all.get(number);
        String id = own.getAttribute("numFmtId");
        int format = id.isEmpty() ? 0 : Integer.parseInt(id);
        if (wanted.fits(format, patternOf(format))) return now;
        return made.computeIfAbsent(number + ":" + wanted, k -> copy(own, wanted, all.size()));
    }

    /** Empty for the formats of Excel itself. */
    private String patternOf(int format) {
        String pattern = "";
        for (Element f : Xml.all(document, Xml.WORKBOOK, "numFmt"))
            if (f.getAttribute("numFmtId").equals(String.valueOf(format)))
                pattern = CellStyle.bare(f.getAttribute("formatCode"));
        return pattern;
    }

    private String copy(Element own, CellStyle wanted, int count) {
        Element copy = (Element) own.cloneNode(true);
        copy.setAttribute("numFmtId", String.valueOf(wanted.format));
        copy.setAttribute("applyNumberFormat", "1");
        cells.appendChild(copy);
        cells.setAttribute("count", String.valueOf(count + 1));
        return String.valueOf(count);
    }

    void save() throws IOException {
        if (!made.isEmpty()) file.put(NAME, document);
    }
}
