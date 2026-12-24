// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.file;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Texts;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** Finds project files by a part of the name, for "@" in the chat. */
public final class FileIndex {
    private static final int MAX_FILES = 60_000;
    private static final long FRESH_MS = 15_000;

    private record Listing(long at, List<String> files) {}

    private final Map<Path, Listing> cache = new ConcurrentHashMap<>();

    /** Paths relative to the root, the best matches first. */
    public List<String> find(Path root, String query, int limit) {
        Listing l = cache.get(root);
        if (l == null || System.currentTimeMillis() - l.at() > FRESH_MS) {
            l = new Listing(System.currentTimeMillis(), list(root));
            cache.put(root, l);
        }
        String q = query.trim().toLowerCase(Locale.ROOT).replace('\\', '/');
        record Hit(String path, int rank) {}
        List<Hit> hits = new ArrayList<>();
        for (String f : l.files()) {
            int r = rank(f, q);
            if (r >= 0) hits.add(new Hit(f, r));
        }
        hits.sort(
                Comparator.comparingInt(Hit::rank)
                        .thenComparingInt(h -> h.path().length())
                        .thenComparing(Hit::path));
        return hits.stream().limit(limit).map(Hit::path).toList();
    }

    /** Smaller is better, -1 when the file does not match. */
    static int rank(String path, String q) {
        if (q.isEmpty()) return path.split("/").length;
        String p = path.toLowerCase(Locale.ROOT), name = p.substring(p.lastIndexOf('/') + 1);
        if (name.equals(q)) return 0;
        if (name.startsWith(q)) return 1;
        if (capitals(path.substring(path.lastIndexOf('/') + 1)).startsWith(q))
            return 2; // "llt" → LinkedListTasks
        if (name.contains(q)) return 3;
        if (p.contains(q)) return 4;
        return -1;
    }

    private static String capitals(String name) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length(); i++)
            if (Character.isUpperCase(name.charAt(i)))
                sb.append(Character.toLowerCase(name.charAt(i)));
        return sb.toString();
    }

    private static List<String> list(Path root) {
        List<String> out = new ArrayList<>();
        try {
            walk(
                    root,
                    new Cancel(),
                    path -> {
                        out.add(Texts.slashes(root.relativize(path)));
                        return out.size() < MAX_FILES;
                    });
        } catch (IOException ignored) {
            // what was found so far is better than nothing
        }
        return out;
    }

    /** Fresh paths for searches that cannot rely on the name cache. False ends the walk. */
    public static void walk(Path root, Cancel cancel, Predicate<Path> visit) throws IOException {
        Files.walkFileTree(
                root,
                new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                        cancel.check();
                        return !dir.equals(root)
                                        && (attrs.isOther()
                                                || SkippedFolders.NAMES.contains(
                                                        dir.getFileName().toString()))
                                ? FileVisitResult.SKIP_SUBTREE
                                : FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path f, BasicFileAttributes attrs) {
                        cancel.check();
                        return !attrs.isRegularFile() || visit.test(f)
                                ? FileVisitResult.CONTINUE
                                : FileVisitResult.TERMINATE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path f, IOException e) {
                        return FileVisitResult.CONTINUE;
                    }
                });
    }
}
