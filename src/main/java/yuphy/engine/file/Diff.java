// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.file;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A line diff of two texts, for showing the agent's edits in the chat. */
public final class Diff {
    /** Lines of a difference the chat shows. */
    public static final int SHOWN = 200;

    /**
     * @param kind ' ' the same, '+' added, '-' removed; numbers are 1-based, 0 when the line is not
     *     in that version
     */
    public record Row(char kind, int before, int after, String text) {}

    private static final int MAX_CELLS = 6_000_000;
    private static final int MAX_SPARSE_EDITS = 256;
    private static final int CONTEXT = 2;

    /** {@code text} has "+", "-" and " " lines, with "…" between distant changes. */
    public record Result(int added, int removed, String text) {}

    private Diff() {}

    /** The changed middle of two texts: {@code start} equal lines stand before it. */
    private record Middle(List<String> a, int start, int end, List<String> lines) {}

    private static Middle compare(String before, String after) {
        List<String> a = split(before), b = split(after);
        int start = 0;
        while (start < a.size() && start < b.size() && a.get(start).equals(b.get(start))) start++;
        int ea = a.size(), eb = b.size();
        while (ea > start && eb > start && a.get(ea - 1).equals(b.get(eb - 1))) {
            ea--;
            eb--;
        }
        List<String> out = new ArrayList<>(); // the changed middle, every line with its mark
        int n = ea - start, m = eb - start;
        if ((long) n * m > MAX_CELLS) {
            if (!sparse(a.subList(start, ea), b.subList(start, eb), out)) {
                for (int i = start; i < ea; i++) out.add("-" + a.get(i));
                for (int j = start; j < eb; j++) out.add("+" + b.get(j));
            }
        } else {
            int[][] lcs = new int[n + 1][m + 1];
            for (int i = n - 1; i >= 0; i--) {
                for (int j = m - 1; j >= 0; j--) {
                    lcs[i][j] =
                            a.get(start + i).equals(b.get(start + j))
                                    ? lcs[i + 1][j + 1] + 1
                                    : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
                }
            }
            int i = 0, j = 0;
            while (i < n || j < m) {
                if (i < n && j < m && a.get(start + i).equals(b.get(start + j))) {
                    out.add(" " + a.get(start + i));
                    i++;
                    j++;
                } else if (i < n && (j == m || lcs[i + 1][j] >= lcs[i][j + 1])) {
                    out.add("-" + a.get(start + i++));
                } else {
                    out.add("+" + b.get(start + j++));
                }
            }
        }
        return new Middle(a, start, ea, out);
    }

    private record Match(int before, int after, int length, Match previous) {}

    /**
     * Distant small edits can overflow the LCS budget. A bounded Myers search keeps their
     * intervening context without allocating a matrix. Dense rewrites still use one block.
     */
    private static boolean sparse(List<String> before, List<String> after, List<String> out) {
        if (Math.abs(before.size() - after.size()) > MAX_SPARSE_EDITS) return false;
        int center = MAX_SPARSE_EDITS + 1;
        int[] farthest = new int[2 * center + 1];
        Match[] matches = new Match[farthest.length];
        int budget = MAX_CELLS;
        for (int edits = 0; edits <= MAX_SPARSE_EDITS; edits++) {
            for (int diagonal = -edits; diagonal <= edits; diagonal += 2) {
                int slot = center + diagonal;
                boolean remove =
                        diagonal != -edits
                                && (diagonal == edits || farthest[slot - 1] >= farthest[slot + 1]);
                int previous = remove ? slot - 1 : slot + 1;
                int start = farthest[previous] + (remove ? 1 : 0);
                int i = start, j = start - diagonal;
                while (i < before.size() && j < after.size()) {
                    if (--budget < 0) return false;
                    if (!before.get(i).equals(after.get(j))) break;
                    i++;
                    j++;
                }
                farthest[slot] = i;
                matches[slot] =
                        i == start
                                ? matches[previous]
                                : new Match(start, start - diagonal, i - start, matches[previous]);
                if (i == before.size() && j == after.size()) {
                    emitMatches(before, after, matches[slot], out);
                    return true;
                }
            }
        }
        return false;
    }

    private static void emitMatches(
            List<String> before, List<String> after, Match last, List<String> out) {
        var runs = new ArrayDeque<Match>();
        runs.push(new Match(before.size(), after.size(), 0, null));
        for (Match run = last; run != null; run = run.previous()) runs.push(run);
        int i = 0, j = 0;
        for (Match run : runs) {
            while (i < run.before()) out.add("-" + before.get(i++));
            while (j < run.after()) out.add("+" + after.get(j++));
            for (int line = 0; line < run.length(); line++) out.add(" " + before.get(i++));
            j += run.length();
        }
    }

    public static List<Diff.Row> rows(String before, String after) {
        Middle m = compare(before, after);
        List<Diff.Row> out = new ArrayList<>();
        int a = 0, b = 0;
        for (int i = 0; i < m.start(); i++) out.add(new Diff.Row(' ', ++a, ++b, m.a().get(i)));
        for (String l : m.lines()) {
            char k = l.charAt(0);
            if (k != '+') a++;
            if (k != '-') b++;
            out.add(new Diff.Row(k, k == '+' ? 0 : a, k == '-' ? 0 : b, l.substring(1)));
        }
        for (int i = m.end(); i < m.a().size(); i++)
            out.add(new Diff.Row(' ', ++a, ++b, m.a().get(i)));
        return out;
    }

    /** A line of the new text and its 1-based number. */
    public record Line(int number, String text) {}

    public static List<Line> added(String before, String after) {
        List<Line> res = new ArrayList<>();
        Middle m = compare(before, after);
        int n = m.start();
        for (String l : m.lines()) {
            if (l.charAt(0) != '-') n++;
            if (l.charAt(0) == '+') res.add(new Line(n, l.substring(1)));
        }
        return res;
    }

    /** Like {@link #of}, with numbers of the new lines, and every change is there. */
    public static String numbered(String before, String after) {
        Middle m = compare(before, after);
        List<String> all = new ArrayList<>();
        int n = Math.max(0, m.start() - CONTEXT);
        for (int i = n; i < m.start(); i++) all.add(" " + m.a().get(i));
        all.addAll(m.lines());
        for (int i = m.end(); i < Math.min(m.a().size(), m.end() + CONTEXT); i++)
            all.add(" " + m.a().get(i));
        StringBuilder sb = new StringBuilder();
        boolean gap = false;
        for (int i = 0; i < all.size(); i++) {
            char c = all.get(i).charAt(0);
            if (c != '-') n++;
            boolean near = c != ' ';
            for (int k = Math.max(0, i - CONTEXT);
                    !near && k <= Math.min(all.size() - 1, i + CONTEXT);
                    k++) near = all.get(k).charAt(0) != ' ';
            if (!near) {
                gap = true;
                continue;
            }
            if (gap) sb.append("…\n");
            gap = false;
            sb.append(c == '-' ? "     " : String.format(Locale.ROOT, "%5d", n))
                    .append(' ')
                    .append(all.get(i))
                    .append('\n');
        }
        return sb.toString().stripTrailing();
    }

    public static Result of(String before, String after, int maxLines) {
        Middle mid = compare(before, after);
        List<String> a = mid.a(), out = mid.lines();
        int start = mid.start(), ea = mid.end();
        int added = 0, removed = 0;
        for (String l : out) {
            if (l.charAt(0) == '+') added++;
            else if (l.charAt(0) == '-') removed++;
        }
        if (added + removed == 0) return new Result(0, 0, "");
        List<String> all = new ArrayList<>();
        for (int i = Math.max(0, start - CONTEXT); i < start; i++) all.add(" " + a.get(i));
        all.addAll(out);
        for (int i = ea; i < Math.min(a.size(), ea + CONTEXT); i++) all.add(" " + a.get(i));
        return new Result(added, removed, String.join("\n", compact(all, maxLines)));
    }

    /** Drops unchanged lines far from any change and cuts the rest to {@code max} lines. */
    private static List<String> compact(List<String> all, int max) {
        boolean[] keep = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).charAt(0) == ' ') continue;
            for (int k = Math.max(0, i - CONTEXT); k <= Math.min(all.size() - 1, i + CONTEXT); k++)
                keep[k] = true;
        }
        List<String> out = new ArrayList<>();
        boolean gap = false;
        for (int i = 0; i < all.size(); i++) {
            if (!keep[i]) {
                gap = !out.isEmpty();
                continue;
            }
            if (gap) out.add("…");
            gap = false;
            if (out.size() >= max) {
                out.add("…");
                break;
            }
            out.add(all.get(i));
        }
        return out;
    }

    private static List<String> split(String s) {
        List<String> l = new ArrayList<>();
        if (s.isEmpty()) return l;
        int from = 0;
        while (true) {
            int nl = s.indexOf('\n', from);
            if (nl < 0) {
                if (from < s.length()) l.add(s.substring(from));
                return l;
            }
            l.add(s.substring(from, nl));
            from = nl + 1;
        }
    }
}
