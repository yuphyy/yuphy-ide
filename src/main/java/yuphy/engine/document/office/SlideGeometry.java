// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import static yuphy.engine.document.office.OfficePreview.*;

import org.w3c.dom.Element;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.List;

/** DrawingML uses distinct coordinate systems for groups, their children and individual paths. */
final class SlideGeometry {
    private static final double ANGLE_UNITS_PER_DEGREE = 60_000;
    private static final int EMU_PER_POINT = 12_700;
    private final double scale;

    SlideGeometry(double scale) {
        this.scale = scale;
    }

    private double pixels(Element node, String key) {
        return number(node, key, 0) * scale;
    }

    Rectangle2D box(Element transform) {
        Element offset = first(transform, "off");
        Element extent = first(transform, "ext");
        if (offset == null || extent == null) return null;
        return new Rectangle2D.Double(
                pixels(offset, "x"),
                pixels(offset, "y"),
                pixels(extent, "cx"),
                pixels(extent, "cy"));
    }

    void group(Graphics2D pen, Element transform) {
        Rectangle2D outer = box(transform);
        if (outer == null || outer.isEmpty()) return;
        orient(pen, transform, outer);
        Element origin = first(transform, "chOff"), extent = first(transform, "chExt");
        double width = pixels(extent, "cx"), height = pixels(extent, "cy");
        if (width <= 0 || height <= 0) return;
        pen.translate(outer.getX(), outer.getY());
        pen.scale(outer.getWidth() / width, outer.getHeight() / height);
        pen.translate(-pixels(origin, "x"), -pixels(origin, "y"));
    }

    static void orient(Graphics2D pen, Element transform, Rectangle2D box) {
        int angle = number(transform, "rot", 0);
        boolean horizontal = enabled(transform, "flipH"), vertical = enabled(transform, "flipV");
        if (angle == 0 && !horizontal && !vertical) return;
        double x = box.getCenterX(), y = box.getCenterY();
        pen.translate(x, y);
        pen.rotate(Math.toRadians(angle / ANGLE_UNITS_PER_DEGREE));
        pen.scale(horizontal ? -1 : 1, vertical ? -1 : 1);
        pen.translate(-x, -y);
    }

    private static boolean enabled(Element e, String name) {
        String flag = attribute(e, name);
        return flag.equals("1") || flag.equals("true");
    }

    static Color color(Element parent, Color fallback) {
        // A solid fill under ln belongs to the outline, never to the interior.
        Element solid = children(parent, "solidFill").stream().findFirst().orElse(null);
        Element rgb = first(solid, "srgbClr");
        String value = attribute(rgb, "val");
        if (!value.matches("[0-9A-Fa-f]{6}")) return fallback;
        int opacity = number(first(rgb, "alpha"), "val", 100_000);
        int alpha = Math.clamp(Math.round(opacity * 255.0 / 100_000), 0, 255);
        return new Color(alpha << 24 | Integer.parseInt(value, 16), true);
    }

    void draw(Graphics2D pen, Element properties, Rectangle2D box) {
        Element line = first(properties, "ln");
        Color interior = color(properties, null), outline = color(line, null);
        if (interior == null && outline == null) return;
        if (outline != null) pen.setStroke(stroke(line));
        Element custom = first(properties, "custGeom");
        if (custom != null) {
            for (Element path : children(first(custom, "pathLst"), "path")) {
                Shape shape = path(path, box);
                if (shape == null) continue;
                String stroke = attribute(path, "stroke");
                paint(
                        pen,
                        shape,
                        "none".equals(attribute(path, "fill")) ? null : interior,
                        "0".equals(stroke) || "false".equals(stroke) ? null : outline);
            }
        } else {
            Shape shape =
                    switch (attribute(first(properties, "prstGeom"), "prst")) {
                        case "ellipse" ->
                                new Ellipse2D.Double(
                                        box.getX(), box.getY(), box.getWidth(), box.getHeight());
                        case "line", "straightConnector1" ->
                                new Line2D.Double(
                                        box.getX(), box.getY(), box.getMaxX(), box.getMaxY());
                        default -> box;
                    };
            paint(pen, shape, interior, outline);
        }
    }

    private BasicStroke stroke(Element line) {
        int cap =
                switch (attribute(line, "cap")) {
                    case "rnd" -> BasicStroke.CAP_ROUND;
                    case "sq" -> BasicStroke.CAP_SQUARE;
                    default -> BasicStroke.CAP_BUTT;
                };
        int join =
                first(line, "round") != null
                        ? BasicStroke.JOIN_ROUND
                        : first(line, "bevel") != null
                                ? BasicStroke.JOIN_BEVEL
                                : BasicStroke.JOIN_MITER;
        float width = (float) (scale * number(line, "w", EMU_PER_POINT));
        return new BasicStroke(Math.clamp(width, 0f, 512f), cap, join);
    }

    private static void paint(Graphics2D pen, Shape shape, Color fill, Color line) {
        if (fill != null) {
            pen.setColor(fill);
            pen.fill(shape);
        }
        if (line != null) {
            pen.setColor(line);
            pen.draw(shape);
        }
    }

    private Shape path(Element data, Rectangle2D box) {
        int w = number(data, "w", 0), h = number(data, "h", 0);
        double sx = w > 0 ? box.getWidth() / w : scale;
        double sy = h > 0 ? box.getHeight() / h : scale;
        var path = new Path2D.Double();
        for (Element step : children(data, null)) {
            String command = step.getLocalName();
            if (!command.equals("moveTo") && path.getCurrentPoint() == null) return null;
            List<Element> points = children(step, "pt");
            int count =
                    switch (command) {
                        case "moveTo", "lnTo" -> 1;
                        case "quadBezTo" -> 2;
                        case "cubicBezTo" -> 3;
                        case "close" -> 0;
                        default -> -1;
                    };
            if (points.size() != count) return null;
            double[] coordinates = new double[2 * count];
            for (int i = 0; i < count; i++) {
                coordinates[2 * i] = box.getX() + sx * number(points.get(i), "x", 0);
                coordinates[2 * i + 1] = box.getY() + sy * number(points.get(i), "y", 0);
            }
            switch (command) {
                case "moveTo" -> path.moveTo(coordinates[0], coordinates[1]);
                case "lnTo" -> path.lineTo(coordinates[0], coordinates[1]);
                case "quadBezTo" ->
                        path.quadTo(coordinates[0], coordinates[1], coordinates[2], coordinates[3]);
                case "cubicBezTo" ->
                        path.curveTo(
                                coordinates[0],
                                coordinates[1],
                                coordinates[2],
                                coordinates[3],
                                coordinates[4],
                                coordinates[5]);
                case "close" -> path.closePath();
                default -> {
                    return null;
                }
            }
        }
        return path;
    }
}
