// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import yuphy.engine.document.content.ColumnWidths;
import yuphy.engine.document.content.Markdown.Block;
import yuphy.engine.document.content.Markdown.Code;
import yuphy.engine.document.content.Markdown.Heading;
import yuphy.engine.document.content.Markdown.Image;
import yuphy.engine.document.content.Markdown.Item;
import yuphy.engine.document.content.Markdown.PageBreak;
import yuphy.engine.document.content.Markdown.Paragraph;
import yuphy.engine.document.content.Markdown.Quote;
import yuphy.engine.document.content.Markdown.Rule;
import yuphy.engine.document.content.Markdown.Run;
import yuphy.engine.document.content.Markdown.Table;
import yuphy.engine.document.content.Picture;
import yuphy.engine.document.content.Pictures;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Makes Word documents. */
public final class WordWriter {
    private static final String NAMESPACES =
            """
            xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"\
             xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"\
             xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"\
             xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"\
             xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"\
            """;

    /** A4 with margins of 2 cm, in twentieths of a point. */
    private static final int PAGE_WIDTH = 11906, PAGE_HEIGHT = 16838, MARGIN = 1134;

    private static final int TEXT_WIDTH = PAGE_WIDTH - 2 * MARGIN;

    /** English Metric Units, in which pictures are measured: 914400 to an inch. */
    private static final int EMU_IN_TWENTIETH = 635, EMU_IN_PIXEL = 9525;

    private static final double MAX_PICTURE_HEIGHT = 9_000_000;

    /** The list of numbering.xml for all the bullets. */
    private static final int BULLETS = 1;

    private final Pictures pictures;
    private final List<String> notes;
    private final StringBuilder body = new StringBuilder();
    private final StringBuilder numberedLists = new StringBuilder();
    private final Relations relations = new Relations();
    private final Map<String, byte[]> media = new LinkedHashMap<>();
    private int lists = BULLETS;

    /** The numbered list that goes on, 0 when there is none. */
    private int list;

    private WordWriter(Pictures pictures, List<String> notes) {
        this.pictures = pictures;
        this.notes = notes;
        relations.add("styles", "styles.xml");
        relations.add("numbering", "numbering.xml");
    }

    /**
     * @param notes gets what the document could not take in
     */
    public static byte[] create(List<Block> blocks, Pictures pictures, List<String> notes)
            throws IOException {
        WordWriter writer = new WordWriter(pictures, notes);
        for (Block block : blocks) writer.block(block);
        return writer.file();
    }

    // -------------------------------------------------------------- blocks --

    private void block(Block block) {
        if (!(block instanceof Item)) list = 0;
        switch (block) {
            case Heading h -> paragraph(style("Heading" + h.level()), h.runs());
            case Paragraph p -> paragraph("", p.runs());
            case Quote q -> paragraph(style("Quote"), q.runs());
            case Item i -> item(i);
            case Code c -> code(c);
            case Table t -> table(t);
            case Image i -> image(i);
            case Rule r ->
                    body.append(
                            """
                            <w:p><w:pPr><w:pBdr>\
                            <w:bottom w:val="single" w:sz="6" w:space="1" w:color="C5CBD6"/>\
                            </w:pBdr></w:pPr></w:p>\
                            """);
            case PageBreak b -> body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>");
        }
    }

    private static String style(String name) {
        return "<w:pStyle w:val=\"" + name + "\"/>";
    }

    private void paragraph(String look, List<Run> runs) {
        body.append("<w:p>");
        if (!look.isEmpty()) body.append("<w:pPr>").append(look).append("</w:pPr>");
        runs(runs, false);
        body.append("</w:p>");
    }

    private void item(Item i) {
        int number = BULLETS;
        if (i.number() > 0) {
            if (list == 0 || i.depth() == 0 && i.number() == 1) list = numberedList(i.number());
            number = list;
        }
        paragraph(
                style("ListParagraph")
                        + "<w:numPr><w:ilvl w:val=\"%s\"/><w:numId w:val=\"%s\"/></w:numPr>"
                                .formatted(i.depth(), number),
                i.runs());
    }

    /** Every numbered list counts from its own beginning. */
    private int numberedList(int first) {
        numberedLists.append(
                """
                <w:num w:numId="%s"><w:abstractNumId w:val="1"/>\
                <w:lvlOverride w:ilvl="0"><w:startOverride w:val="%s"/></w:lvlOverride></w:num>\
                """
                        .formatted(++lists, first));
        return lists;
    }

    private void code(Code c) {
        body.append("<w:p><w:pPr>").append(style("Code")).append("</w:pPr><w:r>");
        text(c.text());
        body.append("</w:r></w:p>");
    }

    private void table(Table t) {
        int[] widths = ColumnWidths.of(t, TEXT_WIDTH);
        boolean[] numeric = t.numericColumns();
        body.append(
                """
                <w:tbl><w:tblPr><w:tblStyle w:val="TableGrid"/>\
                <w:tblW w:w="%s" w:type="dxa"/><w:tblLayout w:type="fixed"/></w:tblPr><w:tblGrid>\
                """
                        .formatted(TEXT_WIDTH));
        for (int width : widths) body.append("<w:gridCol w:w=\"").append(width).append("\"/>");
        body.append("</w:tblGrid>");
        for (int y = 0; y < t.rows().size(); y++) {
            boolean header = y == 0;
            body.append("<w:tr><w:trPr><w:cantSplit/>")
                    .append(header ? "<w:tblHeader/>" : "")
                    .append("</w:trPr>");
            for (int x = 0; x < widths.length; x++)
                cell(t.rows().get(y).get(x), widths[x], header, numeric[x]);
            body.append("</w:tr>");
        }
        body.append("</w:tbl><w:p><w:pPr><w:spacing w:after=\"60\"/></w:pPr></w:p>");
    }

    private void cell(List<Run> runs, int width, boolean header, boolean right) {
        body.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(width).append("\" w:type=\"dxa\"/>");
        if (header) body.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"E9EDF5\"/>");
        body.append("</w:tcPr><w:p><w:pPr><w:spacing w:after=\"0\"/>");
        if (right) body.append("<w:jc w:val=\"right\"/>");
        body.append("</w:pPr>");
        runs(runs, header);
        body.append("</w:p></w:tc>");
    }

    private void image(Image i) {
        Picture p = pictures.get(i.path());
        if (p == null) {
            notes.add("The picture " + i.path() + " was not found, so it is not in the document.");
            return;
        }
        int number = media.size() + 1;
        String file = "media/image" + number + "." + p.type();
        media.put("word/" + file, p.data());
        double width = p.width() * (double) EMU_IN_PIXEL,
                height = p.height() * (double) EMU_IN_PIXEL;
        double fits =
                Math.min(
                        1,
                        Math.min(
                                TEXT_WIDTH * (double) EMU_IN_TWENTIETH / width,
                                MAX_PICTURE_HEIGHT / height));
        body.append(
                """
                <w:p><w:pPr><w:jc w:val="center"/></w:pPr><w:r><w:drawing>\
                <wp:inline distT="0" distB="0" distL="0" distR="0">\
                <wp:extent cx="%1$s" cy="%2$s"/>\
                <wp:docPr id="%3$s" name="Picture %3$s" descr="%4$s"/>\
                <a:graphic><a:graphicData\
                 uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic>\
                <pic:nvPicPr><pic:cNvPr id="%3$s" name="Picture %3$s"/><pic:cNvPicPr/>\
                </pic:nvPicPr>\
                <pic:blipFill><a:blip r:embed="%5$s"/><a:stretch><a:fillRect/></a:stretch>\
                </pic:blipFill>\
                <pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="%1$s" cy="%2$s"/></a:xfrm>\
                <a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>\
                </pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>\
                """
                        .formatted(
                                (long) (width * fits),
                                (long) (height * fits),
                                number,
                                Xml.escape(i.alt()),
                                relations.add("image", file)));
    }

    // --------------------------------------------------------------- lines --

    private void runs(List<Run> runs, boolean bold) {
        for (Run r : runs) {
            if (r.opens())
                body.append("<w:hyperlink r:id=\"")
                        .append(relations.addLink(r.link()))
                        .append("\">");
            String look = look(r, bold);
            body.append("<w:r>");
            if (!look.isEmpty()) body.append("<w:rPr>").append(look).append("</w:rPr>");
            text(r.text());
            body.append("</w:r>");
            if (r.opens()) body.append("</w:hyperlink>");
        }
    }

    /** The order of the marks is the one Word asks for. */
    private static String look(Run r, boolean bold) {
        return (r.opens() ? "<w:rStyle w:val=\"Hyperlink\"/>" : "")
                + (r.code()
                        ? "<w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\" w:cs=\"Consolas\"/>"
                        : "")
                + (r.bold() || bold ? "<w:b/>" : "")
                + (r.italic() ? "<w:i/>" : "")
                + (r.strike() ? "<w:strike/>" : "")
                + (r.code()
                        ? "<w:sz w:val=\"20\"/>"
                                + "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F1F3F7\"/>"
                        : "");
    }

    private void text(String s) {
        String[] lines = s.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) body.append("<w:br/>");
            if (lines[i].isEmpty()) continue;
            String begin = "<w:t xml:space=\"preserve\">", end = "</w:t>";
            body.append(begin)
                    .append(Xml.escape(lines[i]).replace("\t", end + "<w:tab/>" + begin))
                    .append(end);
        }
    }

    // ------------------------------------------------------------ the file --

    private byte[] file() throws IOException {
        ContentTypes types = new ContentTypes().withPictures();
        types.part("word/document.xml", "wordprocessingml.document.main");
        types.part("word/styles.xml", "wordprocessingml.styles");
        types.part("word/numbering.xml", "wordprocessingml.numbering");
        types.part("word/footer1.xml", "wordprocessingml.footer");
        Relations root = new Relations();
        root.add("officeDocument", "word/document.xml");
        String footer = relations.add("footer", "footer1.xml");

        OfficeFile file = new OfficeFile();
        file.put(ContentTypes.NAME, types.xml());
        file.put("_rels/.rels", root.xml());
        file.put("word/document.xml", document(footer));
        file.put("word/_rels/document.xml.rels", relations.xml());
        file.put("word/styles.xml", Xml.resource("word/styles.xml"));
        file.put("word/numbering.xml", numbering());
        file.put("word/footer1.xml", Xml.resource("word/footer.xml"));
        media.forEach(file::put);
        return file.zip();
    }

    private String document(String footer) {
        return """
        <w:document %s><w:body>%s<w:sectPr><w:footerReference w:type="default" r:id="%s"/>\
        <w:pgSz w:w="%s" w:h="%s"/>\
        <w:pgMar w:top="%6$s" w:right="%6$s" w:bottom="%6$s" w:left="%6$s"\
         w:header="600" w:footer="600" w:gutter="0"/></w:sectPr></w:body></w:document>\
        """
                .formatted(NAMESPACES, body, footer, PAGE_WIDTH, PAGE_HEIGHT, MARGIN);
    }

    private String numbering() throws IOException {
        String end = "</w:numbering>";
        return Xml.resource("word/numbering.xml").replace(end, numberedLists + end);
    }
}
