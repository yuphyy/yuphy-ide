// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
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
                "preview: only local, passive Office packages go to external renderers",
                OfficePreviewTest::externalPreview);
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
                "preview: nested slide groups map their own coordinates and preserve curves",
                OfficePreviewTest::nestedDrawing);
        test(
                "preview: open paths have an outline without a rectangular fill",
                OfficePreviewTest::openCurve);
        test(
                "preview: line breaks, spacing, run colors and vertical centering",
                OfficePreviewTest::slideLines);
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

    private static void externalPreview() throws IOException {
        Path file = document("Office.docx", "# Preview");
        byte[] original = Files.readAllBytes(file);
        check(OfficePackage.canPreview(file, "docx"), "ordinary document blocked");
        check(!OfficePackage.canPreview(file, "xlsx"), "mismatched document");
        var archive = OfficeFile.of(original);
        archive.put("word/vbaProject.bin", new byte[] {1});
        Files.write(file, archive.zip());
        check(!OfficePackage.canPreview(file, "docx"), "VBA project passed through");
        archive = OfficeFile.of(original);
        archive.put(
                "word/_rels/document.xml.rels",
                """
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="image" TargetMode="External" Target="file:///picture.png"/>
                </Relationships>
                """);
        Files.write(file, archive.zip());
        check(!OfficePackage.canPreview(file, "docx"), "linked picture passed through");
        archive = OfficeFile.of(original);
        archive.put(
                "word/document.xml",
                """
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                  <w:body><w:p><w:r><w:instrText>INCLUDE</w:instrText></w:r>
                    <w:r><w:instrText>TEXT</w:instrText></w:r></w:p></w:body>
                </w:document>
                """);
        Files.write(file, archive.zip());
        check(!OfficePackage.canPreview(file, "docx"), "split field passed through");
    }

    private static BufferedImage slide(String shapes) throws IOException {
        Path file = document("Drawing.pptx", "# Drawing");
        var archive = OfficeFile.of(Files.readAllBytes(file));
        archive.put(
                "ppt/slides/slide1.xml",
                """
                <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                       xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                  <p:cSld>
                    <p:bg><p:bgPr><a:solidFill><a:srgbClr val="FFFFFF"/></a:solidFill></p:bgPr></p:bg>
                    <p:spTree>%s</p:spTree>
                  </p:cSld>
                </p:sld>
                """
                        .formatted(shapes));
        Files.write(file, archive.zip());
        return picture(file, 1).image();
    }

    private static void nestedDrawing() throws IOException {
        // At the preview scale, 7620 EMU is one pixel. The outer group doubles the inner one.
        var image =
                slide(
                        """
                        <p:grpSp>
                          <p:grpSpPr><a:xfrm>
                            <a:off x="762000" y="1143000"/><a:ext cx="1524000" cy="1524000"/>
                            <a:chOff x="76200" y="76200"/><a:chExt cx="762000" cy="762000"/>
                          </a:xfrm></p:grpSpPr>
                          <p:grpSp>
                            <p:grpSpPr><a:xfrm flipH="1">
                              <a:off x="76200" y="76200"/><a:ext cx="762000" cy="762000"/>
                              <a:chOff x="0" y="0"/><a:chExt cx="762000" cy="762000"/>
                            </a:xfrm></p:grpSpPr>
                            <p:sp><p:spPr>
                              <a:xfrm><a:off x="0" y="0"/><a:ext cx="381000" cy="762000"/></a:xfrm>
                              <a:custGeom><a:pathLst><a:path w="100" h="100">
                                <a:moveTo><a:pt x="0" y="100"/></a:moveTo>
                                <a:quadBezTo><a:pt x="0" y="0"/><a:pt x="100" y="0"/></a:quadBezTo>
                                <a:lnTo><a:pt x="100" y="100"/></a:lnTo><a:close/>
                              </a:path></a:pathLst></a:custGeom>
                              <a:solidFill><a:srgbClr val="FF0000"/></a:solidFill>
                            </p:spPr></p:sp>
                          </p:grpSp>
                        </p:grpSp>
                        """);
        same(image.getRGB(250, 200), Color.RED.getRGB());
        same(image.getRGB(205, 345), Color.RED.getRGB());
        same(image.getRGB(150, 250), Color.WHITE.getRGB());
        same(image.getRGB(290, 160), Color.WHITE.getRGB());
    }

    private static void openCurve() throws IOException {
        var image =
                slide(
                        """
                        <p:sp><p:spPr>
                          <a:xfrm><a:off x="762000" y="762000"/><a:ext cx="762000" cy="762000"/></a:xfrm>
                          <a:custGeom><a:pathLst><a:path w="100" h="100" fill="none">
                            <a:moveTo><a:pt x="0" y="100"/></a:moveTo>
                            <a:cubicBezTo>
                              <a:pt x="0" y="0"/><a:pt x="100" y="0"/><a:pt x="100" y="100"/>
                            </a:cubicBezTo>
                          </a:path></a:pathLst></a:custGeom>
                          <a:noFill/>
                          <a:ln w="60960" cap="rnd"><a:solidFill><a:srgbClr val="0000FF"/></a:solidFill></a:ln>
                        </p:spPr></p:sp>
                        """);
        same(image.getRGB(150, 125), Color.BLUE.getRGB());
        same(image.getRGB(100, 202), Color.BLUE.getRGB());
        same(image.getRGB(150, 180), Color.WHITE.getRGB());
        same(image.getRGB(150, 199), Color.WHITE.getRGB());
    }

    private static void slideLines() throws IOException {
        var image =
                slide(
                        """
                        <p:sp>
                          <p:spPr>
                            <a:xfrm><a:off x="762000" y="1143000"/><a:ext cx="1524000" cy="762000"/></a:xfrm>
                          </p:spPr>
                          <p:txBody>
                            <a:bodyPr anchor="ctr" wrap="none" tIns="0" bIns="0"/>
                            <a:p>
                              <a:pPr algn="ctr">
                                <a:lnSpc><a:spcPts val="3000"/></a:lnSpc>
                                <a:defRPr sz="1800"><a:solidFill><a:srgbClr val="0000FF"/></a:solidFill></a:defRPr>
                              </a:pPr>
                              <a:r><a:t>HH</a:t></a:r><a:br/>
                              <a:r><a:t>H</a:t></a:r>
                              <a:r><a:rPr><a:solidFill><a:srgbClr val="FF0000"/></a:solidFill></a:rPr><a:t>H</a:t></a:r>
                              <a:br/><a:r><a:t>HH</a:t></a:r>
                            </a:p>
                          </p:txBody>
                        </p:sp>
                        """);
        check(hasColor(image.getSubimage(170, 135, 60, 15), Color.BLUE), "missing first line");
        check(hasColor(image.getSubimage(170, 185, 30, 30), Color.BLUE), "missing left run");
        check(hasColor(image.getSubimage(200, 185, 30, 30), Color.RED), "missing right run");
        check(hasColor(image.getSubimage(170, 250, 60, 15), Color.BLUE), "last line clipped");
        check(!hasColor(image.getSubimage(100, 218, 200, 14), Color.BLUE), "line spacing ignored");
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
