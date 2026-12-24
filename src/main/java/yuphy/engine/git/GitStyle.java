// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.git;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Product;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * How the team names commits and branches. Set in the settings of the program; the file {@value
 * #FILE} in the root of a project wins, so that a team keeps the rules together with the code.
 *
 * @param commit template of the first line, for example "[{task}] {message}"; empty means "as in
 *     the history of the project"
 * @param branch template of a branch name, for example "feature/{task}"; empty means no rule
 * @param task regular expression of a task number; its first group, when there is one, is the
 *     number
 * @param language "" (as in the history), "en" or "ru"
 * @param body add a description under the first line
 * @param rules wishes and examples in the user's own words
 */
public record GitStyle(
        String commit, String branch, String task, String language, boolean body, String rules) {
    public static final String FILE = "." + Product.OLD_ID + ".json";
    public static final String TASK = "[A-Z][A-Z0-9]+-\\d+";
    public static final GitStyle DEFAULT = new GitStyle("", "", TASK, "", false, "");

    /** Kinds of changes from Conventional Commits. */
    public static final List<String> TYPES =
            List.of(
                    "feat",
                    "fix",
                    "refactor",
                    "perf",
                    "test",
                    "docs",
                    "style",
                    "build",
                    "ci",
                    "chore",
                    "revert");

    private static final Pattern HOLE = Pattern.compile("\\{([^{}]*)}");
    private static final Pattern TICKET =
            Pattern.compile("(?<![\\p{L}\\p{N}_])[\\p{L}\\p{N}_]+-\\d+(?![\\p{L}\\p{N}_])");
    private static final Set<String> COMMIT_HOLES = Set.of("task", "type", "message"),
            BRANCH_HOLES = Set.of("task", "type", "slug");

    // ---------------------------------------------------------------- rules --

    /** What is wrong with these rules, for the user; null when all is well. */
    public String problem() {
        if (!commit.isBlank()) {
            String p = holes(commit, COMMIT_HOLES);
            if (p != null) return Lang.t("Commit template: ", "Шаблон коммита: ") + p;
            if (!commit.contains("{message}"))
                return Lang.t(
                        "Commit template: it needs a place for the text, {message}.",
                        "Шаблон коммита: нужно место для текста, {message}.");
            if (commit.contains("\n"))
                return Lang.t(
                        "The commit template must be a single line.",
                        "Шаблон коммита должен быть в одну строку.");
        }
        if (!branch.isBlank()) {
            String p = holes(branch, BRANCH_HOLES);
            if (p != null) return Lang.t("Branch template: ", "Шаблон ветки: ") + p;
            // the name goes into a command, so nothing but what branch names are made of
            if (!HOLE.matcher(branch)
                    .replaceAll("x")
                    .matches("[\\p{L}\\p{N}][\\p{L}\\p{N}._/#+-]*"))
                return Lang.t(
                        "Branch template: use letters, digits and . _ / # + -",
                        "Шаблон ветки: допустимы буквы, цифры и знаки . _ / # + -");
        }
        try {
            if (Pattern.compile(task).matcher("").matches())
                return Lang.t(
                        "Task number: the expression matches an empty string.",
                        "Номер задачи: выражение подходит к пустой строке.");
        } catch (PatternSyntaxException e) {
            return Lang.t(
                            "Task number: the regular expression is wrong: ",
                            "Номер задачи: ошибка в регулярном выражении: ")
                    + e.getDescription();
        }
        return null;
    }

    private static String holes(String template, Set<String> known) {
        Matcher m = HOLE.matcher(template);
        while (m.find())
            if (!known.contains(m.group(1)))
                return Lang.t("unknown field {", "неизвестное поле {")
                        + m.group(1)
                        + Lang.t("}. There are ", "}. Есть ")
                        + String.join(
                                ", ", known.stream().sorted().map(k -> "{" + k + "}").toList())
                        + ".";
        return null;
    }

    /** The rules of the project: fields of its file replace the ones from the settings. */
    public static GitStyle of(GitStyle settings, Path base) throws IOException {
        Path f = base.resolve(FILE);
        if (!Files.isRegularFile(f)) return settings;
        GitStyle s;
        try {
            JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
            s =
                    new GitStyle(
                            text(o, "commitTemplate", settings.commit),
                            text(o, "branchTemplate", settings.branch),
                            text(o, "taskPattern", settings.task),
                            text(o, "commitLanguage", settings.language),
                            o.has("commitBody")
                                    ? o.get("commitBody").getAsBoolean()
                                    : settings.body,
                            text(o, "commitRules", settings.rules));
        } catch (RuntimeException e) {
            throw new IOException(
                    Lang.t("The file ", "Файл ")
                            + FILE
                            + Lang.t(
                                    " in the project was not read: it is not a JSON object with"
                                            + " rules.",
                                    " в проекте не прочитан: это не JSON-объект с правилами."));
        }
        String p = s.problem();
        if (p != null)
            throw new IOException(
                    Lang.t("The file ", "Файл ")
                            + FILE
                            + Lang.t(" in the project. ", " в проекте. ")
                            + p);
        return s;
    }

    private static String text(JsonObject o, String name, String fallback) {
        JsonElement e = o.get(name);
        return e == null || e.isJsonNull() ? fallback : e.getAsString().trim();
    }

    /** The content of {@value #FILE} with these rules. */
    public String toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("commitTemplate", commit);
        o.addProperty("branchTemplate", branch);
        o.addProperty("taskPattern", task);
        o.addProperty("commitLanguage", language);
        o.addProperty("commitBody", body);
        o.addProperty("commitRules", rules);
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(o)
                + "\n";
    }

    // ----------------------------------------------------------------- task --

    /** The number of the task in a message of the user; empty when there is none. */
    public String taskIn(String text) {
        return taskIn(text, false);
    }

    /** Git forbids '[' in a branch, even when the team captures IDs inside square brackets. */
    public String taskInBranch(String text) {
        return taskIn(text, true);
    }

    private String taskIn(String text, boolean branchName) {
        if (text == null) return "";
        String input = text.length() > 1000 ? text.substring(0, 1000) : text;
        Matcher rule = Pattern.compile(task).matcher(input);
        if (rule.find())
            return rule.groupCount() > 0 && rule.group(1) != null ? rule.group(1) : rule.group();
        if (!branchName || rule.groupCount() == 0) return "";
        Matcher tickets = TICKET.matcher(input);
        while (tickets.find()) {
            String id = tickets.group();
            if (rule.reset("[" + id + "]").matches() && id.equals(rule.group(1))) return id;
        }
        return "";
    }

    public boolean needsTask() {
        return commit.contains("{task}");
    }

    /**
     * The current branch of the repository this path belongs to; empty when there is none. Needs no
     * git program.
     */
    public static String currentBranch(Path inside) {
        try {
            for (Path d = inside.toAbsolutePath().normalize(); d != null; d = d.getParent()) {
                Path git = d.resolve(".git");
                if (Files.isRegularFile(git)) { // a worktree or a submodule
                    String s = Files.readString(git).trim();
                    if (!s.startsWith("gitdir:")) return "";
                    git = d.resolve(s.substring(7).trim());
                }
                if (!Files.isDirectory(git)) continue;
                String head = Files.readString(git.resolve("HEAD")).trim();
                return head.startsWith("ref: refs/heads/") ? head.substring(16) : "";
            }
        } catch (IOException | RuntimeException ignored) {
            // the name of the branch only helps, the commit works without it
        }
        return "";
    }

    // --------------------------------------------------------------- result --

    /** The first line of a commit. An empty number disappears together with its brackets. */
    public String subject(String number, String type, String message) {
        return commit.isBlank()
                ? message
                : fill(commit, Map.of("task", number, "type", type, "message", message));
    }

    private static String fill(String template, Map<String, String> values) {
        String t = template;
        for (String k : List.of("task", "type")) {
            if (values.getOrDefault(k, "").isBlank() && t.contains("{" + k + "}")) {
                String hole = "\\{" + k + "}";
                t =
                        t.replaceAll("\\[" + hole + "]\\s*|\\(" + hole + "\\)", "")
                                .replaceAll(hole + "[\\s:|/–—-]*", "");
            }
        }
        t = t.strip().replaceAll("^[\\s:|/–—-]+", "");
        Matcher m = HOLE.matcher(t);
        StringBuilder sb = new StringBuilder();
        while (m.find())
            m.appendReplacement(
                    sb, Matcher.quoteReplacement(values.getOrDefault(m.group(1), m.group())));
        return m.appendTail(sb).toString().strip();
    }

    /** The template with the number put in and the other fields left for the model. */
    String withTask(String template, String number) {
        return number.isEmpty() ? template : template.replace("{task}", number);
    }

    /** Rules about the text itself, for the model. */
    public String wording() {
        StringBuilder s = new StringBuilder();
        s.append(
                switch (language) {
                    case "en" -> "Write in English. ";
                    case "ru" -> "Write in Russian. ";
                    default ->
                            "Write in the language of the previous commits; if there are none, in"
                                    + " English. ";
                });
        if (commit.contains("{type}"))
            s.append("{type} is one of: ").append(String.join(", ", TYPES)).append(". ");
        if (!rules.isBlank())
            s.append("Rules and examples of the team, they are more important than habits: ")
                    .append(rules.strip())
                    .append(' ');
        return s.toString();
    }

    /** What a chat command adds to its request. */
    public String forCommand(String command, String current, String request) {
        StringBuilder s = new StringBuilder();
        if (!current.isEmpty()) s.append("The current branch is ").append(current).append(". ");
        if (command.equals("branch")) {
            String requested = taskInBranch(request);
            if (branch.isBlank())
                s.append(
                        "There is no template for names: follow the names of the existing branches"
                                + " (git branch -a). ");
            else
                s.append("The name must follow this template exactly: ")
                        .append(withTask(branch, requested))
                        .append(
                                " . {slug} is a short description in English,"
                                        + " words-joined-with-hyphens. ")
                        .append(
                                "{type} is one of: feature, bugfix, hotfix, refactor, docs, test,"
                                        + " chore. ")
                        .append(
                                branch.contains("{task}") && requested.isEmpty()
                                        ? "The user has not given the number of the task: ask for"
                                                + " it and do nothing else. "
                                        : "");
            return s.toString();
        }
        if (!commit.isBlank()) {
            String requested = taskIn(request);
            String number = requested.isEmpty() ? taskInBranch(current) : requested;
            s.append("The ")
                    .append(command.equals("pr") ? "title" : "first line")
                    .append(
                            " must follow this template exactly, with the same brackets, spaces and"
                                    + " letter case: ")
                    .append(withTask(commit, number))
                    .append(" . ");
            if (needsTask() && number.isEmpty())
                s.append(
                        "The branch has no number of a task: say so after the answer and leave"
                                + " {task} as it is for the user to fill in. ");
        }
        s.append(wording());
        if (command.equals("commit"))
            s.append(
                    body
                            ? "Add an empty line and a short description of what has changed and"
                                    + " why. "
                            : "Give only the first line, without a description. ");
        return s.toString();
    }

    public static List<String> lines(String s) {
        List<String> out = new ArrayList<>();
        for (String l : s.split("\n")) if (!l.isBlank()) out.add(l.strip());
        return out;
    }
}
