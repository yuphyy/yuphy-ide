// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.content;

import yuphy.engine.document.content.Markdown.Run;
import yuphy.engine.document.content.Markdown.Table;

import java.util.List;

/**
 * Widths of the columns of a table. They follow the amount of text, so that a column of numbers
 * does not take as much as a column of words.
 */
public final class ColumnWidths {
    /** "Price, $" looks better on one line. */
    private static final int ONE_LINE = 14;

    private static final int LONGEST_WORD = 24, LONGEST_LINE = 50;

    private ColumnWidths() {}

    public static int[] of(Table table, int total) {
        double[] needs = new double[table.columns()];
        double sum = 0;
        for (int i = 0; i < needs.length; i++) sum += needs[i] = need(table, i);
        int[] out = new int[needs.length];
        for (int i = 0; i < out.length; i++) out[i] = (int) (total * needs[i] / sum);
        return out;
    }

    private static double need(Table table, int column) {
        int line = 0, word = 0;
        for (List<List<Run>> row : table.rows()) {
            String cell = Markdown.text(row.get(column));
            line = Math.max(line, cell.length());
            for (String w : cell.split("\\s+")) word = Math.max(word, w.length());
        }
        if (line <= ONE_LINE) word = line;
        return Math.max(Math.min(word, LONGEST_WORD) + 2, Math.min(line, LONGEST_LINE) * 0.75 + 3);
    }
}
