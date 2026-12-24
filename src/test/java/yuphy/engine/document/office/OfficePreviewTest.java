package yuphy.engine.document.office;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.Fixtures.TMP;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.document.Documents;
import yuphy.engine.document.content.Picture;
import yuphy.engine.document.preview.PreviewPage;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.imageio.ImageIO;

public final class OfficePreviewTest {
    private OfficePreviewTest() {}

    public static void run() {
        test(
                "preview: Word pages, inline image, table, no changes on disk",
                () -> {
                    String table = "| City | Count |\n| --- | --- |\n| Kazan | 7 |";
                    Path file =
                            document(
                                    "Plan.docx",
                                    "# Plan\n\n" + table + "\n\n\\newpage\n\n![test](dot.png)");
                    byte[] original = Files.readAllBytes(file);
                    var first = picture(file, 1);
                    same(first.count(), 2);
                    check(first.image().getHeight() > first.image().getWidth(), "portrait");
                    check(hasColor(first.image(), PreviewCanvas.HEADER), "missing Word table");
                    var last = picture(file, 9);
                    same(last.number(), 2);
                    check(hasColor(last.image(), Color.MAGENTA), "missing Word picture");
                    check(
                            Arrays.equals(original, Files.readAllBytes(file)),
                            "preview wrote to disk");
                });
        test(
                "preview: slide order, layout background, text and embedded picture",
                () -> {
                    Path file =
                            document(
                                    "Deck.pptx",
                                    "# Overview\n\n"
                                            + "Welcome\n\n"
                                            + "---\n\n"
                                            + "# Results\n\n"
                                            + "![test](dot.png)");
                    var first = picture(file, 1);
                    same(first.count(), 2);
                    check(first.image().getWidth() > first.image().getHeight(), "landscape");
                    check(first.image().getRGB(1, 1) != Color.WHITE.getRGB(), "layout background");
                    check(hasColor(first.image(), Color.WHITE), "white title");
                    check(hasColor(picture(file, 2).image(), Color.MAGENTA), "slide picture");
                    OfficeFile archive = OfficeFile.of(Files.readAllBytes(file));
                    var deck = archive.read("ppt/presentation.xml");
                    var ids = deck.getElementsByTagNameNS("*", "sldId");
                    ids.item(0).getParentNode().insertBefore(ids.item(1), ids.item(0));
                    archive.put("ppt/presentation.xml", deck);
                    Files.write(file, archive.zip());
                    check(hasColor(picture(file, 1).image(), Color.MAGENTA), "slide order");
                });
        test(
                "preview: worksheets by name, cell coordinates and inert formulas",
                () -> {
                    Path file =
                            document(
                                    "Plan.xlsx",
                                    "## Orders\n"
                                            + "| Item | Total |\n"
                                            + "|---|---|\n"
                                            + "| Hat | =2+3 |\n\n"
                                            + "## Stock\n"
                                            + "| Type |\n"
                                            + "|---|\n"
                                            + "| Box |");
                    var first = (PreviewPage.Grid) OfficePreview.read(file, "xlsx", 1);
                    same(first.count(), 2);
                    same(first.title(), "Orders");
                    same(first.columns(), List.of("", "A", "B"));
                    same(first.rows().get(1).get(0), "2");
                    has(first.rows().get(1).get(2), "=2+3");
                    var last = (PreviewPage.Grid) OfficePreview.read(file, "xlsx", 2);
                    same(last.title(), "Stock");
                    same(last.rows().get(1).get(1), "Box");
                });
    }

    private static PreviewPage.Picture picture(Path file, int number) throws IOException {
        return (PreviewPage.Picture)
                OfficePreview.read(file, Documents.extension(file.toString()), number);
    }

    private static Path document(String name, String markdown) throws IOException {
        var bitmap = new BufferedImage(80, 60, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 60; y++)
            for (int x = 0; x < 80; x++) bitmap.setRGB(x, y, Color.MAGENTA.getRGB());
        var out = new ByteArrayOutputStream();
        ImageIO.write(bitmap, "png", out);
        var dot = new Picture(out.toByteArray(), "png", 80, 60);
        byte[] data = Documents.create(name, markdown, path -> dot, new ArrayList<>());
        return Files.write(Files.createTempDirectory(TMP, "preview ").resolve(name), data);
    }

    private static boolean hasColor(BufferedImage image, Color color) {
        for (int y = 0; y < image.getHeight(); y += 2)
            for (int x = 0; x < image.getWidth(); x += 2)
                if (image.getRGB(x, y) == color.getRGB()) return true;
        return false;
    }
}
