// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;
import yuphy.engine.file.SkippedFolders;
import yuphy.engine.file.TextFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The file through which agents hand a task over to each other: {@code
 * .digital-agent/<task>/CONTEXT.md} in the project. The program keeps it, not the models: they
 * write only their own words, the facts come from the tools. The user may edit it; the part above
 * the rounds is what an agent gets.
 */
final class Handover {
    static final String DIR = SkippedFolders.TASKS;
    static final String FILE = "CONTEXT.md";

    /** How much one agent may write into the file at a time. */
    static final int WORDS = 4000;

    private static final int MAX_HEAD = 16_000;
    private static final Pattern ROUND = Pattern.compile("(?m)^## (?:Round|Круг) \\d+[ \\t]*$");
    private static final Pattern STATE = Pattern.compile("(?m)^(?:State|Состояние): .*$");
    private static final Pattern ID = Pattern.compile("[\\p{L}\\p{N}_-]{1,90}");

    enum State {
        WORK("in work", "в работе"),
        HANDED("handed over, not checked", "сдано без проверки"),
        ACCEPTED("accepted", "принято"),
        RETURNED("not accepted", "не принято"),
        STOPPED("interrupted", "прервано");
        private final String en, ru;

        State(String en, String ru) {
            this.en = en;
            this.ru = ru;
        }

        String text() {
            return Lang.t(en, ru);
        }
    }

    final Path file;
    final String id;
    private String head;
    private final List<String> rounds = new ArrayList<>();

    private Handover(Path file, String id) {
        this.file = file;
        this.id = id;
    }

    /** Where the file is, relative to the project. */
    String place() {
        return DIR + "/" + id + "/" + FILE;
    }

    // -------------------------------------------------------------- making --

    static Handover create(
            Path base, String title, String task, List<String> accept, String context)
            throws IOException {
        Path root = Files.createDirectories(base.resolve(DIR));
        Path ignore = root.resolve(".gitignore");
        // the notes of agents are not a part of the project; whoever wants to share them removes
        // this file
        if (!Files.exists(ignore)) Files.writeString(ignore, "*\n");
        String name = LocalDate.now() + "-" + name(Secrecy.mask(title)), id = name;
        for (int n = 2; Files.exists(root.resolve(id)); n++) id = name + "-" + n;
        Handover h = new Handover(Files.createDirectories(root.resolve(id)).resolve(FILE), id);
        StringBuilder s = new StringBuilder("# ").append(line(title)).append("\n\n");
        s.append("State: \n\n");
        s.append("> ")
                .append(
                        Lang.t(
                                "Agents hand the task over through this file, the program keeps it."
                                    + " You may edit the part above the rounds: the next agent gets"
                                    + " it as it is.",
                                "Через этот файл агенты передают друг другу задачу, ведёт его"
                                    + " программа. Часть до кругов можно править: следующий агент"
                                    + " получит её такой, какая она есть."))
                .append("\n\n");
        s.append("## ")
                .append(Lang.t("Task", "Задача"))
                .append("\n\n")
                .append(quiet(task))
                .append("\n\n");
        s.append("## ").append(Lang.t("Accept when", "Условия приёмки")).append("\n\n");
        for (String a : accept) s.append("- [ ] ").append(line(a)).append('\n');
        if (accept.isEmpty())
            s.append("- [ ] ")
                    .append(
                            Lang.t(
                                    "The task is done as described, the project builds and its"
                                            + " tests pass",
                                    "Задача выполнена, как описано, проект собирается, его тесты"
                                            + " проходят"))
                    .append('\n');
        if (!context.isBlank())
            s.append("\n## ")
                    .append(Lang.t("What to know", "Что нужно знать"))
                    .append("\n\n")
                    .append(quiet(context))
                    .append('\n');
        h.head = s.toString();
        h.state(State.WORK);
        return h;
    }

    /** Null when there is no such task. */
    static Handover open(Path base, String id) throws IOException {
        if (id == null || !ID.matcher(id.strip()).matches()) return null;
        Path f = base.resolve(DIR).resolve(id.strip()).resolve(FILE);
        if (!Files.isRegularFile(f)) return null;
        Handover h = new Handover(f, id.strip());
        h.read();
        return h;
    }

    /** The user may have changed the file since the last round. */
    private void read() throws IOException {
        if (!Files.isRegularFile(file)) return;
        TextFile t = TextFile.read(file);
        String text = t == null ? "" : Secrecy.mask(t.text().replace("\r\n", "\n"));
        Matcher m = ROUND.matcher(text);
        int from = -1;
        rounds.clear();
        head = text;
        while (m.find()) {
            if (from < 0) head = text.substring(0, m.start());
            else rounds.add(text.substring(from, m.start()).strip());
            from = m.end();
        }
        if (from >= 0) rounds.add(text.substring(from).strip());
    }

    /** "Возврат без скидки" becomes "возврат-без-скидки". */
    private static String name(String title) {
        String s =
                title.toLowerCase(Locale.ROOT)
                        .replaceAll("[^\\p{L}\\p{N}]+", "-")
                        .replaceAll("^-+|-+$", "");
        if (s.length() > 48) s = s.substring(0, 48).replaceAll("-[^-]*$", "");
        return s.isEmpty() ? "task" : s;
    }

    private static String line(String s) {
        return Secrecy.mask(s)
                .strip()
                .replaceAll("\\s*\\R\\s*", " ")
                .replaceFirst("^(?:[-*]\\s+)?(?:\\[[ xX]]\\s+)?", "");
    }

    /** Words of a model must not look like a new round or another state. */
    private static String quiet(String s) {
        return Texts.cutMiddle(Secrecy.mask(s).strip(), WORDS * 2)
                .replaceAll("(?m)^#{1,2} ", "### ")
                .replaceAll("(?m)^(State|Состояние): ", "$1 – ");
    }

    // -------------------------------------------------------------- rounds --

    /**
     * @param facts what the program saw itself: changed files and commands
     */
    void handed(String who, String report, List<String> facts) throws IOException {
        read();
        StringBuilder s =
                new StringBuilder("### ")
                        .append(Lang.t("Handed over by ", "Сдал: "))
                        .append(who)
                        .append("\n\n")
                        .append(
                                quiet(
                                        report.isBlank()
                                                ? Lang.t("(no report)", "(без отчёта)")
                                                : report))
                        .append('\n');
        if (!facts.isEmpty()) {
            s.append('\n')
                    .append(Lang.t("Facts, written by the program:", "Факты, записала программа:"))
                    .append("\n\n");
            for (String f : facts) s.append("- ").append(f).append('\n');
        }
        rounds.add(s.toString().strip());
        save();
    }

    void checked(String who, boolean accepted, String remarks) throws IOException {
        read();
        String s =
                "### "
                        + (accepted
                                ? Lang.t("Accepted by ", "Принял: ")
                                : Lang.t("Returned by ", "Вернул: "))
                        + who
                        + (remarks.isBlank() ? "" : "\n\n" + quiet(remarks));
        if (rounds.isEmpty()) rounds.add(s);
        else rounds.set(rounds.size() - 1, rounds.get(rounds.size() - 1) + "\n\n" + s);
        save();
    }

    void state(State s) throws IOException {
        read();
        String line =
                Lang.t("State: ", "Состояние: ")
                        + s.text()
                        + " · "
                        + LocalDateTime.now()
                                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        Matcher m = STATE.matcher(head);
        head =
                m.find()
                        ? head.substring(0, m.start()) + line + head.substring(m.end())
                        : line + "\n\n" + head;
        if (s == State.ACCEPTED) head = head.replace("- [ ] ", "- [x] ");
        save();
    }

    int rounds() {
        return rounds.size();
    }

    String title() {
        Matcher m = Pattern.compile("(?m)^# (.+)$").matcher(head);
        return m.find() ? m.group(1).strip() : id;
    }

    private void save() throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text(), StandardCharsets.UTF_8);
    }

    /** The whole file. */
    String text() {
        StringBuilder s = new StringBuilder(head.stripTrailing()).append('\n');
        for (int i = 0; i < rounds.size(); i++)
            s.append("\n## ")
                    .append(Lang.t("Round ", "Круг "))
                    .append(i + 1)
                    .append("\n\n")
                    .append(rounds.get(i))
                    .append('\n');
        return Secrecy.mask(s.toString());
    }

    // ------------------------------------------------------------- reading --

    /** The task itself, for an agent that begins with it. */
    String task() {
        String s =
                STATE.matcher(head)
                        .replaceFirst("")
                        .replaceFirst("(?m)^> .*\\n", "")
                        .replaceAll("\\n{3,}", "\n\n")
                        .strip();
        return Texts.cutMiddle(s, MAX_HEAD);
    }

    /**
     * For an agent that takes over from another one: the task and where it stands. Earlier rounds
     * stay in the file.
     */
    String everything() {
        return task()
                + (rounds.isEmpty()
                        ? ""
                        : "\n\n## Where it stands (round "
                                + rounds.size()
                                + ")\n\n"
                                + rounds.get(rounds.size() - 1));
    }

    /** A line for every task of the project that was not finished, the newest first. */
    static List<String> unfinished(Path base) {
        Path root = base.resolve(DIR);
        if (!Files.isDirectory(root)) return List.of();
        List<String> out = new ArrayList<>();
        try (Stream<Path> all = Files.list(root)) {
            for (Path d :
                    all.filter(Files::isDirectory)
                            .sorted(
                                    Comparator.comparing((Path p) -> p.getFileName().toString())
                                            .reversed())
                            .limit(40)
                            .toList()) {
                Handover h = open(base, d.getFileName().toString());
                if (h == null) continue;
                Matcher m = STATE.matcher(h.head);
                String state = m.find() ? m.group().replaceFirst("^[^:]*: ", "") : "";
                if (state.startsWith(State.ACCEPTED.en) || state.startsWith(State.ACCEPTED.ru))
                    continue;
                out.add(h.id + ": " + h.title() + (state.isEmpty() ? "" : " (" + state + ")"));
                if (out.size() == 5) break;
            }
        } catch (IOException | RuntimeException e) {
            return out;
        }
        return out;
    }
}
