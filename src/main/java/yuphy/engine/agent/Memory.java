// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.file.TextFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What is worth knowing in every task of a project: a section of its AGENTS.md. Agents only propose
 * notes. The user decides, because this file is an instruction for all agents, and a wrong or
 * planted line would spoil everything after it.
 */
public final class Memory {
    static final String TOOL = "Remember";
    static final int MAX_NOTE = 300;

    /** From here on the model is asked to tidy up: the file goes into every request. */
    static final int MANY = 30;

    private static final Pattern HEADING =
            Pattern.compile("#{1,3}\\s+(?:Project memory|Память проекта)\\s*");
    private static final Pattern BULLET = Pattern.compile("[-*]\\s+(.*)");

    /** A line in the report of an agent of the team. */
    private static final Pattern MARK =
            Pattern.compile("(?imu)^[\\s>*_-]*(?:REMEMBER|ЗАПОМНИТЬ)[\\s*_]*:[\\s*_]*(.+)$");

    /**
     * @param outdated a note of the file that is no longer true and should go
     */
    public record Note(String text, boolean outdated) {}

    private Memory() {}

    /** The file agents of this project read: a new AGENTS.md would hide an existing CLAUDE.md. */
    public static Path file(Path base) {
        Path agents = base.resolve("AGENTS.md"), claude = base.resolve("CLAUDE.md");
        return !Files.isRegularFile(agents) && Files.isRegularFile(claude) ? claude : agents;
    }

    // ------------------------------------------------------------- reading --

    /** The section in the lines of the file: [heading, end), and its notes. */
    private static final class Section {
        final List<String> lines;
        int from = -1, end;

        /** First line, line after the last one and the text of every note. */
        final List<int[]> places = new ArrayList<>();

        final List<String> notes = new ArrayList<>();

        Section(String text) {
            lines = new ArrayList<>(Arrays.asList(text.split("\n", -1)));
            boolean code = false;
            for (int i = 0; i < lines.size(); i++) {
                String l = lines.get(i);
                if (l.strip().startsWith("```")) code = !code;
                if (code) continue;
                if (from < 0) {
                    if (HEADING.matcher(l).matches()) from = i;
                    continue;
                }
                if (l.matches("#{1,3}\\s.*")) {
                    end = i;
                    break;
                }
                Matcher m = BULLET.matcher(l);
                if (m.matches()) {
                    places.add(new int[] {i, i + 1});
                    notes.add(m.group(1).strip());
                } else if (!notes.isEmpty()
                        && !l.isBlank()
                        && l.startsWith(" ")
                        && places.get(places.size() - 1)[1] == i) {
                    places.get(places.size() - 1)[1] = i + 1;
                    notes.set(notes.size() - 1, notes.get(notes.size() - 1) + " " + l.strip());
                }
            }
            if (end == 0) end = lines.size();
        }
    }

    private static String text(Path base) throws IOException {
        Path f = file(base);
        if (!Files.isRegularFile(f)) return "";
        TextFile t = TextFile.read(f);
        return t == null ? "" : t.text();
    }

    static List<String> notes(Path base) {
        try {
            return new Section(text(base)).notes;
        } catch (IOException e) {
            return List.of();
        }
    }

    private static String key(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    // ----------------------------------------------------------- proposals --

    /** What agents of a team wrote for the memory in their reports. */
    static List<String> marked(String report) {
        List<String> out = new ArrayList<>();
        Matcher m = MARK.matcher(report);
        while (m.find()) out.add(m.group(1).replaceAll("[\\s*_]+$", "").strip());
        return out;
    }

    /**
     * Adds to {@code all} what may be shown to the user.
     *
     * @return why something was left out, for the model
     */
    static List<String> propose(
            Path base, List<String> add, List<String> outdated, List<Note> all) {
        List<String> refused = new ArrayList<>();
        String file;
        List<String> now;
        try {
            file = text(base);
            now = new Section(file).notes;
        } catch (IOException e) {
            return List.of("The file cannot be read: " + e.getMessage());
        }
        String known = " " + key(file) + " ";
        for (String s : add) {
            String n =
                    s.strip().replaceAll("\\s*\\R\\s*", " ").replaceFirst("^(?:[-*]|#+)\\s+", "");
            String k = key(n),
                    begin = "\"" + (n.length() > 60 ? n.substring(0, 60) + "…" : n) + "\"";
            if (k.isEmpty()) continue;
            if (n.length() > MAX_NOTE)
                refused.add(begin + " is longer than " + MAX_NOTE + " characters");
            else if (Secrecy.hasSecret(n)) refused.add("a note that looks like a secret");
            else if (known.contains(" " + k + " ")) refused.add(begin + " is in the file already");
            else if (all.stream().noneMatch(x -> !x.outdated() && key(x.text()).equals(k)))
                all.add(new Note(n, false));
        }
        for (String s : outdated) {
            String k = key(s);
            String old =
                    k.isEmpty()
                            ? null
                            : now.stream().filter(x -> key(x).equals(k)).findFirst().orElse(null);
            if (old == null)
                refused.add(
                        "there is no note \""
                                + s.strip()
                                + "\" in the memory section; copy it as it stands there");
            else if (all.stream().noneMatch(x -> x.outdated() && x.text().equals(old)))
                all.add(new Note(old, true));
        }
        return refused;
    }

    // ------------------------------------------------------------- writing --

    /**
     * Writes what the user has agreed to. The rest of the file, its encoding and line ends stay as
     * they were.
     */
    public static Path apply(Path base, List<Note> notes) throws IOException {
        Path f = file(base);
        TextFile old = Files.isRegularFile(f) ? TextFile.read(f) : null;
        if (old == null && Files.isRegularFile(f))
            throw new IOException(
                    Lang.t("This is not a text file: ", "Это не текстовый файл: ")
                            + f.getFileName());
        Section s =
                new Section(
                        old == null
                                ? "# " + base.toAbsolutePath().normalize().getFileName() + "\n"
                                : old.text());
        for (int i = s.notes.size() - 1; i >= 0; i--) {
            String k = key(s.notes.get(i));
            if (notes.stream().noneMatch(n -> n.outdated() && key(n.text()).equals(k))) continue;
            int[] p = s.places.get(i);
            s.lines.subList(p[0], p[1]).clear();
            s.end -= p[1] - p[0];
        }
        String text = String.join("\n", s.lines);
        s = new Section(text);
        List<String> fresh = new ArrayList<>();
        for (Note n : notes) {
            String k = key(n.text());
            if (!n.outdated()
                    && s.notes.stream().noneMatch(x -> key(x).equals(k))
                    && fresh.stream().noneMatch(x -> key(x).equals(k)))
                fresh.add("- " + n.text().replaceAll("\\s*\\R\\s*", " "));
        }
        if (!fresh.isEmpty()) {
            if (s.from < 0) {
                while (!s.lines.isEmpty() && s.lines.get(s.lines.size() - 1).isBlank())
                    s.lines.remove(s.lines.size() - 1);
                s.lines.addAll(List.of("", "## " + Lang.t("Project memory", "Память проекта"), ""));
                s.lines.addAll(fresh);
                s.lines.add("");
            } else {
                int at = s.end;
                while (at > s.from + 1 && s.lines.get(at - 1).isBlank()) at--;
                if (at == s.from + 1) { // the section is empty: only blank lines are left in it
                    s.lines.subList(at, s.end).clear();
                    fresh.add(0, "");
                    fresh.add("");
                } else if (at == s.lines.size()) {
                    fresh.add("");
                }
                s.lines.addAll(at, fresh);
            }
            text = String.join("\n", s.lines);
        }
        if (old == null) Files.writeString(f, text);
        else if (!text.equals(old.text())) old.write(f, text);
        return f;
    }
}
