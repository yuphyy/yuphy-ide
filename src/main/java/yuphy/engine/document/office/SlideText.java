// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import static yuphy.engine.document.office.OfficePreview.*;

import org.w3c.dom.Element;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.Rectangle2D;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Lay out the entire text frame before applying its vertical anchor. */
final class SlideText {
    private static final int EMU_PER_POINT = 12_700;
    private static final int HORIZONTAL_INSET = 91_440, VERTICAL_INSET = 45_720;
    private static final int PERCENT = 100_000;
    // With fixed line spacing, approximate Office's baseline independently of Java's font leading.
    private static final float LINE_HEIGHT_EM = 1.15f;
    private final Graphics2D pen;
    private final double scale;
    private final Color ink;
    private final List<Line> lines = new ArrayList<>();
    private float height;
    private float width;
    private float fontScale;

    private record Line(TextLayout layout, float x, float baseline) {}

    private record Span(int start, int end, Font font, Color color) {}

    SlideText(Graphics2D pen, double scale, Color ink) {
        this.pen = pen;
        this.scale = scale;
        this.ink = ink;
    }

    void draw(Element body, Element holder, Rectangle2D box, boolean title) {
        Element properties = first(body, "bodyPr"), inherited = first(holder, "bodyPr");
        float left = inset(properties, inherited, "lIns", HORIZONTAL_INSET);
        float top = inset(properties, inherited, "tIns", VERTICAL_INSET);
        float bottom = inset(properties, inherited, "bIns", VERTICAL_INSET);
        width =
                (float) box.getWidth()
                        - left
                        - inset(properties, inherited, "rIns", HORIZONTAL_INSET);
        if (width <= 0) return;
        fontScale =
                number(first(properties, "normAutofit"), "fontScale", PERCENT) / (float) PERCENT;
        boolean wrap = !"none".equals(attribute(properties, "wrap"));
        Element defaults = first(holder, "defRPr");
        for (Element paragraph : children(body, "p")) {
            paragraph(paragraph, defaults, title, wrap);
        }
        String anchor = attribute(properties, "anchor");
        if (anchor.isEmpty()) anchor = attribute(inherited, "anchor");
        float extra = (float) box.getHeight() - top - bottom - height;
        float y =
                (float) box.getY()
                        + top
                        + switch (anchor) {
                            case "ctr" -> extra / 2;
                            case "b" -> extra;
                            default -> 0;
                        };
        if ("clip".equals(attribute(properties, "vertOverflow"))) pen.clip(box);
        for (Line line : lines)
            line.layout.draw(pen, (float) box.getX() + left + line.x, y + line.baseline);
    }

    private float inset(Element body, Element inherited, String key, int fallback) {
        return (float) (number(body, key, number(inherited, key, fallback)) * scale);
    }

    private void paragraph(Element paragraph, Element inherited, boolean title, boolean wrap) {
        Element style = first(paragraph, "pPr");
        Element defaults = first(style, "defRPr");
        String bullet = attribute(first(style, "buChar"), "char");
        var text = new StringBuilder();
        List<Span> spans = new ArrayList<>();
        int size = number(defaults, "sz", number(inherited, "sz", title ? 3200 : 2000));
        float normal = points(size) * fontScale;
        height += spacing(first(style, "spcBef"), normal, 0);
        for (Element run : children(paragraph, null)) {
            String name = run.getLocalName();
            if (name.equals("br")) {
                line(text, spans, style, normal, wrap);
                text.setLength(0);
                spans.clear();
            } else if (name.equals("r") || name.equals("fld")) {
                Element properties = first(run, "rPr");
                int start = text.length();
                if (!bullet.isEmpty()) {
                    text.append(bullet).append("   ");
                    bullet = "";
                }
                text.append(text(run));
                if (text.length() == start) continue;
                Font font = font(properties, defaults, inherited, size, title);
                Color color =
                        SlideGeometry.color(
                                properties,
                                SlideGeometry.color(defaults, SlideGeometry.color(inherited, ink)));
                spans.add(new Span(start, text.length(), font, color));
            }
        }
        line(text, spans, style, normal, wrap);
        height += spacing(first(style, "spcAft"), normal, 0);
    }

    private Font font(Element run, Element defaults, Element inherited, int size, boolean title) {
        String name = attribute(first(run, "latin"), "typeface");
        if (name.isEmpty()) name = attribute(first(defaults, "latin"), "typeface");
        if (name.isEmpty()) name = attribute(first(inherited, "latin"), "typeface");
        if (name.isEmpty() || name.startsWith("+")) name = Font.SANS_SERIF;
        boolean bold = flag(run, defaults, inherited, "b", title);
        boolean italic = flag(run, defaults, inherited, "i", false);
        int style = (bold ? Font.BOLD : Font.PLAIN) | (italic ? Font.ITALIC : Font.PLAIN);
        Font font = new Font(name, style, 1);
        if (Font.DIALOG.equals(font.getFamily(Locale.ROOT)) && name.equalsIgnoreCase("Cambria"))
            font = new Font(Font.SERIF, style, 1);
        return font.deriveFont(Math.clamp(points(number(run, "sz", size)) * fontScale, 1f, 512f))
                .deriveFont(Map.of(TextAttribute.KERNING, TextAttribute.KERNING_ON));
    }

    private static boolean flag(
            Element run, Element defaults, Element inherited, String key, boolean fallback) {
        String value = attribute(run, key);
        if (value.isEmpty()) value = attribute(defaults, key);
        if (value.isEmpty()) value = attribute(inherited, key);
        if (value.isEmpty()) return fallback;
        return value.equals("1") || value.equals("true");
    }

    private float points(int hundredths) {
        return (float) (hundredths * scale * EMU_PER_POINT / 100);
    }

    private float spacing(Element spacing, float base, float fallback) {
        Element points = first(spacing, "spcPts");
        if (points != null) return points(number(points, "val", 0));
        Element percent = first(spacing, "spcPct");
        return percent == null ? fallback : base * number(percent, "val", PERCENT) / PERCENT;
    }

    private void line(
            StringBuilder text, List<Span> spans, Element style, float normal, boolean wrap) {
        Element spacing = first(style, "lnSpc");
        if (text.isEmpty()) {
            height += spacing(spacing, normal, normal);
            return;
        }
        AttributedString value = new AttributedString(text.toString());
        for (Span span : spans) {
            value.addAttribute(TextAttribute.FONT, span.font, span.start, span.end);
            value.addAttribute(TextAttribute.FOREGROUND, span.color, span.start, span.end);
        }
        var context = pen.getFontRenderContext();
        String align = attribute(style, "algn");
        var measurer = new LineBreakMeasurer(value.getIterator(), context);
        int index = 0;
        while (measurer.getPosition() < text.length()) {
            TextLayout layout = measurer.nextLayout(wrap ? width : Float.MAX_VALUE);
            float em = 0;
            while (index < spans.size() && spans.get(index).start < measurer.getPosition()) {
                Span span = spans.get(index);
                em = Math.max(em, span.font.getSize2D());
                if (span.end > measurer.getPosition()) break;
                index++;
            }
            place(layout, spacing, align, em);
        }
    }

    private void place(TextLayout layout, Element spacing, String align, float em) {
        float natural = layout.getAscent() + layout.getDescent() + layout.getLeading();
        float step = spacing(spacing, natural, natural);
        float free = width - layout.getAdvance();
        float offset =
                switch (align) {
                    case "ctr" -> free / 2;
                    case "r" -> free;
                    default -> 0;
                };
        float lineHeight =
                first(spacing, "spcPts") != null
                        ? LINE_HEIGHT_EM * em
                        : layout.getAscent() + layout.getDescent();
        float baseline = height + (step + lineHeight) / 2 - layout.getDescent();
        lines.add(new Line(layout, offset, baseline));
        height += step;
    }
}
