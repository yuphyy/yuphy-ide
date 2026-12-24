// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.file;

import yuphy.engine.common.Product;

import java.util.Set;

/** Folders that searches skip unless they are asked for directly. */
public final class SkippedFolders {
    /** Where agents of a team leave the files of their tasks. */
    public static final String TASKS = "." + Product.OLD_ID;

    public static final Set<String> NAMES =
            Set.of(
                    ".git",
                    ".hg",
                    ".svn",
                    ".idea",
                    ".gradle",
                    ".mvn",
                    ".venv",
                    "venv",
                    "node_modules",
                    "bower_components",
                    "__pycache__",
                    ".pytest_cache",
                    ".mypy_cache",
                    ".tox",
                    ".next",
                    ".nuxt",
                    "build",
                    "target",
                    "out",
                    "dist",
                    ".kotlin",
                    ".vs",
                    ".terraform",
                    ".agent",
                    TASKS);

    private SkippedFolders() {}
}
