// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.process;

import yuphy.engine.common.Platform;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Finds programs the way a terminal does. */
public final class ProgramFinder {
    private ProgramFinder() {}

    /** Names of variables ignore letter case on Windows ("Path"). */
    public static String variable(Map<String, String> env, String name) {
        String v = env.get(name);
        if (v != null || !Platform.WINDOWS && !name.equals("PATH") && !name.equals("PATHEXT"))
            return v;
        for (Map.Entry<String, String> e : env.entrySet())
            if (e.getKey().equalsIgnoreCase(name)) return e.getValue();
        return null;
    }

    /**
     * Full path of a program found through PATH. Windows starts only .exe by a bare name, while
     * npx, uvx and others are often .cmd files. Null when there is no such program.
     */
    public static String find(String program, Map<String, String> env, Path dir, boolean windows) {
        List<String> endings = windows ? endings(program, env) : List.of("");
        for (String folder : folders(program, env, dir, windows)) {
            try {
                for (String end : endings) {
                    Path f = Path.of(folder).resolve(program + end);
                    if (Files.isRegularFile(f) && (windows || Files.isExecutable(f)))
                        return f.toString();
                }
            } catch (InvalidPathException ignored) {
                // one spoiled folder in PATH must not hide the others
            }
        }
        return null;
    }

    private static List<String> endings(String program, Map<String, String> env) {
        String listed = variable(env, "PATHEXT");
        if (listed == null || listed.isBlank()) listed = ".COM;.EXE;.BAT;.CMD";
        List<String> known =
                Arrays.stream(listed.toLowerCase(Locale.ROOT).split(";"))
                        .filter(ending -> !ending.isBlank())
                        .toList();
        String name = program.toLowerCase(Locale.ROOT);
        return known.stream().anyMatch(name::endsWith) ? List.of("") : known;
    }

    /** A name with a folder is looked for only from {@code dir}. */
    private static List<String> folders(
            String program, Map<String, String> env, Path dir, boolean windows) {
        if (program.contains("/") || windows && program.contains("\\"))
            return List.of(dir.toString());
        String path = variable(env, "PATH");
        return Arrays.stream((path == null ? "" : path).split(windows ? ";" : ":"))
                .map(folder -> folder.trim().replace("\"", ""))
                .filter(folder -> !folder.isEmpty())
                .toList();
    }

    /** The same for the system of the user. */
    public static String find(String program, Map<String, String> env, Path dir) {
        return find(program, env, dir, Platform.WINDOWS);
    }
}
