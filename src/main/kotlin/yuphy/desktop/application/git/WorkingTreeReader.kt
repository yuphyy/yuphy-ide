// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.Change
import yuphy.desktop.domain.git.WorkingTree
import yuphy.engine.commit.FileChange
import yuphy.engine.common.Secrecy
import yuphy.engine.document.FileText
import yuphy.engine.git.Git
import yuphy.engine.git.GitStyle

/** Everything the commit panel needs from git. All calls are slow: use them in the background. */
class WorkingTreeReader(services: AppServices, private val base: Path) {
    private val git = Git(services)

    fun read(): WorkingTree {
        // Keep localized Git diagnostics on their own stream with the same locale as the board.
        val places =
            try {
                git.raw(
                    base,
                    emptyMap(),
                    null,
                    "rev-parse",
                    "--show-toplevel",
                    "--absolute-git-dir",
                )
            } catch (_: java.io.IOException) {
                return WorkingTree(false, "", base, emptyList(), unavailable = true)
            }
        if (!places.ok())
            return WorkingTree(
                false,
                "",
                base,
                emptyList(),
                unavailable = !missingRepository(places.err()),
            )
        val (root, dir) = places.text().trim().lines().let { it.first() to it.last() }
        val out =
            git.run(
                base,
                "--no-optional-locks",
                "status",
                "--porcelain=v1",
                "--branch",
                "-z",
                "-uall",
            )
        val head = if (out.ok()) HEAD.find(out.text().substringBefore('\u0000')) else null
        return WorkingTree(
            true,
            GitStyle.currentBranch(base),
            Path.of(root),
            if (out.ok()) parse(out.text()) else emptyList(),
            head?.groupValues?.get(1) ?: "",
            head?.groupValues?.get(2)?.toIntOrNull() ?: 0,
            head?.groupValues?.get(3)?.toIntOrNull() ?: 0,
            UnfinishedGit.of(Path.of(dir)),
            unborn =
                out.ok() &&
                    (out.text().startsWith("## No commits yet on ") ||
                        out.text().startsWith("## Initial commit on ")),
            unavailable = !out.ok(),
        )
    }

    /** The committed version; an empty text for a new file, null for a binary one. */
    fun before(c: Change): String? {
        if (c.isNew) return ""
        val out = git.run(base, "show", "HEAD:" + (c.old ?: c.path))
        return if (!out.ok()) "" else out.text().takeIf { !it.contains('\u0000') }
    }

    fun after(root: Path, c: Change): String? {
        val f = root.resolve(c.path)
        return if (c.isDeleted || !Files.isRegularFile(f)) "" else FileText.read(f)
    }

    /** Texts of the changes for the check, the message and the review. */
    fun texts(root: Path, changes: List<Change>): List<FileChange> =
        changes.map { c ->
            if (Secrecy.isSecretFile(c.path))
                return@map FileChange(
                    c.path,
                    c.old,
                    if (c.isNew) null else "",
                    if (c.isDeleted) null else "",
                    false,
                )
            val big =
                runCatching { Files.size(root.resolve(c.path)) > 2_000_000 }.getOrDefault(false)
            val before = if (big) null else before(c)
            val after = if (big) null else after(root, c)
            if (before == null || after == null) FileChange(c.path, c.old, null, null, true)
            else
                FileChange(
                    c.path,
                    c.old,
                    before.takeIf { !c.isNew },
                    after.takeIf { !c.isDeleted },
                    false,
                )
        }

    internal fun head(root: Path) =
        git.run(root, "rev-parse", "--verify", "HEAD").let { if (it.ok()) it.text().trim() else "" }

    /** Commits only the chosen files. Returns null on success or what git has said. */
    fun commit(root: Path, changes: List<Change>, message: String): String? {
        val paths = changes.flatMap { listOfNotNull(it.old, it.path) }.distinct().toTypedArray()
        if (paths.isEmpty()) return tr("Select files to commit.", "Выберите файлы для коммита.")
        val merging = git.run(root, "rev-parse", "-q", "--verify", "MERGE_HEAD").ok()
        // --only reads tracked paths from the working tree, including removals. The old
        // name of an indexed rename or deletion no longer exists for git add.
        val stage =
            changes
                .filter {
                    it.code == "??" || (merging && !it.code.startsWith("D")) || it.isConflict
                }
                .map { it.path }
                .distinct()
        if (stage.isNotEmpty()) {
            val add = git.run(root, "--literal-pathspecs", "add", "-A", "--", *stage.toTypedArray())
            if (!add.ok()) return add.text().trim()
        }
        val out =
            if (merging) git.runWithInput(root, message, "commit", "-F", "-")
            else
                git.runWithInput(
                    root,
                    message,
                    "--literal-pathspecs",
                    "commit",
                    "-F",
                    "-",
                    "--only",
                    "--",
                    *paths,
                )
        return if (out.ok()) null
        else
            out.text().trim().ifEmpty {
                tr("git did not make the commit.", "git не сделал коммит.")
            }
    }

    companion object {
        /** "## main...origin/main [ahead 1, behind 2]" */
        private val HEAD =
            Regex(
                "^## .+?\\.\\.\\.(\\S+)(?: \\[(?:ahead (\\d+))?(?:, )?(?:behind (\\d+))?[^]]*])?$"
            )

        fun parse(z: String): List<Change> {
            val parts = z.split('\u0000')
            val out = ArrayList<Change>()
            var i = 0
            while (i < parts.size) {
                val s = parts[i++]
                if (s.length < 4 || s.startsWith("## ")) continue
                val code = s.substring(0, 2)
                val moved = code[0] == 'R' || code[0] == 'C'
                val old = if (moved && i < parts.size) parts[i++] else null
                out.add(Change(s.substring(3), old.takeIf { code[0] == 'R' }, code))
            }
            return out.sortedBy { it.path.lowercase() }
        }
    }
}
