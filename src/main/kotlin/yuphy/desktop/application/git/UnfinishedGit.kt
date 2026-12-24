// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import java.nio.file.Path

object UnfinishedGit {
    /** "merge", "rebase", "cherry-pick" or "revert" when git has stopped in the middle of it. */
    fun of(gitDir: Path?): String? =
        when {
            gitDir == null -> null
            Files.isDirectory(gitDir.resolve("rebase-merge")) ||
                Files.isDirectory(gitDir.resolve("rebase-apply")) -> "rebase"
            Files.exists(gitDir.resolve("MERGE_HEAD")) -> "merge"
            Files.exists(gitDir.resolve("CHERRY_PICK_HEAD")) -> "cherry-pick"
            Files.exists(gitDir.resolve("REVERT_HEAD")) -> "revert"
            else -> null
        }
}
