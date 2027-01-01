// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.agent.EvidencePlan.*;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Keep the strongest matches plus their immediate context without indexing the workspace. */
final class EvidenceSearch {
    private static final Pattern ADDRESS =
            Pattern.compile(
                    "(?iu)(?<![\\p{L}\\p{N}.])(?:\\d{1,6}(?:\\.\\d{1,6}){1,5}|[a-z]{1,3}\\d{1,7}|\\d{1,2}:\\d{2}(?::\\d{2})?)(?![\\p{L}\\p{N}]|\\.\\d)");
    private static final Pattern QUOTED = Pattern.compile("[\"«“]([^\"»”\\n]{2,180})[\"»”]");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]{3,}");
    private static final Pattern CLAUSE =
            Pattern.compile("^\\s*(?:#{1,6}\\s*)?(\\d{1,6}(?:\\.\\d{1,6}){1,5})(?=[.)\\s]|$)");
    private final String question, target;
    private final boolean summary;
    private final int quota, offset;
    private final List<String> terms;
    private final Pattern exact;

    private record Row(
            int number,
            String reference,
            String text,
            String clause,
            int score,
            boolean exception) {}

    private static final class Hit {
        final Row previous, row;
        Row next;

        Hit(Row previous, Row row) {
            this.previous = previous;
            this.row = row;
        }
    }

    EvidenceSearch(String question, boolean summary, int quota, int offset) {
        this.question = question;
        this.summary = summary;
        this.quota = quota;
        this.offset = offset;
        String q = question.toLowerCase(Locale.ROOT);
        target = target(q);
        exact =
                target.isEmpty()
                        ? null
                        : Pattern.compile(
                                "(?<![\\p{L}\\p{N}])"
                                        + Pattern.quote(target)
                                        + "(?![\\p{L}\\p{N}]|\\.\\d)");
        terms =
                WORD.matcher(q)
                        .results()
                        .limit(24)
                        .map(m -> m.group().substring(0, Math.min(m.group().length(), 5)))
                        .distinct()
                        .toList();
    }

    static String target(String q) {
        var address = ADDRESS.matcher(q);
        if (address.find()) {
            String found = address.group();
            return address.find() ? "" : found;
        }
        var quoted = QUOTED.matcher(q);
        return quoted.find() ? quoted.group(1) : "";
    }

    static String clause(String text) {
        var match = CLAUSE.matcher(text);
        return match.find() ? match.group(1) : "";
    }

    static boolean exception(String text) {
        return Lang.contains(Lang.both("except", "исключен"), text)
                || Lang.contains(Lang.both("unless", "кроме"), text)
                || Lang.contains(Lang.both("however", "однако"), text);
    }

    private int rank(String lower, String clause) {
        int score = exact != null && exact.matcher(lower).find() ? 1000 : 0;
        if (!clause.isEmpty() && clause.equals(target)) score += 1000;
        for (var term : terms) if (lower.contains(term)) score++;
        if (score > 0 && lower.startsWith("#")) score += 2;
        return score;
    }

    Selection select(String raw, int first, boolean incomplete, Cancel cancel) throws IOException {
        line = first - 1;
        accept(raw, cancel);
        return finish(incomplete);
    }

    private final List<Hit> hits = new ArrayList<>();
    private final List<Row> exceptions = new ArrayList<>();
    private int line, available, countExceptions;
    private Row previous;
    private Hit pending;
    private String address = "";

    void page(int number, String raw, Cancel cancel) {
        previous = null;
        pending = null;
        address = "p. " + number;
        accept(raw, cancel);
    }

    void office(String reference, String text, boolean boundary, boolean preferred, Cancel cancel) {
        if (boundary) {
            previous = null;
            pending = null;
        }
        address = reference;
        accept(text, cancel, preferred ? 100 : 0);
    }

    private void accept(String raw, Cancel cancel) {
        accept(raw, cancel, 0);
    }

    private void accept(String raw, Cancel cancel, int preference) {
        var lines = raw.lines().iterator();
        while (lines.hasNext()) {
            cancel.check();
            String value = lines.next();
            line++;
            if (address.startsWith("p. ") && !AnalysisIntent.hasEvidence(value)) continue;
            if (value.isBlank()) continue;
            available++;
            String lower = value.toLowerCase(Locale.ROOT);
            String clause = clause(value);
            var row =
                    new Row(
                            line,
                            address,
                            value,
                            clause,
                            preference + rank(lower, clause),
                            exception(lower));
            if (row.exception
                    && (summary
                            || target.isEmpty()
                            || row.score > 0
                            || previous != null && previous.score >= 1000)) {
                countExceptions++;
                if (exceptions.size() < 12) exceptions.add(row);
            }
            if (pending != null) pending.next = row;
            pending = null;
            int cap = summary ? 48 : 3;
            if (hits.size() < cap || row.score > hits.getLast().row.score) {
                pending = new Hit(previous, row);
                int insert = hits.size();
                while (insert > 0 && row.score > hits.get(insert - 1).row.score) insert--;
                hits.add(insert, pending);
                if (hits.size() > cap) hits.removeLast();
            }
            previous = row;
        }
    }

    Selection finish(boolean incomplete) throws IOException {
        var selected = new LinkedHashSet<Row>();
        var focus = new HashSet<Row>();
        for (var hit : hits) {
            if (!summary && !focus.isEmpty() && (target.isEmpty() || hit.row.score < 1000)) break;
            focus.add(hit.row);
            selected.add(hit.row);
        }
        selected.addAll(exceptions);
        for (var hit : hits)
            if (focus.contains(hit.row)) {
                if (hit.previous != null) selected.add(hit.previous);
                if (hit.next != null) selected.add(hit.next);
            }
        var chosen = new TreeMap<Integer, Row>();
        int left = quota;
        for (var row : selected) {
            int bytes =
                    row.text.getBytes(StandardCharsets.UTF_8).length
                            + 64
                            + (row.reference.startsWith("p. ")
                                    ? 0
                                    : row.reference.getBytes(StandardCharsets.UTF_8).length);
            if (bytes > left) {
                if (focus.contains(row) && !summary) throw AnalysisSource.narrow();
                continue;
            }
            chosen.put(row.number, row);
            left -= bytes;
        }
        List<Fragment> fragments = new ArrayList<>();
        for (var row : chosen.values()) {
            String id = String.format(Locale.ROOT, "F%02d", offset + fragments.size() + 1);
            String address = row.reference.isEmpty() ? "L" + row.number : row.reference;
            fragments.add(
                    new Fragment(
                            id,
                            address,
                            row.clause,
                            row.text,
                            !focus.contains(row) && !row.exception,
                            row.exception));
        }
        if (fragments.isEmpty()) throw AnalysisSource.narrow();
        return new Selection(
                summary ? Format.SUMMARY : Format.EXACT,
                question,
                List.copyOf(fragments),
                incomplete || chosen.size() != available,
                incomplete
                        || countExceptions
                                > fragments.stream().filter(Fragment::exception).count());
    }
}
