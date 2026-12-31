// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.util.UUID
import yuphy.desktop.application.AppServices
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.git.Git

/** Immutable local receipt. The ID also names the ordinary chat in this project. */
data class WorkTask(
    val id: String,
    val repository: String,
    val common: String,
    val base: String,
    val branch: String,
    val path: String,
    val title: String,
    val goal: String,
    val environment: String = "local",
    val planned: List<String>? = null,
) {
    val dir
        get() = Path.of(path)

    val origin
        get() = Path.of(repository)
}

/** A single observation of a checkout. Never retained between validations. */
internal data class GitLayout(val common: Path, val admin: Path)

class TaskTrees(
    internal val app: AppServices,
    internal val cancel: Cancel = Cancel(),
    private val localOnly: Boolean = false,
) {
    private val git = Git(app)
    private val home
        get() = app.home.toRealPath()

    private val records
        get() = home.resolve("task-links")

    private val root
        get() = home.resolve("worktrees")

    private val mismatch
        get() =
            tr(
                "Task folder, repository or branch changed. Check Git.",
                "Папка, репозиторий или ветка задачи изменились. Проверьте Git.",
            )

    private val interrupted
        get() =
            tr(
                "Setup interrupted. Inspect the folder and Git worktrees.",
                "Создание прервано. Проверьте папку и рабочие деревья Git.",
            )

    private fun receipt(id: String): Path {
        require(UUID.fromString(id).toString() == id) { mismatch }
        return records.resolve("$id.json")
    }

    fun read(id: String): WorkTask {
        val file = receipt(id)
        check(Files.isRegularFile(file, NOFOLLOW_LINKS) && records.toRealPath() == records) {
            mismatch
        }
        val task = Gson().fromJson(Files.readString(file), WorkTask::class.java)
        check(
            task.id == id &&
                task.dir == root.resolve(id) &&
                task.environment == "local" &&
                task.planned == plannedPaths(task.planned.orEmpty().joinToString("\n")) &&
                task.base.matches(Regex("[a-f0-9]{40}|[a-f0-9]{64}"))
        ) {
            mismatch
        }
        return task
    }

    var skippedRecords = false
        private set

    fun list(repository: Path): List<WorkTask> {
        skippedRecords = false
        if (Files.notExists(records)) return emptyList()
        val actual = repository.toRealPath()
        return Files.list(records).use { files ->
            files
                .filter { it.toString().endsWith(".json") }
                .iterator()
                .asSequence()
                .mapNotNull { file ->
                    try {
                        val task = read(file.fileName.toString().removeSuffix(".json"))
                        requireNotNull(task.title)
                        task.takeIf { it.origin == actual }
                    } catch (e: Exception) {
                        // Records for all repositories share one folder. Keep direct reads
                        // strict, and never copy the contents of a damaged record to logs.
                        skippedRecords = true
                        null
                    }
                }
                .sortedBy { it.title }
                .toList()
        }
    }

    internal fun run(dir: Path, vararg args: String): String =
        raw(dir, *args).text().removeSuffix("\n").removeSuffix("\r")

    internal fun result(dir: Path, vararg args: String, input: ByteArray? = null): Git.Raw {
        check(
            listOf(
                    "GIT_DIR",
                    "GIT_WORK_TREE",
                    "GIT_COMMON_DIR",
                    "GIT_INDEX_FILE",
                    "GIT_OBJECT_DIRECTORY",
                )
                .none { app.environment().containsKey(it) }
        ) {
            tr("Git environment overrides the project", "Переменные Git переопределяют проект")
        }
        val result =
            try {
                git.rawCancellable(
                    dir,
                    buildMap {
                        put("GIT_OPTIONAL_LOCKS", "0")
                        put("GIT_TERMINAL_PROMPT", "0")
                        if (localOnly) put("GIT_NO_LAZY_FETCH", "1")
                    },
                    input,
                    cancel,
                    *args,
                )
            } catch (e: java.io.IOException) {
                cancel.check()
                throw e
            }
        return result
    }

    internal fun raw(dir: Path, vararg args: String, input: ByteArray? = null): Git.Raw {
        val result = result(dir, *args, input = input)
        check(result.ok()) {
            tr("Git failed", "Ошибка Git") +
                " (${result.code()}): " +
                Secrecy.mask(result.err().ifEmpty { result.text() }).take(1500)
        }
        return result
    }

    /** Checking the local base must not change branches, files or the index. */
    internal fun readiness(dir: Path): GitReadiness =
        try {
            val head = result(dir, "rev-parse", "--verify", "--quiet", "HEAD^{commit}")
            when {
                head.ok() -> GitReadiness.READY
                missingRepository(head.err()) -> GitReadiness.MISSING
                head.code() == 1 -> {
                    val ref = result(dir, "symbolic-ref", "-q", "HEAD").text().trim()
                    if (
                        ref.startsWith("refs/heads/") &&
                            result(dir, "show-ref", "--verify", "--quiet", ref).code() == 1
                    )
                        GitReadiness.UNBORN
                    else GitReadiness.UNAVAILABLE
                }
                else -> GitReadiness.UNAVAILABLE
            }
        } catch (_: java.io.IOException) {
            cancel.check()
            GitReadiness.UNAVAILABLE
        }

    internal fun areCommits(dir: Path, heads: List<String>): Boolean {
        val objectId = Regex("[0-9a-f]{40}([0-9a-f]{24})?")
        if (heads.isEmpty() || !heads.all(objectId::matches)) return false
        // Batch mode can exit successfully even for missing objects. Match every row and type.
        val reply =
            raw(
                    dir,
                    "cat-file",
                    "--batch-check=%(objectname) %(objecttype)",
                    input = heads.joinToString("\n", postfix = "\n").toByteArray(),
                )
                .text()
        return reply == heads.joinToString("\n", postfix = "\n") { "$it commit" }
    }

    internal fun head(dir: Path) = run(dir, "rev-parse", "--verify", "HEAD")

    internal fun branch(dir: Path) = run(dir, "symbolic-ref", "HEAD").removePrefix("refs/heads/")

    internal fun admin(dir: Path) =
        Path.of(run(dir, "rev-parse", "--absolute-git-dir")).toRealPath()

    internal fun repository(dir: Path): Path = layout(dir).common

    internal fun layout(dir: Path): GitLayout {
        val flags = arrayOf("--show-toplevel", "--git-common-dir", "--absolute-git-dir")
        fun query(vararg options: String) =
            raw(dir, "rev-parse", "--path-format=absolute", *options).text().removeSuffix("\n")
        val lines = query(*flags).split('\n')
        // rev-parse has no NUL separator. Read each field separately for names containing LF.
        val names = if (lines.size == flags.size) lines else flags.map { query(it) }
        val paths =
            names.map {
                val path = Path.of(if (yuphy.desktop.common.WINDOWS) it.removeSuffix("\r") else it)
                check(path.isAbsolute) { mismatch }
                path.toRealPath()
            }
        check(paths[0] == dir) { mismatch }
        return GitLayout(paths[1], paths[2])
    }

    internal fun idle(dir: Path) = checkIdle(admin(dir))

    internal fun checkIdle(admin: Path) {
        val pending =
            UnfinishedGit.of(admin)
                ?: listOf("index.lock", "locked", "sequencer", "BISECT_START").find {
                    Files.exists(admin.resolve(it))
                }
        check(pending == null) {
            tr("Finish the Git operation first", "Сначала завершите операцию Git") + ": $pending"
        }
    }

    fun create(
        repository: Path,
        ref: String,
        title: String,
        goal: String,
        name: String = "",
        scope: String = "",
        id: String = UUID.randomUUID().toString(),
    ): WorkTask {
        val origin = repository.toRealPath()
        require(title.isNotBlank() && goal.isNotBlank() && ref.isNotBlank()) {
            tr("Enter a title, goal and base", "Укажите название, цель и основу")
        }
        check(!home.startsWith(origin) && !origin.startsWith(root)) { mismatch }
        val (common, adminDir) = layout(origin)
        checkIdle(adminDir)
        val source =
            if (ref == "HEAD" || ref.matches(Regex("[a-fA-F0-9]{7,64}"))) ref
            else {
                run(origin, "check-ref-format", "refs/heads/$ref")
                "refs/heads/$ref"
            }
        val base = run(origin, "rev-parse", "--verify", "--end-of-options", "$source^{commit}")
        val file = receipt(id)
        check(Files.notExists(file, NOFOLLOW_LINKS)) { mismatch }
        val branch = name.trim().ifEmpty { "agent/$id" }
        check(
            !branch.startsWith("-") && run(origin, "check-ref-format", "--branch", branch) == branch
        ) {
            mismatch
        }
        val refs =
            branch.indices.filter { branch[it] == '/' }.map { "refs/heads/" + branch.take(it) }
        val target = "refs/heads/$branch"
        val conflicts =
            run(origin, "for-each-ref", "--format=%(refname)", *(refs + target).toTypedArray())
                .lines()
        check(conflicts.none { it in refs || it == target || it.startsWith("$target/") }) {
            tr("Branch already exists", "Ветка уже существует") + ": $branch"
        }
        val dir = root.resolve(id)
        for (folder in listOf(records, root)) check(
            Files.createDirectories(folder).toRealPath() == folder
        ) {
            mismatch
        }
        check(Files.notExists(dir, NOFOLLOW_LINKS)) { mismatch }
        val task =
            WorkTask(
                id,
                origin.toString(),
                common.toString(),
                base,
                branch,
                dir.toString(),
                title.trim(),
                goal.trim(),
                planned = plannedPaths(scope),
            )
        // A crash before the final marker leaves a visible, non-operable receipt. Never retry add.
        Files.createFile(file)
        writeAtomically(file, Gson().toJson(task))
        try {
            run(origin, "worktree", "add", "-b", branch, "--", dir.toString(), base)
        } catch (failure: Exception) {
            // A cancelled creation token cannot prove that Git left no artifacts.
            runCatching {
                    val probe = TaskTrees(app, localOnly = true)
                    if (
                        Files.notExists(dir, NOFOLLOW_LINKS) &&
                            probe
                                .run(origin, "for-each-ref", "--format=%(refname)", target)
                                .isEmpty() &&
                            !probe
                                .run(origin, "worktree", "list", "--porcelain", "-z")
                                .contains(id) &&
                            read(id) == task
                    )
                        Files.delete(file)
                }
                .exceptionOrNull()
                ?.let { failure.addSuppressed(it) }
            throw failure
        }
        val admin = identity(task)
        check(head(dir) == base) { mismatch }
        Files.writeString(admin.resolve("yuphy-task"), id, CREATE_NEW)
        return task
    }

    private fun identity(task: WorkTask): Path {
        check(read(task.id) == task && task.origin.toRealPath() == task.origin) { mismatch }
        val (common, primary) = layout(task.origin)
        check(common.toString() == task.common) { mismatch }
        val dir = task.dir
        val link = dir.resolve(".git")
        check(Files.isRegularFile(link, NOFOLLOW_LINKS)) { interrupted }
        check(dir.toRealPath() == dir) { mismatch }
        val (linked, admin) = layout(dir)
        check(linked == common && branch(dir) == task.branch) { mismatch }
        check(admin.parent == common.resolve("worktrees") && admin != primary) { mismatch }
        check(
            admin.resolve(Files.readString(admin.resolve("gitdir")).trimEnd()).toRealPath() == link
        ) {
            mismatch
        }
        return admin
    }

    fun verify(task: WorkTask) {
        val marker = identity(task).resolve("yuphy-task")
        check(Files.isRegularFile(marker, NOFOLLOW_LINKS) && Files.readString(marker) == task.id) {
            interrupted
        }
        check(run(task.dir, "merge-base", task.base, "HEAD") == task.base) {
            tr("The task base changed", "Основа задачи изменилась")
        }
        checkIdle(marker.parent)
    }

    internal fun clean(dir: Path, ignored: Boolean = false) {
        val status =
            run(
                dir,
                "-c",
                "core.fsmonitor=false",
                "status",
                "--porcelain=v1",
                "-z",
                "--untracked-files=all",
                "--ignore-submodules=none",
                if (ignored) "--ignored=matching" else "--ignored=no",
            )
        check(
            status.isEmpty() &&
                run(dir, "ls-files", "-v", "-z").split('\u0000').none {
                    it.isNotEmpty() && it[0] != 'H'
                }
        ) {
            tr(
                "Check uncommitted or hidden files in ",
                "Проверьте незакоммиченные или скрытые файлы в ",
            ) + dir
        }
    }

    /** An open editor, terminal or agent can still write. Only remove a closed project. */
    fun remove(task: WorkTask, confirmed: Boolean) {
        check(confirmed) { tr("Confirm removal first", "Подтвердите удаление") }
        app.projects.whileClosed(task.dir) { removeClosed(task) }
    }

    internal fun removeClosed(task: WorkTask) {
        verify(task)
        clean(task.dir, ignored = true)
        run(task.origin, "worktree", "remove", "--", task.path)
        try {
            Files.delete(receipt(task.id))
        } catch (failure: java.io.IOException) {
            throw IllegalStateException(
                tr(
                    "Folder removed. Check the remaining task record in task-links.",
                    "Папка удалена. Проверьте оставшуюся запись в task-links.",
                ),
                failure,
            )
        }
    }
}
