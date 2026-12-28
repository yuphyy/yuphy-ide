// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.pdf;

import static yuphy.engine.document.pdf.PdfCanvas.INK;
import static yuphy.engine.document.pdf.PdfCanvas.LEFT;
import static yuphy.engine.document.pdf.PdfCanvas.WIDTH;

import yuphy.engine.document.content.Markdown.Run;
import yuphy.engine.document.content.Markdown.Table;
import yuphy.engine.document.pdf.Words.Word;

import java.awt.Color;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** A table; every page has its header once more. */
final class PdfTable {
    private static final Color HEADER = new Color(0xE9EDF5);
    private static final float PADDING = 5;

    /** Such a cell looks better on one line. */
    private static final float ONE_LINE = 70;

    private final Table table;
    private final Words words;
    private final PdfCanvas canvas;
    private final float size, lineHeight;
    private final float[] widths;
    private final boolean[] numeric;

    PdfTable(Table table, Words words, PdfCanvas canvas) throws IOException {
        this.table = table;
        this.words = words;
        this.canvas = canvas;
        int columns = table.columns();
        size = columns > 6 ? 8 : columns > 4 ? 9 : 9.8f;
        lineHeight = size * 1.4f;
        widths = widths();
        numeric = table.numericColumns();
    }

    void draw() throws IOException {
        canvas.need(3 * (lineHeight + 2 * PADDING));
        Row header = row(0);
        canvas.need(height(header.lines));
        for (int i = 0; i < table.rows().size(); i++) {
            Row current = i == 0 ? header : row(i);
            // Keep ordinary rows together. A single cell may need several pages.
            if (i > 1 && canvas.room() < height(current.lines)) nextPage(header);
            for (int first = 0; first < current.lines; ) {
                if (canvas.room() < height(1)) nextPage(current.header ? null : header);
                int capacity = (int) ((canvas.room() - 2 * PADDING + 1) / lineHeight);
                int count = Math.min(current.lines - first, Math.max(1, capacity));
                draw(current, first, count);
                first += count;
            }
        }
        canvas.down(11);
    }

    private float height(int lines) {
        return lines * lineHeight + 2 * PADDING - 1;
    }

    private void nextPage(Row header) throws IOException {
        canvas.nextPage();
        // A giant header would crowd out the data or prevent any forward progress.
        if (header != null && height(header.lines) <= canvas.room() / 2)
            draw(header, 0, header.lines);
    }

    // -------------------------------------------------------------- widths --

    /** Every column keeps its longest word, the rest is shared. */
    private float[] widths() throws IOException {
        int columns = table.columns();
        float[] least = new float[columns], wanted = new float[columns];
        for (int i = 0; i < columns; i++) measure(i, least, wanted);
        float sum = sum(wanted);
        if (sum <= WIDTH) return scaled(wanted, WIDTH / sum);
        float sumOfLeast = sum(least), extra = 0;
        if (sumOfLeast >= WIDTH) return scaled(least, WIDTH / sumOfLeast);
        for (int i = 0; i < columns; i++) extra += wanted[i] - least[i];
        float[] out = new float[columns];
        for (int i = 0; i < columns; i++)
            out[i] = least[i] + (wanted[i] - least[i]) * (WIDTH - sumOfLeast) / extra;
        return out;
    }

    private void measure(int column, float[] least, float[] wanted) throws IOException {
        float line = 0, word = 0;
        for (int i = 0; i < table.rows().size(); i++) {
            List<Word> cell = cell(i, column);
            line = Math.max(line, Words.widthOf(cell));
            for (Word w : cell) word = Math.max(word, w.width());
        }
        if (line <= ONE_LINE) word = line;
        least[column] = Math.min(word, WIDTH / 3) + 2 * PADDING + 1;
        wanted[column] = Math.max(least[column], Math.min(line + 2 * PADDING + 1, WIDTH));
    }

    private static float sum(float[] all) {
        float sum = 0;
        for (float one : all) sum += one;
        return sum;
    }

    private static float[] scaled(float[] all, float times) {
        float[] out = new float[all.length];
        for (int i = 0; i < out.length; i++) out[i] = all[i] * times;
        return out;
    }

    // ---------------------------------------------------------------- rows --

    /**
     * @param cells lines of every cell
     */
    private record Row(List<List<List<Word>>> cells, int lines, boolean header) {}

    private List<Word> cell(int row, int column) throws IOException {
        List<Run> runs = table.rows().get(row).get(column);
        return words.of(runs, size, row == 0, INK);
    }

    private Row row(int number) throws IOException {
        List<List<List<Word>>> cells = new ArrayList<>();
        int lines = 1;
        for (int i = 0; i < widths.length; i++) {
            List<List<Word>> cell = words.wrap(cell(number, i), widths[i] - 2 * PADDING);
            cells.add(cell);
            lines = Math.max(lines, cell.size());
        }
        return new Row(cells, lines, number == 0);
    }

    private void draw(Row row, int first, int count) throws IOException {
        float height = height(count);
        float y = canvas.y(), bottom = y - height, x = LEFT;
        if (row.header) canvas.fill(LEFT, bottom, WIDTH, height, HEADER);
        for (int i = 0; i < widths.length; i++) {
            float base = y - PADDING - size;
            List<List<Word>> lines = row.cells.get(i);
            for (int n = first; n < Math.min(lines.size(), first + count); n++) {
                List<Word> line = lines.get(n);
                float atRight = x + widths[i] - PADDING - Words.widthOf(line);
                canvas.text(line, numeric[i] ? atRight : x + PADDING, base);
                base -= lineHeight;
            }
            x += widths[i];
        }
        canvas.rule(bottom, 0.6f);
        canvas.down(height);
    }
}
