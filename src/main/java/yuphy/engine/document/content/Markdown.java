// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.content;

import java.util.List;

/** What a document is made of: the blocks and the pieces of lines of a Markdown text. */
public final class Markdown {
    /** A piece of a line; {@code link} is null when it is not a link. */
    public record Run(
            String text, boolean bold, boolean italic, boolean code, boolean strike, String link) {
        static final Run PLAIN = new Run("", false, false, false, false, null);

        public static Run plain(String text) {
            return PLAIN.withText(text);
        }

        public static Run code(String text) {
            return PLAIN.withText(text).asCode();
        }

        Run withText(String t) {
            return new Run(t, bold, italic, code, strike, link);
        }

        Run asBold() {
            return new Run(text, true, italic, code, strike, link);
        }

        public Run asItalic() {
            return new Run(text, bold, true, code, strike, link);
        }

        Run asCode() {
            return new Run(text, bold, italic, true, strike, link);
        }

        Run asStrike() {
            return new Run(text, bold, italic, code, true, link);
        }

        Run linkedTo(String address) {
            return new Run(text, bold, italic, code, strike, address);
        }

        /** Its link leads out of the document; a path in the project stays an ordinary text. */
        public boolean opens() {
            return link != null && link.matches("(?i)(https?|mailto):.*");
        }
    }

    public sealed interface Block {}

    public record Heading(int level, List<Run> runs) implements Block {}

    public record Paragraph(List<Run> runs) implements Block {}

    /**
     * @param number 0 for a bullet, otherwise the number of the item
     */
    public record Item(int depth, int number, List<Run> runs) implements Block {}

    public record Quote(List<Run> runs) implements Block {}

    public record Code(String language, String text) implements Block {}

    /** The first row is the header. All the rows have the same number of cells. */
    public record Table(List<List<List<Run>>> rows) implements Block {
        public int columns() {
            return rows.get(0).size();
        }

        /** Columns that hold only numbers stand at the right together with their headers. */
        public boolean[] numericColumns() {
            boolean[] out = new boolean[columns()];
            for (int i = 0; i < out.length; i++) out[i] = isNumeric(i);
            return out;
        }

        private boolean isNumeric(int column) {
            boolean numbers = false;
            for (List<List<Run>> row : rows.subList(1, rows.size())) {
                String cell = text(row.get(column)).strip();
                if (cell.isEmpty() || cell.matches("[–—-]")) continue;
                if (!isNumber(cell)) return false;
                numbers = true;
            }
            return numbers;
        }
    }

    public record Image(String path, String alt) implements Block {}

    public record Rule() implements Block {}

    public record PageBreak() implements Block {}

    private Markdown() {}

    /** The letters without their look. */
    public static String text(List<Run> runs) {
        StringBuilder s = new StringBuilder();
        for (Run r : runs) s.append(r.text());
        return s.toString();
    }

    /** A number, maybe with spaces, a currency or a percent sign. */
    static boolean isNumber(String s) {
        return s.matches(
                "[-+−]?[$€]?[\\d\\s\u00A0\u202F.,]*\\d[\\d\\s\u00A0\u202F.,]*\\s*(%|₽|руб\\.?|\\$|€)?");
    }
}
