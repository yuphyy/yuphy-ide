// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.util.UUID
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.engine.common.Cancel

/** Only the last run of each checkout owns a temporary tree. Never infer ownership from a name. */
internal class TrialStorage(private val app: AppServices, private val origin: Path) {
    private val file =
        app.dataDir().resolve(app.projects.describe(origin).key()).resolve("trial.json")
    val history = TrialHistory(file.resolveSibling("trial-history.json"), app)
    val reviewFile = file.resolveSibling("trial-review.json")
    private val git = TaskTrees(app, localOnly = true)
    private val root = app.taskRoot
    private val mismatch
        get() =
            tr(
                "Cannot verify the temporary folder. Inspect Git worktrees. Nothing was removed.",
                "Не удалось проверить временную папку. Проверьте рабочие деревья Git. Ничего не удалено.",
            )

    private companion object {
        val active = mutableSetOf<Path>()
    }

    fun <T> exclusive(action: () -> T): T {
        synchronized(active) {
            check(active.add(file)) {
                tr("A trial is already running.", "Проверка совместимости уже выполняется.")
            }
        }
        try {
            return action()
        } finally {
            synchronized(active) { active.remove(file) }
        }
    }

    private fun location(id: String): Path {
        check(UUID.fromString(id).toString() == id) { mismatch }
        return root.resolve("trial-$id")
    }

    fun read(): TrialResult? {
        if (Files.notExists(file, NOFOLLOW_LINKS)) return null
        check(Files.isRegularFile(file, NOFOLLOW_LINKS)) { mismatch }
        return try {
            val r = Gson().fromJson(Files.readString(file), TrialResult::class.java)
            val dir = location(r.id)
            check(
                r.state in TrialState.entries &&
                    r.plan.repository == origin.toString() &&
                    r.plan.sources.size >= 2 &&
                    (r.folder == null || r.folder == dir.toString()) &&
                    r.steps.size <= r.plan.sources.size &&
                    (r.state !in listOf(TrialState.READY, TrialState.ACCEPTED) ||
                        (r.candidate != null && r.folder != null)) &&
                    (r.state != TrialState.RETURNED ||
                        (r.folder != null && r.returnedAt != null)) &&
                    (r.state != TrialState.ACCEPTED ||
                        (r.checks?.passed == true && r.checks.acceptedAt != null)) &&
                    (r.state != TrialState.CONFLICT || r.steps.size < r.plan.sources.size)
            )
            r.checks?.let { report ->
                check(r.folder != null && report.started.isNotBlank() && report.id.isNotBlank())
                check(CheckInput(report.commands.map { it.command }, report.seconds).valid)
                check(
                    report.commands.all {
                        it.state in TrialCheckState.entries && it.output.length <= 3000
                    }
                )
            }
            r
        } catch (e: Exception) {
            throw IllegalStateException(
                tr(
                    "Cannot read trial.json. Check the saved trial.",
                    "Не удалось прочитать trial.json. Проверьте сохранённый результат.",
                ),
                e,
            )
        }
    }

    fun save(result: TrialResult): TrialResult {
        writeAtomically(file, Gson().toJson(result))
        return result
    }

    private fun marker(result: TrialResult): Path {
        val dir = location(result.id)
        val (common, primary) = git.layout(origin)
        check(
            common.toString() == result.plan.common &&
                dir.toString() == result.folder &&
                root.toRealPath() == root &&
                dir.toRealPath() == dir &&
                dir != origin &&
                !dir.startsWith(origin)
        ) {
            mismatch
        }
        val link = dir.resolve(".git")
        check(Files.isRegularFile(link, NOFOLLOW_LINKS)) { mismatch }
        val (linked, admin) = git.layout(dir)
        check(
            linked == common &&
                admin.parent == common.resolve("worktrees") &&
                admin != primary &&
                admin.resolve(Files.readString(admin.resolve("gitdir")).trimEnd()).toRealPath() ==
                    link
        ) {
            mismatch
        }
        val pinned = checkNotNull(result.steps.lastOrNull()) { mismatch }
        check(
            git.result(dir, "symbolic-ref", "-q", "HEAD").code() == 1 &&
                git.run(dir, "rev-parse", "--revs-only", "HEAD", "HEAD^{tree}").lines() ==
                    listOf(pinned.commit, pinned.tree)
        ) {
            mismatch
        }
        return admin.resolve("yuphy-trial")
    }

    fun checkTree(result: TrialResult, allowIgnored: Boolean = false) {
        val marker = marker(result)
        check(
            Files.isRegularFile(marker, NOFOLLOW_LINKS) && Files.readString(marker) == result.id
        ) {
            mismatch
        }
        val dir = location(result.id)
        git.checkIdle(marker.parent)
        git.clean(dir, ignored = !allowIgnored)
    }

    /**
     * Checkout and its ownership marker form a short critical section. A stop is honored
     * immediately afterwards.
     */
    fun checkout(result: TrialResult, token: Cancel, validate: () -> Unit): TrialResult {
        val dir = location(result.id)
        check(
            !root.startsWith(origin) &&
                Files.createDirectories(root).toRealPath() == root &&
                Files.notExists(dir, NOFOLLOW_LINKS)
        ) {
            mismatch
        }
        val pending = save(result.copy(folder = dir.toString()))
        token.check()
        git.run(
            origin,
            "-c",
            "core.hooksPath=/dev/null",
            "-c",
            "submodule.recurse=false",
            "worktree",
            "add",
            "--detach",
            "--",
            dir.toString(),
            pending.steps.last().commit,
        )
        Files.writeString(marker(pending), pending.id, CREATE_NEW)
        token.check()
        checkTree(pending)
        validate()
        token.check()
        return save(pending.copy(state = TrialState.READY))
    }

    private fun remove(current: TrialResult) {
        val dir = location(current.id)
        app.projects.whileClosed(dir) {
            checkTree(current)
            git.run(
                origin,
                "-c",
                "core.hooksPath=/dev/null",
                "worktree",
                "remove",
                "--",
                dir.toString(),
            )
        }
    }

    private fun absent(result: TrialResult): Boolean {
        val dir = location(result.id)
        if (!Files.notExists(dir, NOFOLLOW_LINKS)) return false
        return git.run(origin, "worktree", "list", "--porcelain", "-z").split('\u0000').none {
            it.startsWith("worktree ") && Path.of(it.removePrefix("worktree ")) == dir
        }
    }

    fun failed(trial: TrialResult, cancelled: Boolean) {
        val current = read() ?: return
        check(current.id == trial.id) { mismatch }
        val state = if (cancelled) TrialState.INTERRUPTED else TrialState.FAILED
        val record = save(current.copy(state = state))
        if (current.folder == null) return
        if (!absent(current)) remove(current)
        save(record.copy(folder = null))
    }

    fun discard(trial: TrialResult) {
        val current = checkNotNull(read()) { mismatch }
        check(current.copy(state = trial.state) == trial) { mismatch }
        if (current.folder != null && !absent(current)) checkTree(current)
        history.remember(if (trial.state == TrialState.STALE) trial else current)
        if (current.folder != null && !absent(current)) remove(current)
        Files.delete(file)
    }
}
