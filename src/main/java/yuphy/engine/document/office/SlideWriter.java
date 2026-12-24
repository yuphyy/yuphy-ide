// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import yuphy.engine.document.content.Markdown;
import yuphy.engine.document.content.Markdown.Block;
import yuphy.engine.document.content.Markdown.Code;
import yuphy.engine.document.content.Markdown.Heading;
import yuphy.engine.document.content.Markdown.Image;
import yuphy.engine.document.content.Markdown.Item;
import yuphy.engine.document.content.Markdown.Paragraph;
import yuphy.engine.document.content.Markdown.Quote;
import yuphy.engine.document.content.Markdown.Run;
import yuphy.engine.document.content.Markdown.Table;
import yuphy.engine.document.content.Picture;
import yuphy.engine.document.content.Pictures;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * One slide: a title, a text, tables under it and pictures. Sizes are in English Metric Units,
 * 914400 to an inch.
 */
final class SlideWriter {
    /** 16:9. */
    static final long WIDTH = 12_192_000, HEIGHT = 6_858_000;

    private static final long LEFT = 720_000,
            TEXT_WIDTH = WIDTH - 2 * LEFT,
            BOTTOM = HEIGHT - 560_000,
            UNDER_TITLE = 1_620_000,
            WITHOUT_TITLE = 480_000,
            LINE = 380_000,
            ROW = 420_000;
    private static final long WIDTH_OF_LETTER = 125_000;

    /** More lines do not fit even with the smallest letters. */
    private static final int MAX_LINES = 24;

    private final int number;
    private final Relations relations;
    private final Pictures pictures;
    private final Function<Picture, String> store;
    private final List<String> notes;
    private final SlideParagraphs text;

    /** The first number belongs to the slide itself. */
    private int shapes = 1;

    /**
     * @param store puts a picture into the file and returns its name
     */
    SlideWriter(
            int number,
            Relations relations,
            Pictures pictures,
            Function<Picture, String> store,
            List<String> notes) {
        this.number = number;
        this.relations = relations;
        this.pictures = pictures;
        this.store = store;
        this.notes = notes;
        this.text = new SlideParagraphs(relations);
    }

    private record Box(long x, long y, long width, long height) {}

    // ---------------------------------------------------------- title page --

    static boolean isLineOfText(Block b) {
        return b instanceof Paragraph || b instanceof Heading;
    }

    String titlePage(List<Block> lines) {
        StringBuilder subtitle = new StringBuilder();
        for (Block line : lines.subList(1, lines.size())) subtitle.append(text.line(runs(line)));
        String title = title("ctrTitle", lines.get(0));
        if (subtitle.isEmpty()) return title;
        String holder = "<p:ph type=\"subTitle\" idx=\"1\"/>";
        return title + shape("Subtitle", holder, null, subtitle.toString());
    }

    private static List<Run> runs(Block line) {
        return line instanceof Paragraph p ? p.runs() : ((Heading) line).runs();
    }

    private String title(String type, Block heading) {
        return shape("Title", "<p:ph type=\"" + type + "\"/>", null, text.line(runs(heading)));
    }

    // ------------------------------------------------------------- content --

    String content(List<Block> blocks) {
        boolean titled = blocks.get(0) instanceof Heading;
        StringBuilder out = new StringBuilder(titled ? title("title", blocks.get(0)) : "");
        List<Block> words = new ArrayList<>();
        List<Table> tables = new ArrayList<>();
        List<Picture> images = new ArrayList<>();
        for (Block b : blocks.subList(titled ? 1 : 0, blocks.size())) {
            switch (b) {
                case Table t -> tables.add(t);
                case Image i -> find(i, images);
                default -> words.add(b);
            }
        }
        boolean beside = !images.isEmpty() && !(words.isEmpty() && tables.isEmpty());
        long top = titled ? UNDER_TITLE : WITHOUT_TITLE, height = BOTTOM - top;
        long width = beside ? TEXT_WIDTH * 55 / 100 : TEXT_WIDTH;

        int lines = words.stream().mapToInt(b -> lines(b, width)).sum();
        long textHeight = height;
        if (!tables.isEmpty())
            textHeight = words.isEmpty() ? 0 : Math.min(height / 2, 200_000 + lines * LINE);
        if (!words.isEmpty())
            out.append(body(words, lines, new Box(LEFT, top, width, textHeight), tables.isEmpty()));
        long underText = top + textHeight + (textHeight > 0 ? 120_000 : 0);
        out.append(tables(tables, width, underText));
        out.append(beside ? column(images, width, top) : row(images, top));
        return out.toString();
    }

    private void find(Image i, List<Picture> images) {
        Picture p = pictures.get(i.path());
        if (p != null) images.add(p);
        else
            notes.add(
                    "The picture %s was not found, so it is not on slide %s."
                            .formatted(i.path(), number));
    }

    /** About how many lines a block takes at the usual size of letters. */
    private static int lines(Block b, long width) {
        int row = (int) (width / WIDTH_OF_LETTER);
        return switch (b) {
            case Paragraph p -> 1 + Markdown.text(p.runs()).length() / row;
            case Item i -> 1 + Markdown.text(i.runs()).length() / Math.max(20, row - 4);
            case Quote q -> 1 + Markdown.text(q.runs()).length() / row;
            case Code c -> c.text().split("\n").length;
            default -> 1;
        };
    }

    /**
     * @param alone the text takes the place that the layout has for the content
     */
    private String body(List<Block> words, int lines, Box box, boolean alone) {
        if (lines > MAX_LINES)
            notes.add("Slide " + number + " has too much text: part of it may not fit. Split it.");
        return shape("Text", alone ? "<p:ph idx=\"1\"/>" : null, box, text.body(words, lines));
    }

    /** They share the place under the text. */
    private String tables(List<Table> tables, long width, long top) {
        StringBuilder out = new StringBuilder();
        long y = top;
        for (int i = 0; i < tables.size(); i++) {
            Table t = tables.get(i);
            int rows = t.rows().size();
            long room = (BOTTOM - y) / (tables.size() - i);
            if (rows > SlideTable.MAX_ROWS)
                notes.add(
                        "The table on slide %s has %s rows: part of it may not fit. Split it."
                                .formatted(number, rows));
            out.append(
                    new SlideTable(t, text)
                            .xml(++shapes, LEFT, y, width, Math.min(ROW, room / rows)));
            y += Math.min(room, rows * ROW) + 160_000;
        }
        return out.toString();
    }

    // ------------------------------------------------------------ pictures --

    /** Pictures under each other, to the right of the text. */
    private String column(List<Picture> images, long textWidth, long top) {
        StringBuilder out = new StringBuilder();
        long x = LEFT + textWidth + 300_000, step = (BOTTOM - top) / images.size();
        for (int i = 0; i < images.size(); i++)
            out.append(
                    picture(
                            images.get(i),
                            new Box(
                                    x,
                                    top + i * step,
                                    TEXT_WIDTH - textWidth - 300_000,
                                    step - 100_000)));
        return out.toString();
    }

    /** Pictures beside each other: the slide has nothing else. */
    private String row(List<Picture> images, long top) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < images.size(); i++) {
            long step = TEXT_WIDTH / images.size(), gap = images.size() > 1 ? 200_000 : 0;
            out.append(
                    picture(
                            images.get(i),
                            new Box(LEFT + i * step, top, step - gap, BOTTOM - top)));
        }
        return out.toString();
    }

    /** As large as fits into the box, in the middle of it. */
    private String picture(Picture p, Box box) {
        String id = relations.add("image", store.apply(p));
        double scale = Math.min(box.width / (double) p.width(), box.height / (double) p.height());
        long width = (long) (p.width() * scale), height = (long) (p.height() * scale);
        return """
        <p:pic><p:nvPicPr><p:cNvPr id="%1$s" name="Picture %1$s"/>\
        <p:cNvPicPr><a:picLocks noChangeAspect="1"/></p:cNvPicPr><p:nvPr/></p:nvPicPr>\
        <p:blipFill><a:blip r:embed="%2$s"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>\
        <p:spPr>%3$s<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr></p:pic>\
        """
                .formatted(
                        ++shapes,
                        id,
                        place(
                                new Box(
                                        box.x + (box.width - width) / 2,
                                        box.y + (box.height - height) / 2,
                                        width,
                                        height)));
    }

    // -------------------------------------------------------------- shapes --

    /**
     * @param holder the place of the layout the shape takes, null for a shape of its own
     * @param box null to stand where the layout says
     */
    private String shape(String name, String holder, Box box, String paragraphs) {
        String own = holder == null ? "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom>" : "";
        return """
        <p:sp><p:nvSpPr><p:cNvPr id="%1$s" name="%2$s %1$s"/>%3$s<p:nvPr>%4$s</p:nvPr></p:nvSpPr>\
        <p:spPr>%5$s</p:spPr>\
        <p:txBody>%6$s<a:lstStyle/>%7$s</p:txBody></p:sp>\
        """
                .formatted(
                        ++shapes,
                        name,
                        holder == null
                                ? "<p:cNvSpPr txBox=\"1\"/>"
                                : "<p:cNvSpPr><a:spLocks noGrp=\"1\"/></p:cNvSpPr>",
                        holder == null ? "" : holder,
                        box == null ? "" : place(box) + own,
                        box == null
                                ? "<a:bodyPr/>"
                                : "<a:bodyPr wrap=\"square\"><a:normAutofit/></a:bodyPr>",
                        paragraphs);
    }

    private static String place(Box b) {
        return "<a:xfrm><a:off x=\"%s\" y=\"%s\"/><a:ext cx=\"%s\" cy=\"%s\"/></a:xfrm>"
                .formatted(b.x, b.y, b.width, b.height);
    }
}
