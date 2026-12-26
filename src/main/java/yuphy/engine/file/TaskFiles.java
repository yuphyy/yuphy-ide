// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.file;

import yuphy.engine.common.Lang;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

/** Managed checkouts have canonical roots. Never follow links, including a dangling final link. */
public final class TaskFiles {
    private TaskFiles() {}

    public static boolean safe(Path root, Path file) {
        if (!file.equals(file.normalize()) || !file.startsWith(root) || file.equals(root))
            return false;
        try {
            if (!root.equals(root.toRealPath())) return false;
            Path parent = root;
            for (Path name : root.relativize(file)) {
                String part = name.toString();
                if (part.equalsIgnoreCase(".git")
                        || part.contains(":")
                        || part.endsWith(".")
                        || part.endsWith(" ")) return false;
                parent = parent.resolve(name);
                if (Files.notExists(parent, LinkOption.NOFOLLOW_LINKS)) continue;
                BasicFileAttributes a =
                        Files.readAttributes(
                                parent, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!(a.isDirectory() || a.isRegularFile())
                        || a.isSymbolicLink()
                        || a.isOther()
                        || !parent.equals(parent.toRealPath())) return false;
                if (a.isRegularFile()
                        && parent.getFileSystem().supportedFileAttributeViews().contains("unix")
                        && !Integer.valueOf(1)
                                .equals(
                                        Files.getAttribute(
                                                parent, "unix:nlink", LinkOption.NOFOLLOW_LINKS)))
                    return false;
            }
            return true;
        } catch (IOException | SecurityException e) {
            return false;
        }
    }

    public static void check(Path root, Path file) throws IOException {
        if (!safe(root, file))
            throw new IOException(
                    Lang.t("Unsafe task path", "Небезопасный путь задачи") + ": " + file);
    }
}
