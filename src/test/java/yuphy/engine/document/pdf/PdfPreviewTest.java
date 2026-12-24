// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.pdf;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.Fixtures.TMP;
import static yuphy.engine.testing.TestRun.test;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;

import java.nio.file.Files;

public final class PdfPreviewTest {
    private PdfPreviewTest() {}

    public static void run() {
        test(
                "preview: PDF without text, page bounds, rotation, bounded bitmap and released"
                        + " file",
                () -> {
                    var file = Files.createTempFile(TMP, "pages ", ".pdf");
                    try (var doc = new PDDocument()) {
                        doc.addPage(new PDPage(PDRectangle.A4));
                        var rotated = new PDPage(new PDRectangle(2500, 5000));
                        rotated.setRotation(90);
                        doc.addPage(rotated);
                        doc.save(file.toFile());
                    }
                    var first = PdfDocuments.preview(file, 0);
                    same(first.number(), 1);
                    same(first.count(), 2);
                    check(first.image().getWidth() < first.image().getHeight(), "portrait");
                    var second = PdfDocuments.preview(file, 2);
                    check(second.image().getWidth() > second.image().getHeight(), "rotation");
                    check(second.image().getWidth() <= 1800, "large PDF bitmap");
                    Files.delete(file);
                });
    }
}
