// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.preview;

import java.awt.image.BufferedImage;
import java.util.List;

/** One page, slide or worksheet. All numbers shown to the reader start at one. */
public sealed interface PreviewPage {
    int number();

    int count();

    record Picture(int number, int count, BufferedImage image) implements PreviewPage {}

    record Grid(
            int number,
            int count,
            String title,
            List<String> columns,
            List<List<String>> rows,
            boolean shortened)
            implements PreviewPage {}
}
