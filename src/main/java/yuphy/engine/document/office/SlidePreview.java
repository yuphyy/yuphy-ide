// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import static yuphy.engine.document.office.OfficePreview.*;
import static yuphy.engine.document.office.PreviewCanvas.*;

import org.w3c.dom.Element;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Positions use the presentation's own slide size. Placeholders can inherit boxes from a layout.
 */
final class SlidePreview {
    private static final int LONG_EDGE = 1600;
    private static final int MAX_GROUP_DEPTH = 32;
    private static final int PAD = 12;
    private final SlideGeometry geometry;
    private final OfficePreview source;
    private final double scale;
    private final int width, height;
    private final Map<String, Element> holders = new HashMap<>();
    private PreviewCanvas canvas;
    private Graphics2D pen;
    private Color ink;

    SlidePreview(OfficePreview source, Element presentation) {
        this.source = source;
        Element size = first(presentation, "sldSz");
        int w = Math.max(1, number(size, "cx", (int) SlideWriter.WIDTH));
        int h = Math.max(1, number(size, "cy", (int) SlideWriter.HEIGHT));
        scale = (double) LONG_EDGE / Math.max(w, h);
        geometry = new SlideGeometry(scale);
        width = Math.max(1, (int) Math.round(scale * w));
        height = Math.max(1, (int) Math.round(scale * h));
    }

    BufferedImage draw(Element slide) throws IOException {
        Element layout = source.layout();
        for (Element shape : children(first(layout, "spTree"), "sp")) {
            Element placeholder = first(shape, "ph");
            if (placeholder != null) holders.put(key(placeholder), shape);
        }
        Color background =
                SlideGeometry.color(
                        first(slide, "bgPr"),
                        SlideGeometry.color(first(layout, "bgPr"), Color.WHITE));
        ink =
                background.getRed() + background.getGreen() + background.getBlue() < 360
                        ? Color.WHITE
                        : INK;
        try (PreviewCanvas page = new PreviewCanvas(width, height, background)) {
            canvas = page;
            pen = page.pen;
            pen.setRenderingHint(
                    RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            pen.setRenderingHint(
                    RenderingHints.KEY_FRACTIONALMETRICS,
                    RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            drawTree(first(slide, "spTree"), 0);
            return page.image;
        }
    }

    private static String key(Element placeholder) {
        String index = attribute(placeholder, "idx");
        return index.isEmpty() ? attribute(placeholder, "type") : index;
    }

    private void drawTree(Element parent, int depth) throws IOException {
        if (depth > MAX_GROUP_DEPTH) throw new IOException("too many nested groups");
        for (Element shape : children(parent, null)) {
            var transform = pen.getTransform();
            var clip = pen.getClip();
            var stroke = pen.getStroke();
            try {
                switch (shape.getLocalName()) {
                    case "grpSp" -> {
                        geometry.group(pen, first(first(shape, "grpSpPr"), "xfrm"));
                        drawTree(shape, depth + 1);
                    }
                    case "sp", "pic", "graphicFrame", "cxnSp" -> drawShape(shape);
                    default -> {}
                }
            } finally {
                pen.setTransform(transform);
                pen.setClip(clip);
                pen.setStroke(stroke);
            }
        }
    }

    private void drawShape(Element shape) throws IOException {
        Element placeholder = first(shape, "ph");
        Element holder = placeholder == null ? null : holders.get(key(placeholder));
        String type = attribute(placeholder, "type");
        boolean title = "title".equals(type) || "ctrTitle".equals(type);
        Element transform = first(shape, "xfrm");
        if (transform == null) transform = first(holder, "xfrm");
        Rectangle2D box = geometry.box(transform);
        if (box == null)
            box =
                    new Rectangle(
                            width / 16,
                            title ? height / 16 : height / 4,
                            width * 7 / 8,
                            title ? height / 6 : height * 2 / 3);
        SlideGeometry.orient(pen, transform, box);
        if (shape.getLocalName().equals("pic")) {
            Element blip = first(shape, "blip");
            BufferedImage image = blip == null ? null : source.image(blip);
            Rectangle area = box.getBounds();
            if (image != null) pen.drawImage(image, area.x, area.y, area.width, area.height, null);
            return;
        }
        Element table = first(shape, "tbl");
        if (table != null) {
            drawTable(table, box.getBounds());
            return;
        }
        geometry.draw(pen, first(shape, "spPr"), box);
        Element body = first(shape, "txBody");
        if (body != null && !box.isEmpty())
            new SlideText(pen, scale, ink).draw(body, holder, box, title);
    }

    private void drawTable(Element table, Rectangle box) {
        List<Element> rows = children(table, "tr");
        if (rows.isEmpty()) return;
        int rowHeight = Math.max(1, box.height / rows.size());
        int size = Math.clamp(rowHeight / 2, 12, 29);
        int y = box.y;
        for (Element row : rows) {
            List<Element> cells = children(row, "tc");
            int cellWidth = box.width / Math.max(1, cells.size());
            int x = box.x;
            pen.setFont(new Font(Font.SANS_SERIF, y == box.y ? Font.BOLD : Font.PLAIN, size));
            for (Element cell : cells) {
                pen.setClip(box);
                pen.clipRect(x, y, cellWidth + 1, rowHeight + 1);
                canvas.cell(x, y, cellWidth, rowHeight, y == box.y);
                pen.drawString(text(cell), x + PAD, y + (rowHeight + size) / 2);
                x += cellWidth;
            }
            y += rowHeight;
        }
    }
}
