// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import yuphy.desktop.common.tr
import yuphy.engine.common.Secrecy
import yuphy.engine.file.TaskFiles
import yuphy.engine.file.TextFile

internal data class TaskDiff(
    val task: WorkTask,
    val source: String,
    val targetBranch: String,
    val target: String,
    val paths: List<String>,
    val dirty: Boolean,
    val integrated: Boolean,
)

internal data class MergeResult(val commit: String?, val tree: String, val conflicts: List<String>)

internal class TaskReview(private val git: TaskTrees) {
    private val outdated
        get() =
            tr(
                "The review is out of date. Refresh and compare again.",
                "Сравнение устарело. Обновите и проверьте заново.",
            )

    private fun paths(dir: Path, vararg args: String): Sequence<String> {
        val raw = git.raw(dir, *args).out()
        val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString()
        check(text.isEmpty() || text.endsWith('\u0000')) { outdated }
        return CommitOverlaps.names(text)
    }

    /** Net changes since this task's base, including both names of a rename. */
    private fun changes(task: WorkTask, overlaps: Boolean): Set<String> {
        val here = task.dir
        val modified =
            paths(
                here,
                "diff",
                "--no-ext-diff",
                "--no-textconv",
                "--no-renames",
                "--name-only",
                "-z",
                task.base,
                "--",
            )
        val added = paths(here, "ls-files", "--others", "--exclude-standard", "-z")
        if (!overlaps) return (modified + added).toSet()
        val allowed = added.filter { !it.endsWith('/') && TaskFiles.safe(here, here.resolve(it)) }
        return (modified + allowed).filterNot { Secrecy.isSecretFile(it) }.toSet()
    }

    fun touched(task: WorkTask): Set<String> {
        git.verify(task)
        val source = git.head(task.dir)
        val paths = changes(task, true)
        check(git.head(task.dir) == source && git.branch(task.dir) == task.branch) { outdated }
        return paths
    }

    fun inspect(task: WorkTask): TaskDiff {
        git.verify(task)
        val here = task.dir
        val target = git.head(task.origin)
        val branch = git.branch(task.origin)
        val source = git.head(here)
        val touched = changes(task, false)
        val dirty =
            git.run(here, "status", "--porcelain=v1", "-z", "--ignore-submodules=none").isNotEmpty()
        val integrated =
            source != task.base && git.run(task.origin, "merge-base", source, target) == source
        check(
            git.head(here) == source &&
                git.head(task.origin) == target &&
                git.branch(task.origin) == branch
        ) {
            outdated
        }
        return TaskDiff(task, source, branch, target, touched.sorted(), dirty, integrated)
    }

    /**
     * The editor renders the same two-version view as Git history. No filters or link traversal.
     */
    fun versions(review: TaskDiff, path: String): Pair<String, String> {
        val task = review.task
        check(path in review.paths && inspect(task) == review) { outdated }
        val dir = task.dir
        val file = dir.resolve(path)
        TaskFiles.check(dir, file)
        val unsupported =
            tr(
                "Open this large, private or binary file locally.",
                "Откройте этот большой, закрытый или двоичный файл локально.",
            )
        check(!Secrecy.isSecretFile(path)) { unsupported }
        val max = 2L * 1024 * 1024
        fun decode(bytes: ByteArray): String {
            check(!bytes.contains(0)) { unsupported }
            return checkNotNull(TextFile.decode(bytes)?.text()) { unsupported }
        }
        val old = git.run(dir, "--literal-pathspecs", "ls-tree", "-z", task.base, "--", path)
        val before =
            if (old.isEmpty()) ""
            else {
                val blob = old.substringBefore('\t').substringAfterLast(' ')
                check(
                    " blob " in old.substringBefore('\t') &&
                        git.run(dir, "cat-file", "-s", blob).toLong() <= max
                ) {
                    unsupported
                }
                decode(git.raw(dir, "cat-file", "blob", blob).out())
            }
        val after =
            if (Files.notExists(file, NOFOLLOW_LINKS)) ""
            else {
                check(Files.isRegularFile(file, NOFOLLOW_LINKS) && Files.size(file) <= max) {
                    unsupported
                }
                decode(Files.readAllBytes(file))
            }
        return before to after
    }

    private fun validate(view: TaskDiff) {
        val t = view.task
        check(!view.dirty && view.source != t.base && !view.integrated && view.paths.isNotEmpty()) {
            tr(
                "Commit the changes in the task folder first.",
                "Сначала сделайте коммит в папке задачи.",
            )
        }
        check(inspect(t) == view && t.branch != view.targetBranch) { outdated }
        git.idle(t.origin)
        git.clean(t.dir)
        git.clean(t.origin)
        check(git.run(t.origin, "merge-base", t.base, view.target) == t.base) {
            tr(
                "The destination no longer includes the task base.",
                "В целевой ветке больше нет основы задачи.",
            )
        }
    }

    fun compare(dir: Path, base: String, head: String) =
        paths(
                dir,
                "diff",
                "--no-renames",
                "--no-ext-diff",
                "--no-textconv",
                "--name-only",
                "-z",
                base,
                head,
                "--",
            )
            .toList()

    /**
     * Git's code 1 and NUL-separated paths identify conflicts without parsing localized
     * diagnostics.
     */
    fun mergeObjects(dir: Path, left: String, right: String, message: String): MergeResult {
        val result =
            git.result(
                dir,
                "merge-tree",
                "--write-tree",
                "-z",
                "--name-only",
                "--no-messages",
                left,
                right,
            )
        check(result.code() in 0..1) {
            tr(
                "Cannot merge these commits. Check Git (2.38+) and local objects.",
                "Не удалось объединить коммиты. Проверьте Git (2.38+) и локальные объекты.",
            ) + " (" + result.code() + ") " + Secrecy.mask(result.err()).take(500)
        }
        val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(result.out())).toString()
        check(text.endsWith('\u0000')) { outdated }
        val fields = CommitOverlaps.names(text).toList()
        val tree = fields.firstOrNull()
        check(tree != null && tree.matches(Regex("[a-f0-9]{40}|[a-f0-9]{64}"))) { outdated }
        if (result.code() == 1) {
            check(fields.size > 1) { outdated }
            return MergeResult(null, tree, fields.drop(1).distinct())
        }
        check(fields.size == 1) { outdated }
        val commit =
            if (left == right) left
            else git.run(dir, "commit-tree", tree, "-p", left, "-p", right, "-m", message)
        return MergeResult(commit, tree, emptyList())
    }

    /** Prepare in the object database only. No index changes, stashing or conflict resolution. */
    fun accept(view: TaskDiff, confirmed: Boolean, checkCriteria: () -> Unit = {}) {
        check(confirmed) { tr("Confirm the merge first", "Подтвердите слияние") }
        validate(view)
        val dir = view.task.origin
        val next =
            if (git.run(dir, "merge-base", view.target, view.source) == view.target) view.source
            else
                checkNotNull(
                    mergeObjects(
                            dir,
                            view.target,
                            view.source,
                            "Merge ${view.task.branch} into ${view.targetBranch}",
                        )
                        .commit
                ) {
                    tr(
                        "Merge conflict. Review the files before continuing.",
                        "Конфликт слияния. Проверьте файлы перед продолжением.",
                    )
                }
        fastForward(dir, view.targetBranch, view.target, next) {
            validate(view)
            checkCriteria()
        }
    }

    /**
     * Last revalidation happens after checking ignored paths, immediately before the local update.
     */
    fun fastForward(
        dir: Path,
        branch: String,
        expected: String,
        next: String,
        validate: () -> Unit,
    ) {
        // Protect ignored local data as well, even on versions where a fast-forward drops it.
        val ignored =
            paths(dir, "ls-files", "--others", "--ignored", "--exclude-standard", "-z").toList()
        if (ignored.isNotEmpty()) {
            val touched =
                paths(dir, "diff", "--no-renames", "--name-only", "-z", expected, next, "--")
            val local = ignored.map { dir.resolve(it) }.toSet()
            check(
                touched.none { path ->
                    val file = dir.resolve(path)
                    file in local ||
                        (Files.exists(file, NOFOLLOW_LINKS) && local.any { it.startsWith(file) }) ||
                        generateSequence(file.parent) { it.parent }.any { it in local }
                }
            ) {
                tr("Ignored files are in the way", "Мешают игнорируемые файлы")
            }
        }
        validate()
        check(git.branch(dir) == branch && git.head(dir) == expected) { outdated }
        git.run(dir, "merge", "--ff-only", "--no-autostash", "--no-overwrite-ignore", "--", next)
        check(git.head(dir) == next && git.branch(dir) == branch) { outdated }
    }
}
