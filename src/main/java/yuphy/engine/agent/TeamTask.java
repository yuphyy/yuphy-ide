// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.api.Role;
import yuphy.engine.change.FileJournal;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Texts;
import yuphy.engine.llm.LlmException;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Carries one task from the one who does it to the ones who check it and back until it is accepted
 * or the rounds are over.
 */
final class TeamTask {
    private static final int MAX_FACTS = 30;
    private static final int MAX_COMMANDS = 10;

    record Outcome(Handover.State state, int rounds, String text) {}

    private final Team team;
    private final Handover file;
    private final TeamMember worker;
    private final String title;
    private final Map<String, TeamMember> reviewers = new LinkedHashMap<>();
    private final Set<Path> changed = new LinkedHashSet<>();
    private final List<String> reports = new ArrayList<>();

    /** What the agents propose to keep in the memory of the project. */
    private final List<String> learned = new ArrayList<>();

    /** Why the work could not be checked. */
    private String trouble = "";

    private String remarks = "";

    TeamTask(Team team, Handover file, TeamMember worker, String title) {
        this.team = team;
        this.file = file;
        this.worker = worker;
        this.title = title;
    }

    Outcome run(String prompt) throws IOException {
        for (int round = 1; ; round++) {
            FileJournal journal =
                    new FileJournal(
                            team.lead().changes().journal()); // the changes of this round alone
            worker.beginRound(journal, file.id, file.rounds() + 1);
            String report;
            try {
                report =
                        worker.work(
                                prompt,
                                round == 1 ? "" : Lang.t("corrections", "доработка"),
                                said -> null);
            } catch (LlmException e) {
                List<FileJournal.Entry> changes = remember(journal);
                file.handed(
                        worker.title(),
                        Lang.t("Interrupted: ", "Работа прервана: ") + e.getMessage(),
                        facts(changes));
                return new Outcome(
                        Handover.State.STOPPED,
                        round,
                        Team.failed(worker.role(), e).content() + "\n" + changedFiles() + place());
            }
            if (!report.isBlank()) reports.add(report);
            learned.addAll(Memory.marked(report));
            List<FileJournal.Entry> changes = remember(journal);
            file.handed(worker.title(), report, facts(changes));
            Handover.State state = check(report, changes, round);
            if (state != Handover.State.RETURNED || round > team.setup().returns())
                return new Outcome(state, round, summary(state, round));
            prompt =
                    "The work was returned. Correct what is said below and nothing else, then hand"
                            + " it over again.\n\n"
                            + remarks;
        }
    }

    private List<FileJournal.Entry> remember(FileJournal journal) throws IOException {
        List<FileJournal.Entry> changes = journal.changes();
        changes.forEach(c -> changed.add(c.file()));
        return changes;
    }

    // ---------------------------------------------------------------- check --

    /** ACCEPTED, RETURNED, or HANDED when nobody has checked the work. */
    private Handover.State check(String report, List<FileJournal.Entry> changes, int round)
            throws IOException {
        List<Role> roles = team.setup().reviewers();
        boolean nothingToCheck = changes.isEmpty() && worker.commands().isEmpty();
        if (nothingToCheck || roles.isEmpty()) return Handover.State.HANDED;
        List<String> all = new ArrayList<>();
        boolean accepted = true;
        for (Role r : roles) {
            try {
                TeamMember reviewer = reviewer(r);
                reviewer.beginRound(null, file.id, file.rounds());
                WorkReview.Outcome o =
                        WorkReview.ask(
                                reviewer,
                                WorkReview.request(
                                        file,
                                        reviewer,
                                        report,
                                        facts(changes),
                                        changes,
                                        round,
                                        team::shown));
                file.checked(reviewer.title(), o.accepted(), o.remarks());
                learned.addAll(Memory.marked(o.remarks()));
                accepted &= o.accepted();
                if (!o.remarks().isBlank())
                    all.add((roles.size() > 1 ? r.name() + ":\n" : "") + o.remarks());
            } catch (LlmException e) {
                trouble =
                        r.name()
                                + " could not check the work: "
                                + e.getMessage()
                                + " Check it yourself.\n";
            }
        }
        remarks = String.join("\n\n", all);
        if (!accepted) return Handover.State.RETURNED;
        return trouble.isEmpty() ? Handover.State.ACCEPTED : Handover.State.HANDED;
    }

    private TeamMember reviewer(Role r) throws LlmException {
        TeamMember m = reviewers.get(r.id());
        if (m == null) reviewers.put(r.id(), m = team.member(r, title, team.memory(file, r)));
        return m;
    }

    // --------------------------------------------------------------- report --

    /** What the program knows about a round without asking anybody. */
    private List<String> facts(List<FileJournal.Entry> changes) {
        List<String> out = new ArrayList<>();
        for (FileJournal.Entry c : changes) {
            String what =
                    c.gone()
                            ? Lang.t("deleted", "удалён")
                            : (c.created() ? Lang.t("new, ", "новый, ") : "")
                                    + "+"
                                    + c.diff().added()
                                    + " −"
                                    + c.diff().removed();
            out.add("`" + team.shown(c.file()) + "` " + what);
        }
        if (changes.isEmpty()) out.add(Lang.t("no files were changed", "файлы не менялись"));
        List<String> commands = worker.commands();
        out.addAll(commands.subList(Math.max(0, commands.size() - MAX_COMMANDS), commands.size()));
        if (commands.isEmpty()) out.add(Lang.t("no commands were run", "команды не запускались"));
        return List.copyOf(out.subList(0, Math.min(MAX_FACTS, out.size())));
    }

    /** What the lead gets. */
    private String summary(Handover.State state, int rounds) {
        StringBuilder s =
                new StringBuilder(verdict(state, rounds))
                        .append('\n')
                        .append(trouble)
                        .append(changedFiles())
                        .append(place());
        String report =
                reports.isEmpty()
                        ? "(none)"
                        : Texts.cutMiddle(
                                String.join("\n\nAfter corrections: ", reports), Handover.WORDS);
        s.append("\nReport of ")
                .append(worker.role().name())
                .append(":\n")
                .append(report)
                .append('\n');
        if (!remarks.isEmpty())
            s.append("\nRemarks of the check:\n")
                    .append(Texts.cutMiddle(remarks, Handover.WORDS))
                    .append('\n');
        // what comes from work that was not accepted may be wrong
        if (state != Handover.State.RETURNED && !learned.isEmpty() && team.propose(learned)) {
            s.append(
                            "\n"
                                    + "Proposed to the user for the memory of the project, do not"
                                    + " propose it again:\n"
                                    + "- ")
                    .append(String.join("\n- ", learned))
                    .append('\n');
        }
        return s.toString();
    }

    private String verdict(Handover.State state, int rounds) {
        return switch (state) {
            case ACCEPTED ->
                    "The work is accepted"
                            + (rounds > 1 ? " after " + rounds + " rounds" : "")
                            + ".";
            case RETURNED ->
                    "The work is NOT accepted after "
                            + rounds
                            + " round(s): the remarks below still stand.";
            default ->
                    !changed.isEmpty()
                            ? "The work is handed over. Nobody has checked it: look at the changes"
                                    + " yourself."
                            : worker.commands().isEmpty()
                                    ? "No files were changed."
                                    : "The tools changed no files, the commands may have. Nobody"
                                            + " has checked the work.";
        };
    }

    private String changedFiles() {
        return changed.isEmpty()
                ? ""
                : "Changed files: "
                        + String.join(", ", changed.stream().map(team::shown).toList())
                        + "\n";
    }

    private String place() {
        return "Task id: " + file.id + ", all of it is in " + file.place() + "\n";
    }
}
