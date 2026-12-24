// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.change.FileJournal;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;
import yuphy.engine.llm.LlmException;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The check of a piece of work by another agent of the team. */
final class WorkReview {
    private static final Pattern VERDICT =
            Pattern.compile(
                    "(?im)^[\\s>*_#`]*VERDICT[\\s*_`]*:[\\s*_`]*(ACCEPT|RETURN)\\w*[\\s*_`.!]*$");
    private static final int MIN_DIFF = 8_000;
    private static final int MAX_DIFF = 60_000;

    /** What a reviewer has decided. */
    enum Verdict {
        ACCEPT("accept"),
        RETURN("return"),
        NONE(null);

        private final String id;

        Verdict(String id) {
            this.id = id;
        }

        /** For the picture of the team; null when there is no decision. */
        String id() {
            return id;
        }

        String label() {
            return switch (this) {
                case ACCEPT -> Lang.t("accepted", "принял");
                case RETURN -> Lang.t("returned", "вернул");
                case NONE -> Lang.t("no verdict", "без решения");
            };
        }
    }

    /** Work that nobody has clearly accepted is not accepted. */
    record Outcome(boolean accepted, String remarks) {}

    private WorkReview() {}

    static Outcome ask(TeamMember reviewer, String request) throws LlmException, IOException {
        String said = reviewer.work(request, "", WorkReview::verdict);
        if (verdict(said) == Verdict.NONE) {
            said +=
                    "\n"
                            + reviewer.work(
                                    "Your answer has no verdict. Answer with one line: VERDICT:"
                                            + " ACCEPT or VERDICT: RETURN",
                                    "",
                                    WorkReview::verdict);
        }
        return new Outcome(
                verdict(said) == Verdict.ACCEPT, VERDICT.matcher(said).replaceAll("").strip());
    }

    /** The last one counts. */
    static Verdict verdict(String said) {
        Matcher m = VERDICT.matcher(said);
        Verdict v = Verdict.NONE;
        while (m.find()) v = Verdict.valueOf(m.group(1).toUpperCase(Locale.ROOT));
        return v;
    }

    /**
     * Everything a reviewer needs, so that it does not have to look for it.
     *
     * @param facts what the program knows about the work
     */
    static String request(
            Handover task,
            TeamMember reviewer,
            String report,
            List<String> facts,
            List<FileJournal.Entry> changes,
            int round,
            Function<Path, String> shown) {
        StringBuilder s = new StringBuilder();
        if (reviewer.remembers())
            s.append(
                    "The work was corrected. Check your remarks and what has changed since then; do"
                            + " not look for new matters in the parts that did not change.\n");
        else s.append(task.task()).append('\n');
        s.append("\n## Report of the one who did the work\n\n")
                .append(report.isBlank() ? "(none)" : Texts.cutMiddle(report, Handover.WORDS));
        s.append("\n\n## Facts from the program\n\n");
        for (String f : facts) s.append("- ").append(f).append('\n');
        s.append("\n## Changes").append(round > 1 ? " of this round" : "").append("\n");
        int room = Math.max(MIN_DIFF, Math.min(MAX_DIFF, reviewer.window()));
        for (FileJournal.Entry c : changes) {
            String path = shown.apply(c.file());
            String d =
                    c.gone()
                            ? "(deleted)"
                            : Secrecy.isSecretFile(path)
                                    ? "(content is not shown)"
                                    : Secrecy.mask(c.diff().text());
            if (d.length() > room)
                d =
                        room < 500
                                ? "(not shown: read the file)"
                                : d.substring(0, room) + "\n… (cut: read the file)";
            room -= Math.min(room, d.length());
            s.append("\n### ")
                    .append(path)
                    .append(c.created() ? " (new)" : "")
                    .append("\n```diff\n")
                    .append(d)
                    .append("\n```\n");
        }
        if (changes.isEmpty())
            s.append("\n(no files were changed by the tools; commands may have changed some)\n");
        return s.toString();
    }
}
