// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.pdf;

import static yuphy.engine.document.pdf.PdfCanvas.INK;
import static yuphy.engine.document.pdf.PdfCanvas.LEFT;
import static yuphy.engine.document.pdf.PdfCanvas.LINE;
import static yuphy.engine.document.pdf.PdfCanvas.MUTE;
import static yuphy.engine.document.pdf.PdfCanvas.PALE;
import static yuphy.engine.document.pdf.PdfCanvas.WIDTH;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import yuphy.engine.document.content.Markdown.Block;
import yuphy.engine.document.content.Markdown.Code;
import yuphy.engine.document.content.Markdown.Heading;
import yuphy.engine.document.content.Markdown.Image;
import yuphy.engine.document.content.Markdown.Item;
import yuphy.engine.document.content.Markdown.PageBreak;
import yuphy.engine.document.content.Markdown.Paragraph;
import yuphy.engine.document.content.Markdown.Quote;
import yuphy.engine.document.content.Markdown.Rule;
import yuphy.engine.document.content.Markdown.Run;
import yuphy.engine.document.content.Markdown.Table;
import yuphy.engine.document.content.Picture;
import yuphy.engine.document.content.Pictures;
import yuphy.engine.document.pdf.Words.Word;

import java.awt.Color;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Lays out the blocks of a text on pages. */
final class PdfWriter {
    private static final Color TITLE = new Color(0x1F3864);
    private static final float TEXT = 10.5f, TEXT_LINE = 15.5f;
    private static final float CODE = 9.6f, CODE_LINE = 13;
    private static final float[] HEADINGS = {21, 16, 13.5f, 12, 11, 11};

    /** A screen has 96 dots per inch, and a sheet has 72 points. */
    private static final float POINTS_IN_PIXEL = 0.75f;

    private static final float MAX_PICTURE_HEIGHT = 560;
    private static final int MAX_MISSING_SHOWN = 20;

    private final PDDocument document;
    private final Pictures pictures;
    private final List<String> notes;
    private final PdfFonts fonts;
    private final Words words;
    private final PdfCanvas canvas;
    private boolean afterItem;

    PdfWriter(PDDocument document, Pictures pictures, List<String> notes) throws IOException {
        this.document = document;
        this.pictures = pictures;
        this.notes = notes;
        this.fonts = new PdfFonts(document);
        this.words = new Words(fonts);
        this.canvas = new PdfCanvas(document);
    }

    void add(Block block) throws IOException {
        if (afterItem && !(block instanceof Item)) canvas.down(5);
        afterItem = block instanceof Item;
        switch (block) {
            case Heading h -> heading(h);
            case Paragraph p -> {
                text(p.runs(), INK, LEFT, WIDTH, false);
                canvas.down(7);
            }
            case Quote q -> {
                text(q.runs(), MUTE, LEFT + 14, WIDTH - 16, true);
                canvas.down(7);
            }
            case Item i -> item(i);
            case Code c -> code(c.text());
            case Table t -> new PdfTable(t, words, canvas).draw();
            case Image i -> image(i);
            case Rule r -> {
                canvas.need(16);
                canvas.rule(canvas.y() - 6, 0.8f);
                canvas.down(16);
            }
            case PageBreak b -> canvas.nextPage();
        }
    }

    void finish() throws IOException {
        canvas.finish(fonts.plain);
        List<String> missing = fonts.missing();
        if (!missing.isEmpty())
            notes.add(
                    "The font of the PDF has no signs for: "
                            + String.join(" ", missing.stream().limit(MAX_MISSING_SHOWN).toList())
                            + ". They were left out.");
    }

    private void heading(Heading h) throws IOException {
        int level = h.level();
        float size = HEADINGS[level - 1], height = size * 1.3f;
        List<List<Word>> lines =
                words.wrap(words.of(h.runs(), size, true, level <= 2 ? TITLE : INK), WIDTH);
        if (!canvas.isEmpty()) canvas.down(level == 1 ? 16 : level == 2 ? 13 : 9);
        canvas.need(lines.size() * size * 1.3f + 40); // not alone at the bottom of a page
        flow(lines, LEFT, size, height, false);
        canvas.down(level == 1 ? 9 : 5);
    }

    private void text(List<Run> runs, Color color, float x, float width, boolean bar)
            throws IOException {
        flow(words.wrap(words.of(runs, TEXT, false, color), width), x, TEXT, TEXT_LINE, bar);
    }

    /**
     * Lines that may go over to the next page.
     *
     * @param bar a line at the left, as a quotation has
     */
    private void flow(List<List<Word>> lines, float x, float size, float height, boolean bar)
            throws IOException {
        for (int i = 0; i < lines.size(); i++) {
            canvas.need(i == 0 && lines.size() > 1 ? 2 * height : height);
            float y = canvas.y();
            if (bar) canvas.line(x - 10, y - height + 2, x - 10, y + 1, LINE, 2);
            canvas.text(lines.get(i), x, y - size);
            canvas.down(height);
        }
    }

    private void item(Item i) throws IOException {
        float x = LEFT + 16 + 16 * i.depth();
        canvas.need(TEXT_LINE);
        String mark = i.number() > 0 ? i.number() + "." : i.depth() % 2 == 0 ? "•" : "–";
        canvas.text(
                words.of(List.of(Run.plain(mark)), TEXT, false, MUTE),
                x - (i.number() > 9 ? 18 : 14),
                canvas.y() - TEXT);
        text(i.runs(), INK, x + 2, WIDTH - (x - LEFT) - 4, false);
        canvas.down(2.5f);
    }

    /** On a pale ground, which every page has for its part of the code. */
    private void code(String text) throws IOException {
        List<List<Word>> lines = new ArrayList<>();
        for (String line : text.split("\n", -1)) {
            Run run = Run.code(line.isEmpty() ? " " : line);
            lines.addAll(words.wrap(words.of(List.of(run), CODE, false, null), WIDTH - 20));
        }
        canvas.need(Math.min(lines.size(), 4) * CODE_LINE + 14);
        int done = 0;
        while (done < lines.size()) {
            int fit = (int) ((canvas.room() - 12) / CODE_LINE);
            int count = Math.max(1, Math.min(lines.size() - done, fit));
            float height = count * CODE_LINE + 12, y = canvas.y();
            canvas.fill(LEFT, y - count * CODE_LINE - 12, WIDTH, height, PALE);
            for (int i = 0; i < count; i++)
                canvas.text(lines.get(done + i), LEFT + 10, y - 6 - i * CODE_LINE - 9);
            canvas.down(height);
            done += count;
            if (done < lines.size()) canvas.nextPage();
        }
        canvas.down(9);
    }

    private void image(Image i) throws IOException {
        Picture p = pictures.get(i.path());
        if (p == null) {
            notes.add("The picture " + i.path() + " was not found, so it is not in the document.");
            return;
        }
        float scale =
                Math.min(
                        POINTS_IN_PIXEL,
                        Math.min(WIDTH / p.width(), MAX_PICTURE_HEIGHT / p.height()));
        float width = p.width() * scale, height = p.height() * scale;
        PDImageXObject image = PDImageXObject.createFromByteArray(document, p.data(), i.path());
        canvas.need(height + 10);
        canvas.image(image, LEFT + (WIDTH - width) / 2, width, height);
        canvas.down(height + 12);
    }
}
