// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;

import yuphy.engine.document.pdf.Words.Word;

import java.awt.Color;
import java.io.IOException;
import java.util.List;

/** Pages that are filled from top to bottom. Sizes are in points, 72 to an inch. */
final class PdfCanvas {
    static final float LEFT = 56, WIDTH = PDRectangle.A4.getWidth() - 2 * LEFT;
    static final Color INK = new Color(0x1D2330),
            MUTE = new Color(0x596275),
            LINE = new Color(0xC5CBD6),
            PALE = new Color(0xF1F3F7);
    private static final float TOP = PDRectangle.A4.getHeight() - 56, BOTTOM = 60;
    private static final float SIZE_OF_PAGE_NUMBER = 9, PLACE_OF_PAGE_NUMBER = 32;

    private final PDDocument document;
    private PDPage page;
    private PDPageContentStream out;

    /** How far the page is filled; as PDF counts, from the bottom of the sheet. */
    private float y;

    PdfCanvas(PDDocument document) throws IOException {
        this.document = document;
        nextPage();
    }

    // --------------------------------------------------------------- pages --

    void nextPage() throws IOException {
        if (out != null) out.close();
        page = new PDPage(PDRectangle.A4);
        document.addPage(page);
        out = new PDPageContentStream(document, page);
        y = TOP;
    }

    float y() {
        return y;
    }

    void down(float height) {
        y -= height;
    }

    /** What is left of the page. */
    float room() {
        return y - BOTTOM;
    }

    boolean isEmpty() {
        return y > TOP - 1;
    }

    /** Goes to the next page when this one does not have so much room. */
    void need(float height) throws IOException {
        if (room() < height && !isEmpty()) nextPage();
    }

    void finish(PDType0Font font) throws IOException {
        out.close();
        int count = document.getNumberOfPages();
        for (int i = 0; count > 1 && i < count; i++) number(document.getPage(i), i + 1, font);
    }

    private void number(PDPage page, int number, PDType0Font font) throws IOException {
        String text = String.valueOf(number);
        float width = Words.widthOf(text, font, SIZE_OF_PAGE_NUMBER);
        try (PDPageContentStream over =
                new PDPageContentStream(
                        document, page, PDPageContentStream.AppendMode.APPEND, true, true)) {
            write(
                    over,
                    text,
                    font,
                    SIZE_OF_PAGE_NUMBER,
                    MUTE,
                    (PDRectangle.A4.getWidth() - width) / 2,
                    PLACE_OF_PAGE_NUMBER);
        }
    }

    // ------------------------------------------------------------- drawing --

    private static void write(
            PDPageContentStream out,
            String text,
            PDType0Font font,
            float size,
            Color color,
            float x,
            float base)
            throws IOException {
        out.beginText();
        out.setFont(font, size);
        out.setNonStrokingColor(color);
        out.newLineAtOffset(x, base);
        out.showText(text);
        out.endText();
    }

    void fill(float x, float bottom, float width, float height, Color color) throws IOException {
        out.setNonStrokingColor(color);
        out.addRect(x, bottom, width, height);
        out.fill();
    }

    void line(float x1, float y1, float x2, float y2, Color color, float thickness)
            throws IOException {
        out.setStrokingColor(color);
        out.setLineWidth(thickness);
        out.moveTo(x1, y1);
        out.lineTo(x2, y2);
        out.stroke();
    }

    /** A line of the whole width. */
    void rule(float at, float thickness) throws IOException {
        line(LEFT, at, LEFT + WIDTH, at, LINE, thickness);
    }

    void image(PDImageXObject image, float x, float width, float height) throws IOException {
        out.drawImage(image, x, y - height, width, height);
    }

    /**
     * Draws a line of text.
     *
     * @param base where its letters stand
     */
    void text(List<Word> line, float x, float base) throws IOException {
        float at = x;
        for (Word w : line) {
            word(w, at, base);
            at += w.width();
        }
    }

    private void word(Word w, float x, float base) throws IOException {
        boolean codeInText = w.run().code() && w.color() != null;
        if (codeInText && !w.gap())
            fill(x - 1, base - w.size() * 0.28f, w.width() + 2, w.size() * 1.25f, PALE);
        Color color = w.color() == null ? INK : w.color();
        write(out, w.text(), w.font(), w.size(), color, x, base);
        if (w.run().strike()) {
            float middle = base + w.size() * 0.3f;
            line(x, middle, x + w.width(), middle, color, 0.7f);
        }
        if (w.color() == Words.LINK) link(w, x, base);
    }

    private void link(Word w, float x, float base) throws IOException {
        line(x, base - 1.5f, x + w.width(), base - 1.5f, Words.LINK, 0.5f);
        PDActionURI open = new PDActionURI();
        open.setURI(w.run().link());
        PDBorderStyleDictionary border = new PDBorderStyleDictionary();
        border.setWidth(0);
        PDAnnotationLink link = new PDAnnotationLink();
        link.setRectangle(new PDRectangle(x, base - 2, w.width(), w.size() * 1.2f));
        link.setAction(open);
        link.setBorderStyle(border);
        page.getAnnotations().add(link);
    }
}
