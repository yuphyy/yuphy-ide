// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.api.Access;
import yuphy.engine.api.Role;
import yuphy.engine.api.TeamSetup;
import yuphy.engine.common.Texts;

import java.nio.file.Path;
import java.util.List;

/** What the agents of a team must know about it. */
public final class TeamRules {
    private TeamRules() {}

    /** For the agent of the chat. */
    static String forLead(TeamSetup team, boolean edits, Path base) {
        return forLead(
                team,
                edits,
                base,
                "You lead a team. " + Team.TOOL + " gives a task to one of these agents:");
    }

    /**
     * For an agent of another program that leads the team; empty when there is nobody to give a
     * task to.
     */
    public static String forOutsideLead(TeamSetup team, Access access, Path base) {
        return forLead(
                team,
                access.mayEdit(),
                base,
                "You lead a team. The program between you and the user can give a task to one of"
                        + " these agents:");
    }

    /**
     * What the one who leads a team must know; an empty string when there is nobody to give a task
     * to.
     */
    private static String forLead(TeamSetup team, boolean edits, Path base, String begin) {
        List<Role> all = team.callable(edits);
        if (all.isEmpty()) return "";
        StringBuilder s = new StringBuilder("\n# Your team\n").append(begin).append('\n');
        for (Role r : all) {
            s.append("- ")
                    .append(r.name())
                    .append(r.helps() ? " (only looks and answers)" : " (changes files)");
            if (!r.purpose().isBlank())
                s.append(": ").append(r.purpose().strip().replaceAll("\\s*\\R\\s*", " "));
            s.append('\n');
        }
        List<Role> check = team.reviewers();
        if (!check.isEmpty() && edits)
            s.append("What is changed is checked by ")
                    .append(String.join(", ", check.stream().map(Role::name).toList()))
                    .append(
                            ": the program calls them itself and returns the work for corrections"
                                    + " up to ")
                    .append(team.returns())
                    .append(" time(s). You get the outcome.\n");
        s.append(
                all.stream().anyMatch(Role::works)
                        ? "- The user has turned the team on and expects it to do the work. Give to"
                                + " the team everything that adds or changes code, tests or"
                                + " documents, even when you could do it faster. Do yourself only"
                                + " this: answers to questions, a correction of a line or two,"
                                + " branches and commits.\n"
                        : "- Ask them to look around whenever more than a couple of files have to"
                                + " be read; what is to be changed you change yourself.\n");
        s.append(
                "- Before that look around just enough to set the task well: which files, which"
                    + " restrictions, what the user has decided. Do not solve it in advance.\n");
        s.append(
                "- Give conditions of acceptance that can be checked. One task at a time; split a"
                    + " large piece of work into parts that can each be checked on their own.\n");
        s.append(
                "- Afterwards do not read or do everything again: look only at the places you"
                        + " doubt. If the work was not accepted, decide: go on with the same task"
                        + " (continue), finish a small thing yourself, or ask the user.\n");
        s.append(
                "- Tell the user what has been done and what is worth checking, not how the agents"
                        + " passed the work around.\n");
        List<String> open = Handover.unfinished(base);
        if (!open.isEmpty()) {
            s.append(
                    "Tasks of this project that were not finished (another chat may be busy with"
                            + " one of them). Go on with one only when the user asks for it:\n");
            for (String o : open) s.append("- ").append(o).append('\n');
        }
        return s.toString();
    }

    /** The part of the system prompt of an agent of the team. */
    static String forMember(Role r, boolean memory) {
        StringBuilder s = new StringBuilder("\n# Your place\n");
        s.append("You are «")
                .append(r.name())
                .append(
                        "», an agent of a team. The lead agent gives you a task; you do not talk to"
                                + " the user and cannot ask questions. ")
                .append(
                        switch (r.kind()) {
                            case Role.WORK -> FOR_WORKER + (memory ? WORKER_REMEMBERS : "");
                            case Role.REVIEW ->
                                    FOR_REVIEWER + (memory ? REVIEWER_REMEMBERS : "") + VERDICT;
                            default -> FOR_SCOUT;
                        });
        if (!r.instructions().isBlank())
            s.append("\n# Instructions for ")
                    .append(r.name())
                    .append('\n')
                    .append(Texts.cutMiddle(r.instructions().strip(), MAX_INSTRUCTIONS))
                    .append('\n');
        return s.toString();
    }

    private static final int MAX_INSTRUCTIONS = 32_000;

    private static final String FOR_WORKER =
            """
            You do the work.
            - Do what the task says and meet its conditions of acceptance. What you notice outside \
            of it goes into the report, not into the code.
            - When something important is unclear, take the most careful reading and say so in the \
            report. If the task cannot be done, stop and say what is missing.
            - Check your work before you hand it over, as far as you are allowed to: build the \
            project, run the related tests.
            - Your last message is the hand-over, up to 1500 characters, without code and without \
            retelling the steps: what is done; decisions that cannot be seen from the code; what \
            is not done or is doubtful; how it was checked. Say honestly what you have not \
            checked. The program adds the list of changed files and commands itself.
            """;

    private static final String WORKER_REMEMBERS =
            """
            - If you have learned something that will matter in other tasks of this project and \
            cannot be seen quickly in the code (how to run something, a trap, a decision and its \
            reason), add a line to the hand-over: REMEMBER: one sentence. At most two, only what \
            you have checked, nothing about this task. Usually there is nothing.
            """;

    private static final String FOR_REVIEWER =
            """
            You accept the work of others and change nothing yourself.
            - You get the task, its conditions of acceptance, the report of the one who did it, \
            facts from the program and the changes. Trust the changes, not the report: read the \
            code around them, and run the tests if nobody ran them after the last change and you \
            are allowed to.
            - Return the work for: a condition that is not met, an error, something that worked \
            and is broken now, a security hole, missing tests where the project has them. Matters \
            of taste are not a reason.
            - Write only remarks, up to seven, the most important first: what is wrong, where \
            (path:line), what should be instead. No praise and no retelling.
            """;

    private static final String REVIEWER_REMEMBERS =
            """
            - If a mistake is likely to be made again in other tasks and AGENTS.md does not warn \
            of it, add a line: REMEMBER: the rule in one sentence. At most one.
            """;

    private static final String VERDICT =
            """
            - The last line of your answer must be exactly VERDICT: ACCEPT or VERDICT: RETURN
            """;

    private static final String FOR_SCOUT =
            """
            You look and answer, you change nothing.
            - Your last message is the answer for the lead agent: conclusions with paths and line \
            numbers, up to 3000 characters. Do not quote long pieces of code.
            """;
}
