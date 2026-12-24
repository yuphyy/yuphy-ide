package yuphy.engine.document.office;

import static yuphy.engine.document.office.OfficePreview.*;
import static yuphy.engine.document.office.PreviewCanvas.*;

import org.w3c.dom.Element;

import java.awt.*;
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
    private static final int EMU_PER_POINT = 12_700;
    private static final int PAD = 12;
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
        width = Math.max(1, (int) Math.round(scale * w));
        height = Math.max(1, (int) Math.round(scale * h));
    }

    BufferedImage draw(Element slide) throws IOException {
        Element layout = source.layout();
        for (Element shape : children(first(layout, "spTree"), "sp")) {
            Element placeholder = first(shape, "ph");
            if (placeholder != null) holders.put(key(placeholder), shape);
        }
        Color background = color(first(slide, "bg"), color(first(layout, "bg"), Color.WHITE));
        ink =
                background.getRed() + background.getGreen() + background.getBlue() < 360
                        ? Color.WHITE
                        : INK;
        try (PreviewCanvas page = new PreviewCanvas(width, height, background)) {
            canvas = page;
            pen = page.pen;
            for (Element shape : children(first(slide, "spTree"), null)) {
                switch (shape.getLocalName()) {
                    case "sp", "pic", "graphicFrame" -> drawShape(shape);
                    default -> {}
                }
            }
            return page.image;
        }
    }

    private static String key(Element placeholder) {
        String index = attribute(placeholder, "idx");
        return index.isEmpty() ? attribute(placeholder, "type") : index;
    }

    private static Color color(Element parent, Color fallback) {
        String rgb = attribute(first(first(parent, "solidFill"), "srgbClr"), "val");
        return rgb.matches("[0-9A-Fa-f]{6}") ? new Color(Integer.parseInt(rgb, 16)) : fallback;
    }

    private int pixels(Element e, String key) {
        return Math.clamp(Math.round(number(e, key, 0) * scale), -LONG_EDGE * 2, LONG_EDGE * 2);
    }

    private Rectangle bounds(Element shape, Element holder, boolean title) {
        Element transform = first(shape, "xfrm");
        if (transform == null) transform = first(holder, "xfrm");
        Element point = first(transform, "off"), size = first(transform, "ext");
        if (point == null || size == null)
            return new Rectangle(
                    width / 16,
                    title ? height / 16 : height / 4,
                    width * 7 / 8,
                    title ? height / 6 : height * 2 / 3);
        return new Rectangle(
                pixels(point, "x"), pixels(point, "y"), pixels(size, "cx"), pixels(size, "cy"));
    }

    private void drawShape(Element shape) throws IOException {
        Element placeholder = first(shape, "ph");
        Element holder = placeholder == null ? null : holders.get(key(placeholder));
        String type = attribute(placeholder, "type");
        boolean title = "title".equals(type) || "ctrTitle".equals(type);
        Rectangle box = bounds(shape, holder, title);
        if (box.isEmpty()) return;
        pen.setClip(box);
        if (shape.getLocalName().equals("pic")) {
            Element blip = first(shape, "blip");
            BufferedImage image = blip == null ? null : source.image(blip);
            if (image != null) pen.drawImage(image, box.x, box.y, box.width, box.height, null);
            return;
        }
        Element table = first(shape, "tbl");
        if (table != null) {
            drawTable(table, box);
            return;
        }
        Element properties = first(shape, "spPr");
        Color fill = color(properties, null);
        if (fill != null) {
            pen.setColor(fill);
            if ("ellipse".equals(attribute(first(properties, "prstGeom"), "prst")))
                pen.fillOval(box.x, box.y, box.width, box.height);
            else pen.fill(box);
        }
        Element body = first(shape, "txBody");
        if (body == null) return;
        Element defaults = first(holder, "defRPr");
        int fallback = number(defaults, "sz", title ? 3200 : 2000);
        Color foreground = color(defaults, ink);
        int y = box.y;
        for (Element p : children(body, "p")) {
            if (y >= box.y + box.height) break;
            String value = text(p);
            String bullet = attribute(first(p, "buChar"), "char");
            if (!bullet.isEmpty()) value = bullet + "   " + value;
            Element run = first(p, "rPr");
            int size = number(run, "sz", number(first(p, "defRPr"), "sz", fallback));
            int pixels = Math.clamp(Math.round(size * scale * EMU_PER_POINT / 100.0), 10, 160);
            boolean bold = title || "1".equals(attribute(run, "b"));
            pen.setFont(new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, pixels));
            pen.setColor(color(run, foreground));
            y = paragraph(p, value, box, y);
        }
    }

    private int paragraph(Element p, String value, Rectangle box, int y) {
        String alignment = attribute(first(p, "pPr"), "algn");
        FontMetrics font = pen.getFontMetrics();
        for (String line : wrap(font, value, box.width)) {
            int free = Math.max(0, box.width - font.stringWidth(line));
            int dx =
                    switch (alignment) {
                        case "ctr" -> free / 2;
                        case "r" -> free;
                        default -> 0;
                    };
            pen.drawString(line, box.x + dx, y + font.getAscent());
            y += font.getHeight();
            if (y >= box.y + box.height) break;
        }
        return y + 6;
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
