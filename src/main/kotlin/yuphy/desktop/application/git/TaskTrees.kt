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

    internal fun result(dir: Path, vararg args: String): Git.Raw {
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
                    null,
                    cancel,
                    *args,
                )
            } catch (e: java.io.IOException) {
                cancel.check()
                throw e
            }
        return result
    }

    internal fun raw(dir: Path, vararg args: String): Git.Raw {
        val result = result(dir, *args)
        check(result.ok()) {
            tr("Git failed", "Ошибка Git") +
                " (${result.code()}): " +
                Secrecy.mask(result.err().ifEmpty { result.text() }).take(1500)
        }
        return result
    }

    internal fun head(dir: Path) = run(dir, "rev-parse", "--verify", "HEAD")

    internal fun branch(dir: Path) = run(dir, "symbolic-ref", "HEAD").removePrefix("refs/heads/")

    internal fun admin(dir: Path) =
        Path.of(run(dir, "rev-parse", "--absolute-git-dir")).toRealPath()

    internal fun repository(dir: Path): Path {
        check(Path.of(run(dir, "rev-parse", "--show-toplevel")).toRealPath() == dir) { mismatch }
        return Path.of(run(dir, "rev-parse", "--path-format=absolute", "--git-common-dir"))
            .toRealPath()
    }

    internal fun idle(dir: Path) {
        val admin = admin(dir)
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
    ): WorkTask {
        val origin = repository.toRealPath()
        require(title.isNotBlank() && goal.isNotBlank() && ref.isNotBlank()) {
            tr("Enter a title, goal and base", "Укажите название, цель и основу")
        }
        check(!home.startsWith(origin) && !origin.startsWith(root)) { mismatch }
        val common = repository(origin)
        idle(origin)
        val source =
            if (ref == "HEAD" || ref.matches(Regex("[a-fA-F0-9]{7,64}"))) ref
            else {
                run(origin, "check-ref-format", "refs/heads/$ref")
                "refs/heads/$ref"
            }
        val base = run(origin, "rev-parse", "--verify", "--end-of-options", "$source^{commit}")
        val id = UUID.randomUUID().toString()
        val branch = name.trim().ifEmpty { "agent/$id" }
        check(
            !branch.startsWith("-") && run(origin, "check-ref-format", "--branch", branch) == branch
        ) {
            mismatch
        }
        check(run(origin, "for-each-ref", "--format=%(refname)", "refs/heads/$branch").isEmpty()) {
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
        writeAtomically(receipt(id), Gson().toJson(task))
        run(origin, "worktree", "add", "-b", branch, "--", dir.toString(), base)
        val admin = identity(task)
        check(head(dir) == base) { mismatch }
        Files.writeString(admin.resolve("yuphy-task"), id, CREATE_NEW)
        return task
    }

    private fun identity(task: WorkTask): Path {
        check(read(task.id) == task && task.origin.toRealPath() == task.origin) { mismatch }
        val common = repository(task.origin)
        check(common.toString() == task.common) { mismatch }
        val dir = task.dir
        val link = dir.resolve(".git")
        check(Files.isRegularFile(link, NOFOLLOW_LINKS)) { interrupted }
        check(dir.toRealPath() == dir && repository(dir) == common && branch(dir) == task.branch) {
            mismatch
        }
        val admin = admin(dir)
        check(admin.parent == common.resolve("worktrees") && admin != admin(task.origin)) {
            mismatch
        }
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
        idle(task.dir)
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
        app.projects.whileClosed(task.dir) {
            verify(task)
            clean(task.dir, ignored = true)
            run(task.origin, "worktree", "remove", "--", task.path)
            Files.delete(receipt(task.id))
        }
    }
}
