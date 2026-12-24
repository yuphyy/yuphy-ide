// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import yuphy.engine.common.Lang;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Makes Excel workbooks. */
public final class WorkbookWriter {
    /** Excel allows no more. */
    private static final int LONGEST_NAME = 31;

    private WorkbookWriter() {}

    /**
     * @param content Markdown tables, each for its own sheet, or CSV
     */
    public static byte[] create(String content) throws IOException {
        List<Sheet> sheets = SheetParser.parse(content);
        if (sheets.isEmpty())
            throw new IOException(
                    "There is no table in the text. Write a Markdown table for every sheet, with a"
                            + " heading before it as the name of the sheet, or CSV.");
        ContentTypes types = new ContentTypes();
        types.part("xl/workbook.xml", "spreadsheetml.sheet.main");
        types.part("xl/styles.xml", "spreadsheetml.styles");
        Relations root = new Relations(), relations = new Relations();
        root.add("officeDocument", "xl/workbook.xml");
        StringBuilder list = new StringBuilder();
        List<String> names = names(sheets);
        for (int i = 1; i <= sheets.size(); i++) {
            types.part(sheetName(i), "spreadsheetml.worksheet");
            list.append(
                    "<sheet name=\"%s\" sheetId=\"%s\" r:id=\"%s\"/>"
                            .formatted(
                                    Xml.escape(names.get(i - 1)),
                                    i,
                                    relations.add("worksheet", "worksheets/sheet" + i + ".xml")));
        }
        relations.add("styles", "styles.xml");

        OfficeFile file = new OfficeFile();
        file.put(ContentTypes.NAME, types.xml());
        file.put("_rels/.rels", root.xml());
        file.put(
                "xl/workbook.xml",
                """
                <workbook xmlns="%s" xmlns:r="%s"><sheets>%s</sheets>\
                <calcPr calcId="191029" fullCalcOnLoad="1"/></workbook>\
                """
                        .formatted(Xml.WORKBOOK, Xml.RELATIONSHIPS, list));
        file.put("xl/_rels/workbook.xml.rels", relations.xml());
        file.put("xl/styles.xml", Xml.resource("workbook/styles.xml"));
        for (int i = 1; i <= sheets.size(); i++)
            file.put(sheetName(i), new SheetWriter(sheets.get(i - 1)).xml());
        return file.zip();
    }

    private static String sheetName(int number) {
        return "xl/worksheets/sheet" + number + ".xml";
    }

    private static List<String> names(List<Sheet> sheets) {
        List<String> names = new ArrayList<>();
        for (Sheet s : sheets) names.add(allowedName(s.name(), names));
        return names;
    }

    /** Without the signs Excel does not allow, not too long and not like the ones before. */
    private static String allowedName(String wanted, List<String> taken) {
        String base =
                wanted.replaceAll("[\\\\/?*\\[\\]:]", " ")
                        .replaceAll("\\s+", " ")
                        .strip()
                        .replaceAll("^'+|'+$", "");
        if (base.isEmpty()) base = Lang.t("Sheet", "Лист") + (taken.size() + 1);
        if (base.length() > LONGEST_NAME) base = base.substring(0, LONGEST_NAME).strip();
        String name = base;
        for (int n = 2; taken.stream().anyMatch(name::equalsIgnoreCase); n++) {
            String end = " " + n;
            name = base.substring(0, Math.min(base.length(), LONGEST_NAME - end.length())) + end;
        }
        return name;
    }
}
