// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import yuphy.engine.common.Cancel;
import yuphy.engine.file.SkippedFolders;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;

/**
 * Goes through the files of a folder, past the ones that nobody edits: build output, node_modules,
 * .git.
 */
final class FileWalk {
    private static final int MAX_VISITED = 300_000;

    interface Visitor {
        /** False stops the walk. */
        boolean file(Path f) throws IOException;
    }

    private final Cancel cancel;

    FileWalk(Cancel cancel) {
        this.cancel = cancel;
    }

    void walk(Path root, Visitor v) throws IOException {
        int[] n = {0};
        Files.walkFileTree(
                root,
                new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                        if (cancel.isCancelled()) return FileVisitResult.TERMINATE;
                        if (dir.equals(root)) return FileVisitResult.CONTINUE;
                        return SkippedFolders.NAMES.contains(dir.getFileName().toString())
                                ? FileVisitResult.SKIP_SUBTREE
                                : FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path f, BasicFileAttributes attrs)
                            throws IOException {
                        if (!attrs.isRegularFile()) return FileVisitResult.CONTINUE;
                        if (++n[0] > MAX_VISITED || cancel.isCancelled())
                            return FileVisitResult.TERMINATE;
                        return v.file(f) ? FileVisitResult.CONTINUE : FileVisitResult.TERMINATE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path f, IOException e) {
                        return FileVisitResult.CONTINUE;
                    }
                });
        cancel.check();
    }
}
