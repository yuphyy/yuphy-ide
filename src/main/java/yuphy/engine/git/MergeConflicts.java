// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.git;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;
import yuphy.engine.git.GitInfo.Facts;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** What both sides have changed in the files that git could not merge. */
final class MergeConflicts {
    /** What is going on, and what "ours" and "theirs" mean then. */
    private enum Action {
        MERGE(
                "A merge is going on: \"ours\" is the current branch, \"theirs\" is the branch"
                        + " being merged in."),
        REBASE(
                "A rebase is going on, so the sides are swapped: \"ours\" (HEAD) is the branch the"
                        + " work is moved onto, \"theirs\" is the user's own commit that is being"
                        + " moved."),
        CHERRY_PICK(
                "A cherry-pick is going on: \"ours\" is the current branch, \"theirs\" is the"
                        + " commit being taken."),
        REVERT(
                "A revert is going on: \"ours\" is the current branch, \"theirs\" is the state"
                        + " before the commit being reverted.");

        final String meaning;

        Action(String meaning) {
            this.meaning = meaning;
        }

        /** The name git gives to the other side. */
        String theirs() {
            return name() + "_HEAD";
        }
    }

    /** Versions of a file git keeps during a conflict. */
    private static final int COMMON = 1, OURS = 2, THEIRS = 3;

    private static final int MAX_ALL = 90_000, LEAST_FOR_FILE = 3000;
    private static final String COMMIT = "--format=%h %an, %as: %s";

    private final GitInfo git;
    private final Path base;
    private final StringBuilder out = new StringBuilder();

    MergeConflicts(GitInfo git, Path base) {
        this.git = git;
        this.base = base;
    }

    Facts facts() {
        String unmerged = git.run("ls-files", "-u", "-z", "--full-name");
        String root = git.run("rev-parse", "--show-toplevel");
        if (unmerged == null || root == null)
            return Facts.none(
                    Lang.t(
                            "Could not ask git about conflicts.",
                            "Не удалось спросить git о конфликтах."));
        Map<String, Set<Integer>> files = versions(unmerged);
        if (files.isEmpty())
            return Facts.none(Lang.t("There are no merge conflicts.", "Конфликтов слияния нет."));

        out.append("State of the repository, collected by the program. Its root is ")
                .append(root.strip())
                .append(". ");
        Action action = action();
        sides(action);
        out.append("Files with conflicts: ").append(files.size()).append("\n\n");
        String common = action == null ? null : git.run("merge-base", "HEAD", action.theirs());
        int room = Math.max(LEAST_FOR_FILE, MAX_ALL / files.size());
        files.forEach((file, versions) -> {
            out.append("## ").append(file).append(" — ").append(kind(versions));
            out.append('\n');
            if (common != null) commits(file, action, common.strip());
            changes(file, versions, room / 2);
            out.append('\n');
        });
        return new Facts(out.toString(), null);
    }

    /** Files to the versions they have. A line is "mode hash version TAB name". */
    private static Map<String, Set<Integer>> versions(String unmerged) {
        Map<String, Set<Integer>> files = new LinkedHashMap<>();
        for (String line : unmerged.split("\0")) {
            int tab = line.indexOf('\t');
            if (tab > 0)
                files.computeIfAbsent(line.substring(tab + 1), k -> new TreeSet<>())
                        .add(line.charAt(tab - 1) - '0');
        }
        return files;
    }

    /** Null for example for a stash. */
    private Action action() {
        for (Action a : Action.values())
            if (git.run("rev-parse", "-q", "--verify", a.theirs()) != null) return a;
        return null;
    }

    private void sides(Action action) {
        out.append(
                        action == null
                                ? "\"ours\" is the current state, \"theirs\" is what is being"
                                        + " applied (for example a stash)."
                                : action.meaning)
                .append('\n');
        String ours = git.run("log", "-1", COMMIT, "HEAD"),
                theirs = action == null ? null : git.run("log", "-1", COMMIT, action.theirs());
        if (ours != null)
            out.append("ours: ").append(GitStyle.currentBranch(base)).append(" ").append(ours);
        if (theirs != null) out.append("theirs: ").append(theirs);
    }

    private static String kind(Set<Integer> versions) {
        if (!versions.contains(COMMON)) return "added by both sides";
        if (!versions.contains(OURS)) return "deleted by ours, changed by theirs";
        return versions.contains(THEIRS)
                ? "changed by both sides"
                : "changed by ours, deleted by theirs";
    }

    /** Only a merge brings many commits of theirs, the other actions bring one. */
    private void commits(String file, Action action, String common) {
        commits("ours", common + "..HEAD", file);
        if (action == Action.MERGE) commits("theirs", common + ".." + action.theirs(), file);
    }

    private void commits(String side, String range, String file) {
        // git understands such a path from any folder of the repository
        String path = ":(top)" + file;
        String log = git.run("log", "-8", "--no-merges", "--format=%h %an: %s", range, "--", path);
        if (log != null && !log.isBlank())
            out.append("commits of ").append(side).append(":\n").append(log);
    }

    private void changes(String file, Set<Integer> versions, int room) {
        if (Secrecy.isSecretFile(file)) {
            out.append("(content is not shown)\n");
            return;
        }
        if (!versions.contains(COMMON)) return;
        if (versions.contains(OURS)) change("ours", file, OURS, room);
        if (versions.contains(THEIRS)) change("theirs", file, THEIRS, room);
    }

    private void change(String side, String file, int version, int room) {
        String diff =
                git.run(
                        "diff",
                        "--no-ext-diff",
                        "--no-textconv",
                        "--unified=2",
                        ":" + COMMON + ":" + file,
                        ":" + version + ":" + file);
        if (diff == null) return;
        String lines = diff.replaceAll("(?m)^(diff|index|---|\\+\\+\\+) .*\\n", "");
        out.append("what ")
                .append(side)
                .append(" has changed since the common version:\n")
                .append(Texts.cutMiddle(Secrecy.mask(lines).strip(), room))
                .append("\n");
    }
}
