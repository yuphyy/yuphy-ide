// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import yuphy.engine.document.content.ColumnWidths;
import yuphy.engine.document.content.Markdown.Run;
import yuphy.engine.document.content.Markdown.Table;

import java.util.List;

/** A table on a slide. */
final class SlideTable {
    /** More rows hardly fit even with the smallest letters. */
    static final int MAX_ROWS = 16;

    /** Widths of columns are counted in larger units than the slide is. */
    private static final int UNITS = 100;

    private static final String NO_BORDERS =
            """
            <a:lnL w="0"><a:noFill/></a:lnL><a:lnR w="0"><a:noFill/></a:lnR>\
            <a:lnT w="0"><a:noFill/></a:lnT>\
            """;

    private final Table table;
    private final SlideParagraphs text;

    SlideTable(Table table, SlideParagraphs text) {
        this.table = table;
        this.text = text;
    }

    String xml(int id, long x, long y, long width, long rowHeight) {
        int[] widths = ColumnWidths.of(table, (int) (width / UNITS));
        StringBuilder out =
                new StringBuilder(
                        """
                        <p:graphicFrame>\
                        <p:nvGraphicFramePr><p:cNvPr id="%1$s" name="Table %1$s"/>\
                        <p:cNvGraphicFramePr><a:graphicFrameLocks noGrp="1"/>\
                        </p:cNvGraphicFramePr><p:nvPr/></p:nvGraphicFramePr>\
                        <p:xfrm><a:off x="%2$s" y="%3$s"/><a:ext cx="%4$s" cy="%5$s"/></p:xfrm>\
                        <a:graphic><a:graphicData\
                         uri="http://schemas.openxmlformats.org/drawingml/2006/table">\
                        <a:tbl><a:tblPr firstRow="1"/><a:tblGrid>\
                        """
                                .formatted(id, x, y, width, rowHeight * table.rows().size()));
        for (int w : widths) out.append("<a:gridCol w=\"").append((long) w * UNITS).append("\"/>");
        out.append("</a:tblGrid>");
        rows(out, rowHeight);
        return out.append("</a:tbl></a:graphicData></a:graphic></p:graphicFrame>").toString();
    }

    private void rows(StringBuilder out, long height) {
        boolean[] numeric = table.numericColumns();
        for (int y = 0; y < table.rows().size(); y++) {
            List<List<Run>> row = table.rows().get(y);
            out.append("<a:tr h=\"").append(height).append("\">");
            for (int x = 0; x < numeric.length; x++)
                out.append(cell(row.get(x), y == 0, numeric[x]));
            out.append("</a:tr>");
        }
    }

    private String cell(List<Run> runs, boolean header, boolean right) {
        String words =
                text.paragraph(right ? "<a:pPr algn=\"r\"/>" : "", runs, sizeOfLetters(), header)
                        .replace(
                                "dirty=\"0\"></a:rPr>",
                                "dirty=\"0\"><a:latin typeface=\"+mn-lt\"/></a:rPr>");
        return """
        <a:tc><a:txBody><a:bodyPr/><a:lstStyle/>%s</a:txBody>\
        <a:tcPr marL="100000" marR="100000" marT="50000" marB="50000" anchor="ctr">%s\
        <a:lnB w="9525"><a:solidFill><a:srgbClr val="C5CBD6"/></a:solidFill></a:lnB>%s\
        </a:tcPr></a:tc>\
        """
                .formatted(
                        words,
                        NO_BORDERS,
                        header
                                ? "<a:solidFill><a:srgbClr val=\"E9EDF5\"/></a:solidFill>"
                                : "<a:noFill/>");
    }

    private int sizeOfLetters() {
        int rows = table.rows().size();
        return rows <= 7 ? 1600 : rows <= 10 ? 1400 : rows <= 13 ? 1200 : 1000;
    }
}
