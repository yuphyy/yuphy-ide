// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Lang;
import yuphy.engine.git.GitInfo;
import yuphy.engine.git.GitStyle;

import java.util.List;
import java.util.Set;

/**
 * Built-in "/" commands: ready requests to the agent. A skill of the user with the same name wins.
 */
public final class Commands {
    /**
     * @param hint what the menu says about the command
     * @param readOnly the agent may only read while it answers
     */
    public record Command(String name, String hint, boolean readOnly, String prompt) {
        @Override
        public String hint() {
            return Lang.pick(hint);
        }

        /** The program collects facts from git for it, see {@link GitInfo}. */
        boolean facts() {
            return name.equals("why") || name.equals("conflicts");
        }

        /** The model runs git itself; the other commands that only read never run anything. */
        public boolean needsGit() {
            return !name.equals("plan");
        }

        boolean git() {
            return GIT.contains(name);
        }
    }

    /** Commands that follow {@link GitStyle}. */
    private static final Set<String> GIT = Set.of("commit", "branch", "pr");

    static final String COMPACT = "compact";
    static final String MCP = "mcp";

    public static final List<Command> ALL =
            List.of(
                    new Command(
                            "plan",
                            Lang.both(
                                    "Study the code and make a plan, changing nothing",
                                    "Изучить код и составить план, ничего не меняя"),
                            true,
                            "Study the code that matters for the request below and prepare a plan"
                                    + " of the work. Do not change anything. In the plan give: what"
                                    + " exists now (with paths), the steps with the files each one"
                                    + " touches, risks and open questions. End by asking whether to"
                                    + " start."),
                    new Command(
                            "review",
                            Lang.both(
                                    "Review the uncommitted changes",
                                    "Проверить незакоммиченные изменения"),
                            true,
                            "Review the uncommitted changes of this project before they are"
                                + " committed. If a file with the changes is attached, review"
                                + " exactly it and do not run git; otherwise look at git status,"
                                + " git diff and new files. Read the code around a change when it"
                                + " matters. Look for bugs, missed cases, security problems, broken"
                                + " contracts and missing tests; ignore matters of taste. For every"
                                + " problem give the file with the line, why it is a problem and"
                                + " how to fix it, the most serious first. If there are none, say"
                                + " so. Do not change files."),
                    new Command(
                            "fix",
                            Lang.both(
                                    "Find and fix the errors in the code",
                                    "Найти и исправить ошибки в коде"),
                            false,
                            "Find the errors in the files named below and fix them. If no files are"
                                + " named, take the ones with uncommitted changes (git status)."
                                + " Build the project or run its tests first, as far as you are"
                                + " allowed to; then fix the causes, not the symptoms, and check"
                                + " again until it is clean. Do not change behaviour that is not"
                                + " broken. At the end say in a few sentences what was wrong."),
                    new Command(
                            "test",
                            Lang.both("Write tests and run them", "Написать тесты и прогнать их"),
                            false,
                            "Write tests for the code named below. If nothing is named, take the"
                                + " uncommitted changes. Use the test framework, the helpers and"
                                + " the style that the project already has; cover the normal case,"
                                + " the edges and the errors. Run the new tests if you may run"
                                + " commands. If a test shows a bug in the code, tell about it"
                                + " instead of fitting the test to it."),
                    new Command(
                            "commit",
                            Lang.both(
                                    "Write a commit message by the team's template",
                                    "Написать сообщение коммита по шаблону команды"),
                            true,
                            "Write a commit message for the current changes: look at git status,"
                                + " git diff and git diff --staged, and at the last commits (git"
                                + " log -10 --oneline) for the style. Give the message in a code"
                                + " block. Do not commit."),
                    new Command(
                            "branch",
                            Lang.both(
                                    "Create a branch by the template: /branch TASK-123 description",
                                    "Создать ветку по шаблону: /branch TASK-123 описание"),
                            false,
                            "Create a git branch for the task below and switch to it (git switch"
                                + " -c). Uncommitted changes stay as they are. If a branch with"
                                + " this name exists, tell the user and do not touch it. If you may"
                                + " not run commands, only give the name and the command. Do not"
                                + " start working on the task itself."),
                    new Command(
                            "pr",
                            Lang.both(
                                    "Write a pull request description for this branch",
                                    "Написать описание pull request по ветке"),
                            true,
                            "Write a title and a description of a pull request for the current"
                                + " branch. Find the branch it goes to (origin/HEAD, main, master"
                                + " or develop), look at the commits and the diff since their"
                                + " common ancestor. If the project has a template"
                                + " (.github/pull_request_template.md,"
                                + " .gitlab/merge_request_templates, docs), fill it in; otherwise"
                                + " tell what has changed and why, how to check it, and what the"
                                + " reviewer should look at. Only what the diff shows. Give the"
                                + " title and the description in two separate code blocks. Do not"
                                + " push and do not create the request."),
                    new Command(
                            "why",
                            Lang.both(
                                    "Why the code is like this: /why src/App.java:10-20",
                                    "Почему код такой: /why src/App.java:10-20"),
                            true,
                            "Explain to a person who is new to this project why this code is the"
                                + " way it is. Read the code itself, then use the history below."
                                + " Tell: what the code does, in a sentence or two; how it came to"
                                + " be, with dates and short hashes of the commits; which problem"
                                + " each important change solved; what may break if it is"
                                + " simplified. Tell apart what the history says and what you"
                                + " suppose. If a commit names a task and you have a tool of a"
                                + " tracker, look at the task. If the history explains nothing, say"
                                + " so. Do not judge the authors. Do not change files."),
                    new Command(
                            "conflicts",
                            Lang.both(
                                    "Resolve merge conflicts and explain the decisions",
                                    "Разрешить конфликты слияния и объяснить решения"),
                            false,
                            "Resolve the merge conflicts listed below. For every file read it, find"
                                + " the marks <<<<<<<, =======, >>>>>>> and understand from the"
                                + " changes and the commits what each side wanted. Write a result"
                                + " that keeps both intentions, not just one of the sides, and"
                                + " remove the marks; do not touch anything else in the file. If"
                                + " the sides contradict each other and the right choice depends on"
                                + " the product, do not guess: leave that place as it is and ask."
                                + " For a file deleted by one side say what you suggest and ask."
                                + " Then build the project if you may run commands and check with"
                                + " Grep that no marks are left where you have resolved them. If"
                                + " you may not change files, show the result in the answer. At the"
                                + " end give for every conflict: the file with the line, what ours"
                                + " wanted, what theirs wanted, what you have done and why. Do not"
                                + " run git add, commit, merge --continue or rebase --continue:"
                                + " tell the user to look at the result and give the commands."),
                    new Command(
                            "init",
                            Lang.both(
                                    "Create AGENTS.md: a description of the project for the agent",
                                    "Создать AGENTS.md: описание проекта для агента"),
                            false,
                            "Study this project and write AGENTS.md in its root (improve the file"
                                + " if it exists, keeping what is right in it and its section"
                                + " \"Project memory\" or \"Память проекта\" as it is): what the"
                                + " project is, how to build it, run it and run its tests,"
                                + " including a single test; how the code is organized; conventions"
                                + " that a newcomer would not guess. Only facts checked in the"
                                + " files, no general advice, at most about 80 lines."),
                    new Command(
                            MCP,
                            Lang.both(
                                    "MCP servers: what is connected and which tools there are",
                                    "MCP-серверы: что подключено и какие есть инструменты"),
                            true,
                            ""),
                    new Command(
                            COMPACT,
                            Lang.both(
                                    "Compact the chat to free the context",
                                    "Сжать историю чата, чтобы освободить контекст"),
                            true,
                            ""));

    private Commands() {}

    public static Command find(String name) {
        for (Command c : ALL) if (c.name().equals(name)) return c;
        return null;
    }
}
