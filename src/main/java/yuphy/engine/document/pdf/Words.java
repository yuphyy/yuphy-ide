// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.pdf;

import org.apache.pdfbox.pdmodel.font.PDType0Font;

import yuphy.engine.document.content.Markdown.Run;

import java.awt.Color;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Cuts text into words and puts them into lines. */
final class Words {
    static final Color LINK = new Color(0x2F5BD0);

    /** Letters of the font for code look larger than the others. */
    private static final float SIZE_OF_CODE = 0.92f;

    /**
     * One word or a gap, with its look.
     *
     * @param color null for a block of code
     * @param gap spaces between words
     * @param breaks the line ends here
     */
    record Word(
            String text,
            PDType0Font font,
            float size,
            Color color,
            float width,
            boolean gap,
            boolean breaks,
            Run run) {
        /** A piece of a word that is too long for one line. */
        Word piece(String text) throws IOException {
            return new Word(text, font, size, color, widthOf(text, font, size), false, false, run);
        }
    }

    private final PdfFonts fonts;

    Words(PdfFonts fonts) {
        this.fonts = fonts;
    }

    static float widthOf(String text, PDType0Font font, float size) throws IOException {
        return text.isEmpty() ? 0 : font.getStringWidth(text) * size / 1000;
    }

    /** Of a line, without the gap at its end. */
    static float widthOf(List<Word> line) {
        int end = line.size();
        while (end > 0 && line.get(end - 1).gap) end--;
        float width = 0;
        for (Word w : line.subList(0, end)) width += w.width;
        return width;
    }

    List<Word> of(List<Run> runs, float size, boolean heading, Color color) throws IOException {
        List<Word> out = new ArrayList<>();
        for (Run run : runs) {
            PDType0Font font = fonts.of(run, heading);
            float own = run.code() ? size * SIZE_OF_CODE : size;
            Color ink = run.opens() ? LINK : color;
            String[] lines = run.text().split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (i > 0) out.add(new Word("", font, own, ink, 0, true, true, run));
                for (String piece : lines[i].replace("\t", "    ").split("(?<= )|(?= )")) {
                    String text = fonts.known(piece, font);
                    if (text.isEmpty()) continue;
                    float width = widthOf(text, font, own);
                    out.add(new Word(text, font, own, ink, width, text.isBlank(), false, run));
                }
            }
        }
        return out;
    }

    /** At least one line, maybe an empty one. */
    List<List<Word>> wrap(List<Word> words, float width) throws IOException {
        return new Lines(words, width).lines();
    }

    /** Fills lines of the same width one after another. */
    private final class Lines {
        private final List<Word> words;
        private final float width;
        private final List<List<Word>> lines = new ArrayList<>();
        private List<Word> line = new ArrayList<>();
        private float used;

        Lines(List<Word> words, float width) {
            this.words = words;
            this.width = width;
        }

        List<List<Word>> lines() throws IOException {
            for (int i = 0; i < words.size(); i++) {
                Word word = words.get(i);
                if (word.breaks) next();
                else if (word.gap && line.isEmpty() && word.font != fonts.mono) continue;
                else {
                    if (!word.gap && !line.isEmpty() && isForNextLine(i)) next();
                    add(withoutFullLines(word));
                }
            }
            if (!line.isEmpty() || lines.isEmpty()) lines.add(line);
            return lines;
        }

        private void next() {
            lines.add(line);
            line = new ArrayList<>();
            used = 0;
        }

        private void add(Word word) {
            if (word.text.isEmpty()) return;
            line.add(word);
            used += word.width;
        }

        /** Letters of different looks without a space between them stay together. */
        private boolean isForNextLine(int at) {
            Word word = words.get(at);
            boolean begins = at == 0 || words.get(at - 1).gap;
            float whole = word.width;
            for (int i = at + 1; i < words.size() && !words.get(i).gap; i++)
                whole += words.get(i).width;
            boolean fitsAlone = whole <= width;
            return begins && fitsAlone && used + whole > width || used + word.width > width;
        }

        /** What is left of a word that is longer than a line. */
        private Word withoutFullLines(Word word) throws IOException {
            Word rest = word;
            while (rest.width > width) {
                int cut = lettersThatFit(rest);
                line.add(rest.piece(rest.text.substring(0, cut)));
                next();
                rest = rest.piece(rest.text.substring(cut));
            }
            return rest;
        }

        /** At least one, so that the word comes to an end. */
        private int lettersThatFit(Word word) throws IOException {
            int n = 1;
            while (n < word.text.length()
                    && widthOf(word.text.substring(0, n + 1), word.font, word.size) <= width - used)
                n++;
            return n;
        }
    }
}
