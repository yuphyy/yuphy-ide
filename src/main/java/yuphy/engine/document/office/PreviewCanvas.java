// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** The colors here belong to the document, independent of the desktop theme. */
final class PreviewCanvas implements AutoCloseable {
    static final Color INK = new Color(0x1b2740);
    static final Color HEADER = new Color(0xe9edf5);
    static final Color EDGE = new Color(0xc9d2de);
    final BufferedImage image;
    final Graphics2D pen;

    PreviewCanvas(int width, int height, Color background) {
        image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        pen = image.createGraphics();
        pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        pen.setRenderingHint(
                RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        pen.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        pen.setColor(background);
        pen.fillRect(0, 0, width, height);
    }

    static List<String> wrap(FontMetrics metrics, String text, int width) {
        List<String> lines = new ArrayList<>();
        int start = 0, word = 0, used = 0;
        for (int i = 0; i < text.length(); ) {
            int value = text.codePointAt(i);
            int next = i + Character.charCount(value);
            if (value == '\n') {
                lines.add(text.substring(start, i));
                start = word = next;
                used = 0;
            } else {
                used += metrics.charWidth(value);
                if (used > width && i > start) {
                    int cut = word > start ? word : i;
                    lines.add(text.substring(start, cut).stripTrailing());
                    i = start = word = cut;
                    used = 0;
                    continue;
                }
                if (Character.isWhitespace(value)) word = next;
            }
            i = next;
        }
        lines.add(text.substring(start));
        return lines;
    }

    void cell(int x, int y, int width, int height, boolean heading) {
        pen.setColor(heading ? HEADER : Color.WHITE);
        pen.fillRect(x, y, width, height);
        pen.setColor(EDGE);
        pen.drawRect(x, y, width, height);
        pen.setColor(INK);
    }

    @Override
    public void close() {
        pen.dispose();
    }
}
