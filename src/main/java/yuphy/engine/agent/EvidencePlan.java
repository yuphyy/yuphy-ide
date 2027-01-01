// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.llm.MaterialRoute.Mode;

import java.io.IOException;
import java.util.*;

/** Per preview. IDs belong to this part of this request, never to a project-wide index. */
public final class EvidencePlan {
    public enum Format {
        AUTO,
        EXACT,
        SUMMARY,
        FREE
    }

    static final int CANDIDATES = 2 * 1024 * 1024, EXCERPTS = 64 * 1024;
    private final Format format;
    private final String question;
    private final int count;
    private int next;

    public EvidencePlan(Format format, String question, int count) {
        this.format = format;
        this.question = question;
        this.count = Math.max(1, count);
    }

    public Format resolve(Mode mode) {
        if (format != Format.AUTO) return format;
        if (mode == Mode.NATIVE || mode == Mode.HYBRID) return Format.FREE;
        var q = question.toLowerCase(Locale.ROOT);
        var intent = AnalysisIntent.of(q);
        if (intent.compute()
                || intent.visual()
                || intent.complete()
                || Lang.contains(Lang.both("explain", "объясни"), q)
                || Lang.contains(Lang.both("summar", "сводк"), q)
                || Lang.contains(Lang.both(" and ", " и "), q)
                || q.indexOf('?') != q.lastIndexOf('?')) return Format.FREE;
        return EvidenceSearch.target(q).isEmpty() ? Format.FREE : Format.EXACT;
    }

    int localLimit() {
        return CANDIDATES / count;
    }

    record Fragment(
            String id,
            String line,
            String clause,
            String text,
            boolean context,
            boolean exception) {
        String serialized() {
            return "["
                    + id
                    + "] "
                    + line
                    + (context ? " (context)" : "")
                    + " "
                    + text.replaceAll("\\p{Cntrl}", " ");
        }
    }

    record Selection(
            Format format,
            String request,
            List<Fragment> fragments,
            boolean omitted,
            boolean missingException) {
        String data() {
            return String.join("\n", fragments.stream().map(Fragment::serialized).toList());
        }
    }

    Selection select(
            String text, int first, boolean pdf, Mode mode, boolean incomplete, Cancel cancel)
            throws IOException {
        var actual = resolve(mode);
        var result = new EvidenceSearch(question, actual == Format.SUMMARY, EXCERPTS / count, next);
        var selection = result.select(text, first, pdf, incomplete, cancel);
        next += selection.fragments().size();
        return selection;
    }
}
