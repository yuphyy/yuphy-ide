// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Finds the files that have appeared or changed in a folder. */
final class FolderState {
    private final Path dir;
    private final Map<Path, String> before;

    FolderState(Path dir) throws IOException {
        this.dir = dir;
        this.before = read(dir);
    }

    private static Map<Path, String> read(Path dir) throws IOException {
        Map<Path, String> state = new HashMap<>();
        if (!Files.isDirectory(dir)) return state;
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path f : s.filter(Files::isRegularFile).toList()) {
                try {
                    state.put(f, Files.size(f) + "|" + Files.getLastModifiedTime(f).toMillis());
                } catch (IOException ignored) {
                    // the file is gone already
                }
            }
        }
        return state;
    }

    /** Hidden folders belong to the program, not to the user. */
    List<Path> changed() throws IOException {
        Map<Path, String> now = read(dir);
        return now.keySet().stream()
                .filter(f ->
                        !now.get(f).equals(before.get(f))
                                && !dir.relativize(f).toString().startsWith("."))
                .sorted()
                .toList();
    }
}
