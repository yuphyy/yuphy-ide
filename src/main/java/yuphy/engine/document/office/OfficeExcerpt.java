// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import yuphy.engine.common.Secrecy;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.BooleanSupplier;

import javax.xml.stream.XMLStreamReader;

/** Coordinates in document order. No inference about pagination or the placement of a drawing. */
public final class OfficeExcerpt {
    public record Block(
            int slide,
            int section,
            int paragraph,
            int table,
            int row,
            int cell,
            boolean heading,
            String value) {}

    public record Picture(String format, byte[] bytes) {}

    @FunctionalInterface
    public interface Sink {
        void accept(Block block) throws IOException;
    }

    private final int first, last, picture;
    private final Sink sink;
    private final Secrecy.Masker mask = new Secrecy.Masker();
    private int slide, paragraph, section = 1, table, row, cell, images;
    private boolean inside, breakAfter, heading, inTable, hidden, body, root;
    private String imageId;
    private int imageParagraph;
    private int hiddenDepth, shapeDepth;

    private OfficeExcerpt(int first, int last, int picture, Sink sink) {
        this.first = first;
        this.last = last;
        this.picture = picture;
        this.sink = sink;
    }

    public static Picture read(
            Path file,
            boolean slides,
            int first,
            int last,
            int picture,
            BooleanSupplier current,
            Sink sink)
            throws IOException {
        if (first < 1 || last < first || picture < 0 || picture > 0 && first != last)
            throw new IOException();
        try (var archive = new OfficeArchive(file, current)) {
            archive.validate();
            var pass = new OfficeExcerpt(first, last, picture, sink);
            if (!slides) {
                pass.part(archive, 0, WordText.MAIN);
                pass.range(pass.paragraph);
                return pass.picture(archive, WordText.MAIN, "word/");
            }
            var order = SlidesText.slides(archive);
            pass.range(order.size());
            for (int n = first; n <= Math.min(last, order.size()); n++) {
                String path = order.get(n - 1);
                pass.part(archive, n, path);
                if (picture > 0) return pass.picture(archive, path, "ppt/");
            }
            return null;
        }
    }

    private void range(int total) throws IOException {
        if (first > total || last != Integer.MAX_VALUE && last > total) throw new IOException();
    }

    private void part(OfficeArchive archive, int number, String path) throws IOException {
        slide = number;
        paragraph = table = row = cell = 0;
        root = body = false;
        new MarkupText(this).scan(archive, path);
        if (!root || inside || inTable) throw new IOException();
    }

    private Picture picture(OfficeArchive archive, String path, String folder) throws IOException {
        if (picture == 0) return null;
        if (imageId == null || imageId.isEmpty()) throw new IOException();
        String target = PartLinks.of(archive, path, "image").target(imageId);
        String media = folder + "media/";
        if (target == null
                || !target.startsWith(media)
                || target.substring(media.length()).contains("/")) throw new IOException();
        String format =
                switch (target.substring(target.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)) {
                    case "png" -> "png";
                    case "jpg", "jpeg" -> "jpeg";
                    default -> throw new IOException();
                };
        var entry = archive.getEntry(target);
        if (entry == null || entry.getSize() > 8 * 1024 * 1024) throw new IOException();
        try (var in = archive.getInputStream(entry)) {
            return new Picture(format, in.readAllBytes());
        }
    }

    private boolean selected() {
        int n = slide == 0 ? paragraph : slide;
        return n >= first && n <= last;
    }

    /** Return false to skip this subtree, including any nested text and relationships. */
    boolean begin(String name, XMLStreamReader e) throws IOException {
        String ns = e.getNamespaceURI();
        boolean word = slide == 0;
        boolean main = (word ? Xml.WORD : SlidesText.PRESENTATION_NS).equals(ns);
        if (!root) {
            if (!main || !name.equals(word ? "document" : "sld")) throw new IOException();
            root = true;
            return word || !off(e.getAttributeValue(null, "show"));
        }
        if (main && name.equals(word ? "body" : "spTree")) body = true;
        if (!body) return main && name.equals("cSld");
        if (!word && main) {
            if (shape(name)) shapeDepth++;
            if (name.equals("cNvPr")) {
                String invisible = e.getAttributeValue(null, "hidden");
                if (invisible != null && !off(invisible) && hiddenDepth == 0)
                    hiddenDepth = shapeDepth;
            }
        }
        if (name.equals("extLst")
                || name.equals("Fallback")
                || name.equals("del")
                || name.equals("moveFrom")
                || name.equals("notes")
                || name.equals("instrText")
                || name.equals("txbxContent")) return false;
        if (Xml.DRAWING.equals(ns)
                && name.equals("blip")
                && picture > 0
                && selected()
                && (!word || inside)) {
            if (++images == picture && hiddenDepth == 0) {
                imageId = e.getAttributeValue(Xml.RELATIONSHIPS, "embed");
                imageParagraph = paragraph;
            }
        }
        if (!(word ? Xml.WORD : Xml.DRAWING).equals(ns)) {
            if (name.equals("p")
                    || name.equals("t")
                    || name.equals("tbl")
                    || name.equals("tr")
                    || name.equals("tc")) return false;
            return true;
        }
        switch (name) {
            case "p" -> {
                if (inside) throw new IOException();
                paragraph++;
                inside = true;
                hidden = heading = breakAfter = false;
            }
            case "sectPr" -> breakAfter = inside;
            case "pStyle" -> {
                String style = e.getAttributeValue(Xml.WORD, "val");
                heading = style != null && style.matches("(?i)(Heading[1-9]?|Title)");
            }
            case "outlineLvl" -> heading = !"9".equals(e.getAttributeValue(Xml.WORD, "val"));
            case "vanish", "webHidden" -> hidden |= !off(e.getAttributeValue(Xml.WORD, "val"));
            case "tbl" -> {
                if (inTable) throw new IOException();
                inTable = true;
                table++;
                row = cell = 0;
            }
            case "tr" -> {
                row++;
                cell = 0;
            }
            case "tc" -> cell++;
            case "t" -> {
                return inside;
            }
            default -> {}
        }
        return true;
    }

    private static boolean shape(String name) {
        return switch (name) {
            case "sp", "grpSp", "pic", "graphicFrame", "cxnSp" -> true;
            default -> false;
        };
    }

    private static boolean off(String value) {
        return "0".equals(value)
                || "false".equalsIgnoreCase(value)
                || "off".equalsIgnoreCase(value);
    }

    void end(String name, StringBuilder text) throws IOException {
        if (name.equals("body") || name.equals("spTree")) body = false;
        if (name.equals("tbl")) inTable = false;
        if (slide > 0 && shape(name)) {
            if (hiddenDepth == shapeDepth) hiddenDepth = 0;
            shapeDepth--;
        }
        if (!name.equals("p")) return;
        inside = false;
        if (hidden && slide == 0 && paragraph == imageParagraph) imageId = null;
        if ((slide > 0 || paragraph <= last)
                && picture == 0
                && text.length() > 0
                && hiddenDepth == 0
                && !hidden) {
            String safe = mask.mask(text.toString()).strip();
            if (selected() && !safe.isEmpty())
                sink.accept(
                        new Block(
                                slide,
                                section,
                                paragraph,
                                inTable ? table : 0,
                                inTable ? row : 0,
                                inTable ? cell : 0,
                                heading,
                                safe));
        }
        text.setLength(0);
        if (breakAfter) section++;
    }
}
