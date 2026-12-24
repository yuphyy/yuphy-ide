// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import java.util.Arrays;
import java.util.Locale;

/**
 * Finds the piece of a text that the model wants to replace and explains what is wrong when it is
 * not there.
 */
record TextReplacement(String text, int count, int from, int to) {

    /**
     * @param all replace every occurrence
     */
    static TextReplacement of(String text, String wanted, String replacement, boolean all) {
        int count = 0;
        for (int i = text.indexOf(wanted); i >= 0; i = text.indexOf(wanted, i + wanted.length()))
            count++;
        if (count > 1 && !all) {
            throw new ToolError(
                    "old_string occurs "
                            + count
                            + " times. Add surrounding lines to make it unique, or set replace_all"
                            + " to true.");
        }
        if (count > 0) {
            int at = text.indexOf(wanted);
            return new TextReplacement(
                    text.replace(wanted, replacement), count, at, at + replacement.length());
        }
        int[] place = looseMatch(text, wanted); // differs only in spaces at the ends of lines
        if (place == null) throw new ToolError(notFound(text, wanted));
        return new TextReplacement(
                text.substring(0, place[0]) + replacement + text.substring(place[1]),
                1,
                place[0],
                place[0] + replacement.length());
    }

    /** Numbered lines around a changed piece, so that the model sees the outcome. */
    String around() {
        String[] lines = text.split("\n", -1);
        int first = 0, last;
        for (int i = 0; i < from && i < text.length(); i++) if (text.charAt(i) == '\n') first++;
        last = first;
        for (int i = from; i < to && i < text.length(); i++) if (text.charAt(i) == '\n') last++;
        int lo = Math.max(0, first - 3), hi = Math.min(lines.length - 1, last + 3);
        StringBuilder sb = new StringBuilder();
        for (int i = lo; i <= hi; i++) {
            if (hi - lo > 40 && i == lo + 20) {
                sb.append("   …\n");
                i = hi - 19;
            }
            String l = lines[i].length() > 300 ? lines[i].substring(0, 300) + "…" : lines[i];
            sb.append(String.format(Locale.ROOT, "%6d\t%s\n", i + 1, l));
        }
        return sb.toString();
    }

    /**
     * The only place that equals {@code wanted} if spaces at the ends of lines are ignored: {start,
     * end} or null.
     */
    private static int[] looseMatch(String text, String wanted) {
        String[] w = wanted.split("\n", -1);
        for (int i = 0; i < w.length; i++) w[i] = w[i].stripTrailing();
        if (String.join("", w).isBlank()) return null;
        String[] l = text.split("\n", -1);
        int[] found = null;
        int pos = 0;
        for (int i = 0; i + w.length <= l.length; i++) {
            boolean same = true;
            for (int k = 0; k < w.length && same; k++) same = l[i + k].stripTrailing().equals(w[k]);
            if (same) {
                if (found != null) return null;
                int end = pos;
                for (int k = 0; k < w.length; k++) end += l[i + k].length() + 1;
                found = new int[] {pos, end - 1};
            }
            pos += l[i].length() + 1;
        }
        return found;
    }

    /**
     * Explains a failed match: shows the place that differs only in indentation, when there is one.
     */
    private static String notFound(String text, String wanted) {
        String base =
                "old_string was not found in the file. It must match exactly, including"
                        + " indentation.";
        if (wanted.lines().filter(s -> !s.isBlank()).allMatch(s -> s.matches("\\s*\\d+\\t.*"))) {
            return base + " It seems to contain the line numbers that Read shows: remove them.";
        }
        String[] w = wanted.strip().split("\n", -1);
        String[] l = text.split("\n", -1);
        for (int i = 0; i + w.length <= l.length; i++) {
            boolean same = true;
            for (int k = 0; k < w.length && same; k++) same = l[i + k].strip().equals(w[k].strip());
            if (same) {
                return base
                        + " Lines "
                        + (i + 1)
                        + "–"
                        + (i + w.length)
                        + " differ only in indentation. The file has:\n"
                        + String.join("\n", Arrays.copyOfRange(l, i, i + w.length));
            }
        }
        String first = w[0].strip();
        if (first.length() > 5) {
            for (int i = 0; i < l.length; i++) {
                if (l[i].contains(first)) {
                    return base
                            + " The first line occurs at line "
                            + (i + 1)
                            + ", but the following lines differ. Read the file again from there.";
                }
            }
        }
        return base + " Read the file again.";
    }
}
