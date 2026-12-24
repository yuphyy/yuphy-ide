// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import static yuphy.engine.document.office.OfficePreview.*;
import static yuphy.engine.document.office.PreviewCanvas.*;

import org.w3c.dom.Element;

import yuphy.engine.document.preview.PreviewPage;

import java.awt.*;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Flow the main story onto paper. Word stores page breaks, but not the layout of every page. */
final class WordPreview {
    private static final int WIDTH = 1200, HEIGHT = 1697, MARGIN = 108;
    private static final int BODY = WIDTH - 2 * MARGIN;
    private static final int CELL_PAD = 12;
    private static final int TABLE_LINE = 31;
    private final OfficePreview source;
    private final int requested;
    private int page = 1, y = MARGIN;
    private PreviewCanvas paper;
    private Graphics2D pen;

    WordPreview(OfficePreview source, int requested) {
        this.source = source;
        this.requested = Math.max(1, requested);
    }

    PreviewPage.Picture draw(Element root) throws IOException {
        Element body = first(root, "body");
        if (body == null) throw new IOException("missing document body");
        try (PreviewCanvas canvas = new PreviewCanvas(WIDTH, HEIGHT, Color.WHITE)) {
            paper = canvas;
            pen = paper.pen;
            for (Element block : children(body, null)) {
                switch (block.getLocalName()) {
                    case "p" -> paragraph(block);
                    case "tbl" -> table(block);
                    default -> {}
                }
            }
            if (requested > page) return new WordPreview(source, page).draw(root);
            return new PreviewPage.Picture(requested, page, canvas.image);
        }
    }

    private void next() {
        page++;
        y = MARGIN;
    }

    private void space(int height) {
        if (y > MARGIN && y + height > HEIGHT - MARGIN) next();
    }

    private void paragraph(Element paragraph) throws IOException {
        if (first(paragraph, "pageBreakBefore") != null && y > MARGIN) next();
        String style = attribute(first(paragraph, "pStyle"), "val");
        boolean heading = style.startsWith("Heading") || style.equals("Title");
        boolean code = style.equals("Code");
        int size =
                heading
                        ? (style.equals("Heading1") || style.equals("Title") ? 46 : 34)
                        : code ? 21 : 24;
        int face = heading ? Font.BOLD : style.equals("Quote") ? Font.ITALIC : Font.PLAIN;
        pen.setFont(new Font(code ? Font.MONOSPACED : Font.SANS_SERIF, face, size));
        String alignment = attribute(first(paragraph, "jc"), "val");
        var words = new StringBuilder();
        if (first(paragraph, "numPr") != null) words.append("  •  ");
        var contents = paragraph.getElementsByTagNameNS("*", "*");
        boolean empty = true;
        for (int i = 0; i < contents.getLength(); i++) {
            Element e = (Element) contents.item(i);
            switch (e.getLocalName()) {
                case "t" -> words.append(e.getTextContent());
                case "tab" -> words.append("    ");
                case "br" -> {
                    if ("page".equals(attribute(e, "type"))) {
                        if (!words.isEmpty()) print(words, heading, code, alignment);
                        next();
                        empty = false;
                    } else words.append('\n');
                }
                case "drawing" -> {
                    if (!words.isEmpty()) print(words, heading, code, alignment);
                    picture(e);
                    empty = false;
                }
                default -> {}
            }
        }
        if (!words.isEmpty() || empty) print(words, heading, code, alignment);
    }

    private void print(StringBuilder words, boolean heading, boolean code, String alignment) {
        FontMetrics metrics = pen.getFontMetrics();
        int line = metrics.getHeight() + 6;
        List<String> lines = wrap(metrics, words.toString(), BODY - (code ? 28 : 0));
        words.setLength(0);
        if (heading) {
            if (y > MARGIN) y += 19;
            space(lines.size() * line + 45);
        }
        for (String value : lines) {
            space(line);
            if (page == requested) {
                if (code) {
                    pen.setColor(HEADER);
                    pen.fillRect(MARGIN, y, BODY, line);
                }
                int free = Math.max(0, BODY - metrics.stringWidth(value));
                int left =
                        switch (alignment) {
                            case "center" -> free / 2;
                            case "right", "end" -> free;
                            default -> code ? 14 : 0;
                        };
                pen.setColor(INK);
                pen.drawString(value, MARGIN + left, y + metrics.getAscent());
            }
            y += line;
        }
        y += 12;
    }

    private void picture(Element drawing) throws IOException {
        Element blip = first(drawing, "blip");
        if (blip == null) return;
        Element extent = first(drawing, "extent");
        int w = Math.max(1, number(extent, "cx", 4_000_000));
        int h = Math.max(1, number(extent, "cy", 3_000_000));
        double scale =
                Math.min(1.0 / 6000, Math.min((double) BODY / w, (HEIGHT - 2.0 * MARGIN) / h));
        int width = (int) (scale * w), height = (int) (scale * h);
        space(height);
        if (page == requested) {
            var image = source.image(blip);
            if (image != null) pen.drawImage(image, (WIDTH - width) / 2, y, width, height, null);
        }
        y += height + 12;
    }

    private void table(Element table) {
        boolean heading = true;
        for (Element row : children(table, "tr")) {
            List<Element> cells = children(row, "tc");
            if (cells.isEmpty()) continue;
            int width = BODY / cells.size();
            pen.setFont(new Font(Font.SANS_SERIF, heading ? Font.BOLD : Font.PLAIN, 21));
            List<List<String>> lines = new ArrayList<>();
            int count = 1;
            for (Element cell : cells) {
                var values =
                        wrap(pen.getFontMetrics(), text(cell), Math.max(1, width - 2 * CELL_PAD));
                lines.add(values);
                count = Math.max(count, values.size());
            }
            int perPage = (HEIGHT - 2 * MARGIN - 2 * CELL_PAD) / TABLE_LINE;
            for (int start = 0; start < count; start += perPage) {
                int end = Math.min(count, start + perPage);
                int height = 2 * CELL_PAD + TABLE_LINE * (end - start);
                space(height);
                if (page == requested) drawRow(lines, width, height, heading, start, end);
                y += height;
            }
            heading = false;
        }
        y += 18;
    }

    private void drawRow(
            List<List<String>> lines, int width, int height, boolean heading, int start, int end) {
        int x = MARGIN;
        for (List<String> cell : lines) {
            paper.cell(x, y, width, height, heading);
            for (int n = start; n < Math.min(end, cell.size()); n++)
                pen.drawString(cell.get(n), x + CELL_PAD, y + TABLE_LINE * (n - start + 1));
            x += width;
        }
    }
}
