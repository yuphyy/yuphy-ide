// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import yuphy.engine.document.content.Markdown.Block;
import yuphy.engine.document.content.Markdown.Code;
import yuphy.engine.document.content.Markdown.Heading;
import yuphy.engine.document.content.Markdown.Item;
import yuphy.engine.document.content.Markdown.Paragraph;
import yuphy.engine.document.content.Markdown.Quote;
import yuphy.engine.document.content.Markdown.Run;

import java.util.List;

/** Paragraphs of a slide. Sizes of letters are in hundredths of a point. */
final class SlideParagraphs {
    private static final int SMALLEST = 1200, LARGEST_CODE = 1400;
    private static final int MAX_LEVEL = 4;

    /** A paragraph without a bullet must not hang like one. */
    private static final String NO_BULLET = "<a:pPr marL=\"0\" indent=\"0\">%s<a:buNone/></a:pPr>";

    private final Relations relations;

    SlideParagraphs(Relations relations) {
        this.relations = relations;
    }

    /** A paragraph that looks as the layout says. */
    String line(List<Run> runs) {
        return paragraph("", runs, 0, false);
    }

    /**
     * @param lines about how many lines the text takes: much text gets smaller letters
     */
    String body(List<Block> text, int lines) {
        int size =
                lines <= 9
                        ? 2000
                        : lines <= 12 ? 1800 : lines <= 15 ? 1600 : lines <= 19 ? 1400 : SMALLEST;
        StringBuilder out = new StringBuilder();
        for (Block b : text) out.append(block(b, size));
        return out.toString();
    }

    private String block(Block block, int size) {
        return switch (block) {
            case Heading h ->
                    paragraph(
                            NO_BULLET.formatted("<a:spcBef><a:spcPts val=\"900\"/></a:spcBef>"),
                            h.runs(),
                            size,
                            true);
            case Paragraph p -> paragraph(NO_BULLET.formatted(""), p.runs(), size, false);
            case Quote q ->
                    paragraph(
                            NO_BULLET.formatted(""),
                            q.runs().stream().map(Run::asItalic).toList(),
                            size,
                            false);
            case Item i -> item(i, size);
            case Code c -> code(c, Math.min(size, LARGEST_CODE));
            default -> "";
        };
    }

    private String item(Item i, int size) {
        int level = Math.min(MAX_LEVEL, i.depth());
        String look =
                "<a:pPr marL=\"%s\" indent=\"-300000\"%s>%s</a:pPr>"
                        .formatted(
                                320_000 + 360_000 * level,
                                level > 0 ? " lvl=\"" + level + "\"" : "",
                                i.number() > 0 ? number(i.number()) : bullet(level));
        return paragraph(look, i.runs(), Math.max(SMALLEST, size - 200 * level), false);
    }

    private static String number(int n) {
        return "<a:buFont typeface=\"+mj-lt\"/><a:buAutoNum type=\"arabicPeriod\"%s/>"
                .formatted(n > 1 ? " startAt=\"" + n + "\"" : "");
    }

    private static String bullet(int level) {
        return "<a:buFont typeface=\"Arial\"/><a:buChar char=\"%s\"/>"
                .formatted(level % 2 == 0 ? "•" : "–");
    }

    private String code(Code c, int size) {
        String look =
                NO_BULLET.formatted(
                        """
                        <a:lnSpc><a:spcPct val="100000"/></a:lnSpc>\
                        <a:spcBef><a:spcPts val="0"/></a:spcBef>\
                        """);
        StringBuilder out = new StringBuilder();
        for (String line : c.text().split("\n", -1))
            out.append(paragraph(look, List.of(Run.code(line)), size, false));
        return out.toString();
    }

    /**
     * @param look properties of the paragraph, empty to take them from the layout
     * @param size 0 to take it from the layout
     */
    String paragraph(String look, List<Run> runs, int size, boolean bold) {
        StringBuilder out = new StringBuilder("<a:p>").append(look);
        for (Run r : runs) {
            String[] lines = r.text().split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (i > 0) out.append("<a:br/>");
                if (!lines[i].isEmpty()) out.append(run(r, lines[i], size, bold));
            }
        }
        return out.append("</a:p>").toString();
    }

    private String run(Run r, String letters, int size, boolean bold) {
        return "<a:r><a:rPr"
                + (size > 0 ? " sz=\"" + size + "\"" : "")
                + (r.bold() || bold ? " b=\"1\"" : "")
                + (r.italic() ? " i=\"1\"" : "")
                + (r.strike() ? " strike=\"sngStrike\"" : "")
                + " dirty=\"0\">"
                + (r.code() ? "<a:latin typeface=\"Consolas\"/><a:cs typeface=\"Consolas\"/>" : "")
                + (r.opens() ? "<a:hlinkClick r:id=\"" + relations.addLink(r.link()) + "\"/>" : "")
                + "</a:rPr><a:t>"
                + Xml.escape(letters)
                + "</a:t></a:r>";
    }
}
