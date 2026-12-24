// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.git;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;
import yuphy.engine.git.GitInfo.Facts;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Why a piece of code is the way it is: its commits with their words and changes. */
final class CodeHistory {
    /** So many commits are shown with their changes. */
    private static final int MAX_COMMITS = 8;

    /** When no lines are named, the last commits of the file are shown. */
    private static final int LAST_COMMITS = 5;

    private static final int MAX_CHANGE = 6000, MAX_FILES = 1200;
    private static final String FORMAT = "--format=commit %h, %an, %as%n%B";
    private static final String NOT_COMMITTED = "0".repeat(40);
    private static final Pattern BLAMED = Pattern.compile("(?m)^([0-9a-f]{40}) \\d+ \\d+");

    /** {@code src/App.java:10-20} as the editor writes it, or a file attached with lines. */
    private static final Pattern PLACE =
            Pattern.compile(
                    "`?([\\p{L}\\p{N}_.$@+\\-/\\\\"
                        + " ]*[\\p{L}\\p{N}_$]\\.[A-Za-z0-9]{1,10}|[\\p{L}\\p{N}_.\\-/\\\\]+)`?(?::(\\d+)(?:\\s*[-–]\\s*(\\d+))?|"
                        + " \\((?:файл проекта|file of the project)(?:, (?:строк[аи]|lines?)"
                        + " (\\d+)(?:–(\\d+))?)?)?`?");

    /**
     * @param from 0 for the whole file
     */
    record Place(String path, int from, int to) {
        @Override
        public String toString() {
            if (from == 0) return path;
            return path + ":" + from + (to > from ? "-" + to : "");
        }
    }

    Place place(String request) {
        Matcher m = PLACE.matcher(request);
        while (m.find()) {
            String path = file(m.group(1).strip().replace('\\', '/'));
            if (path == null) continue;
            int from = number(m.group(2) != null ? m.group(2) : m.group(4), 0);
            int to = number(m.group(3) != null ? m.group(3) : m.group(5), from);
            return new Place(path, Math.min(from, to), Math.max(from, to));
        }
        return null;
    }

    /** A file of the project in the words before the numbers of lines: all of them or the last. */
    private String file(String words) {
        for (String name : List.of(words, words.substring(words.lastIndexOf(' ') + 1))) {
            if (!name.contains(".")) continue;
            try {
                Path file = base.resolve(name).normalize();
                if (file.startsWith(base) && Files.isRegularFile(file))
                    return base.relativize(file).toString().replace('\\', '/');
            } catch (InvalidPathException e) {
                // the words are not a path
            }
        }
        return null;
    }

    private static int number(String digits, int otherwise) {
        return digits == null || digits.length() > 7 ? otherwise : Integer.parseInt(digits);
    }

    private final GitInfo git;
    private final Path base;
    private final StringBuilder out = new StringBuilder();

    CodeHistory(GitInfo git, Path base) {
        this.git = git;
        this.base = base;
    }

    Facts of(String request) {
        Place at = place(request);
        if (at == null)
            return Facts.none(
                    Lang.t(
                            "Tell which code you mean: `/why src/App.java:10-20`.",
                            "Скажите, о каком коде речь: `/why src/App.java:10-20`."));
        out.append("History of `").append(at).append("`, collected by the program:\n\n");
        Map<String, Integer> lines = at.from() > 0 ? blame(at) : Map.of();
        if (lines == null) return Facts.none(noSuchLines(at));
        boolean fresh = lines.containsKey(NOT_COMMITTED);
        lines(lines);
        String log = git.run("log", "-15", "--follow", "--format=%H %as %an: %s", "--", at.path());
        if (log == null || log.isBlank()) return Facts.none(noHistory(at, fresh || at.from() == 0));
        out.append("Last commits of the file:\n")
                .append(log.replaceAll("(?m)^([0-9a-f]{9})[0-9a-f]*", "$1"))
                .append('\n');
        List<String> commits =
                lines.keySet().stream().filter(c -> !c.equals(NOT_COMMITTED)).toList();
        if (commits.isEmpty())
            commits = log.lines().limit(LAST_COMMITS).map(l -> l.split(" ")[0]).toList();
        commits.stream().limit(MAX_COMMITS).forEach(c -> commit(c, at.path()));
        if (commits.size() > MAX_COMMITS)
            out.append("and ").append(commits.size() - MAX_COMMITS).append(" more commits\n");
        return new Facts(out.toString(), null);
    }

    /** Commits to the number of lines they have left there; null when there are no such lines. */
    private Map<String, Integer> blame(Place at) {
        String blame =
                git.run(
                        "blame",
                        "-w",
                        "--porcelain",
                        "-L",
                        at.from() + "," + at.to(),
                        "--",
                        at.path());
        if (blame == null) return null;
        Map<String, Integer> lines = new LinkedHashMap<>();
        Matcher m = BLAMED.matcher(blame);
        while (m.find()) lines.merge(m.group(1), 1, Integer::sum);
        return lines;
    }

    private void lines(Map<String, Integer> lines) {
        if (lines.isEmpty()) return;
        out.append("Lines by commit:\n");
        lines.forEach((commit, count) -> {
            if (!commit.equals(NOT_COMMITTED))
                out.append(commit, 0, 9).append(": ").append(count).append('\n');
        });
        if (lines.containsKey(NOT_COMMITTED))
            out.append("not committed yet: ").append(lines.get(NOT_COMMITTED)).append('\n');
        out.append('\n');
    }

    private void commit(String commit, String path) {
        String shown =
                Secrecy.isSecretFile(path)
                        ? git.run("show", "-s", FORMAT, commit)
                        : git.run(
                                "show",
                                "--no-ext-diff",
                                "--no-textconv",
                                "--unified=3",
                                FORMAT,
                                commit,
                                "--",
                                path);
        if (shown != null)
            out.append("----\n")
                    .append(Texts.cutMiddle(Secrecy.mask(shown.strip()), MAX_CHANGE))
                    .append("\n");
        String files = git.run("show", "--stat=100", "--format=", commit);
        if (files != null)
            out.append("(the whole commit)\n")
                    .append(Texts.cutMiddle(files.strip(), MAX_FILES))
                    .append("\n");
    }

    private static String noSuchLines(Place at) {
        return Lang.t("Git history has no such lines in `", "В истории git нет этих строк `")
                + at.path()
                + Lang.t(
                        "`: the file is not in the repository yet or it is shorter.",
                        "`: файл ещё не в репозитории или в нём меньше строк.");
    }

    private static String noHistory(Place at, boolean fresh) {
        if (fresh)
            return Lang.t(
                    "This code is not in the git history yet: it is not committed.",
                    "Этого кода ещё нет в истории git: он не закоммичен.");
        return Lang.t("The file `", "У файла `")
                + at.path()
                + Lang.t("` has no history in git.", "` нет истории в git.");
    }
}
