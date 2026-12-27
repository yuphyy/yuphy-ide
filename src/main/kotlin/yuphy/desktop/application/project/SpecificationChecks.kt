// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.time.Instant
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.git.TaskReview
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*

internal data class Matrix(
    val revision: Revision,
    val head: String,
    val stamp: String,
    val rows: List<Assessment>,
    val run: TrialResult? = null,
    val dirty: Boolean = false,
) {
    val blocker
        get() =
            rows
                .filter { it.blocks && (run != null || !it.criterion.integration) }
                .map { it.criterion.id }

    val progress
        get() = rows.count { it.status == Status.PASS }.toString() + " / " + rows.size

    fun proof(id: String, kind: String, status: Status, text: String, source: String = ""): Proof {
        check(rows.any { it.criterion.id == id } && text.isNotBlank() && text.length <= 2400) {
            changedSpec
        }
        return Proof(
            revision.task.id,
            id,
            stamp,
            kind,
            status,
            text,
            Instant.now().toString(),
            source,
        )
    }
}

internal class SpecificationChecks(private val app: AppServices, private val trees: TaskTrees) {
    fun matrix(task: WorkTask, run: TrialResult? = null): Matrix? {
        val store = SpecStore(app, task.origin)
        val version = store.current(task) ?: return null
        val book = store.read(task)
        val view = TaskReview(trees).inspect(task)
        val head = view.source
        val spec = version.outline.spec
        val stamp =
            if (run == null) version.stamp(head)
            else {
                check(
                    run.plan.specifications?.get(task.id) == version.key &&
                        run.plan.sources.any { it.id == task.id && it.head == head } &&
                        run.state == TrialState.READY
                ) {
                    changedSpec
                }
                version.stamp(head) +
                    "@" +
                    fingerprint(
                        listOf(
                            run.plan,
                            run.candidate,
                            run.id,
                            run.checks?.id,
                            run.checks?.commands?.map { it.command },
                        )
                    )
            }
        val rows =
            spec.criteria.map { c ->
                val scope = if (c.integration) stamp else version.stamp(head)
                val history = book.proofs.toMutableList()
                if (c.integration && run != null && c.command.isNotBlank()) {
                    val command = run.checks?.commands?.singleOrNull { it.command == c.command }
                    if (command != null)
                        history.add(
                            Proof(
                                task.id,
                                c.id,
                                stamp,
                                "test",
                                command.status(),
                                command.summary(),
                                run.checks.started,
                                run.checks.id,
                            )
                        )
                }
                assess(c, history, scope, view.dirty || (c.integration && run == null))
            }
        return Matrix(version, head, stamp, rows, run, view.dirty)
    }

    private fun verify(m: Matrix) {
        val task = m.revision.task
        if (m.run != null) TrialIntegration(app, task.origin, trees.cancel).verifyCandidate(m.run)
        val current = matrix(task, m.run)
        check(!m.dirty && current?.stamp == m.stamp && current.rows == m.rows) { changedSpec }
        trees.clean(task.dir)
        trees.cancel.check()
    }

    fun record(m: Matrix, items: List<Proof>) {
        verify(m)
        val version = m.revision
        check(
            items.all { item ->
                item.stamp == m.stamp &&
                    m.rows.any {
                        it.criterion.id == item.criterion &&
                            it.criterion.integration == (m.run != null)
                    }
            }
        ) {
            changedSpec
        }
        SpecStore(app, version.task.origin).record(version, items)
    }

    fun manual(m: Matrix, c: Criterion, pass: Boolean, reason: String) {
        check(c in m.revision.outline.spec.criteria) { changedSpec }
        check(!pass || c.method == Method.MANUAL || c.method == Method.COMBINED) { changedSpec }
        record(m, listOf(m.proof(c.id, "human", if (pass) Status.PASS else Status.FAIL, reason)))
    }

    fun test(
        m: Matrix,
        c: Criterion,
        command: String,
        access: String,
        confirmed: Boolean,
    ): CommandCheck {
        val task = m.revision.task
        check(
            confirmed &&
                m.run == null &&
                c.method in listOf(Method.COMBINED, Method.TEST) &&
                !c.integration &&
                c in m.revision.outline.spec.criteria &&
                command.isNotBlank() &&
                (c.command.isBlank() || command == c.command) &&
                !command.contains('\n') &&
                !command.contains('\r') &&
                CheckInput(listOf(command), 120).valid &&
                SpecPrivacy(app).safe(command)
        ) {
            changedSpec
        }
        verify(m)
        check(
            app.gitEnabled(app.projects.describe(task.origin)) &&
                app.checkAccess() &&
                app.checkAccess(access) &&
                app.checkAccess(
                    TaskCatalog(app).history(task).chats.singleOrNull()?.access.orEmpty()
                )
        ) {
            tr(
                "Command access is required in the project and task.",
                "Для проекта и задачи нужно разрешение на команды.",
            )
        }
        val store = SpecStore(app, task.origin)
        store.record(m.revision, listOf(m.proof(c.id, "test", Status.UNKNOWN, command)))
        val result =
            TrialChecks(app, task.origin, trees.cancel)
                .execute(CommandCheck(command), task.dir, 120)
        val current = TaskReview(TaskTrees(app, localOnly = true)).inspect(task)
        val valid = current.source == m.head && !current.dirty && !trees.cancel.isCancelled
        store.record(
            m.revision,
            listOf(
                m.proof(
                    c.id,
                    "test",
                    if (valid) result.status() else Status.UNKNOWN,
                    result.summary(),
                )
            ),
        )
        return result
    }
}

internal fun CommandCheck.status() =
    when {
        passed -> Status.PASS
        state == TrialCheckState.EXITED && exitCode != null -> Status.FAIL
        state == TrialCheckState.RUNNING -> Status.RUNNING
        else -> Status.UNKNOWN
    }

internal fun CommandCheck.summary() = command + " · " + (exitCode?.toString() ?: state.name)

internal fun TrialIntegration.matrices(run: TrialResult): List<Matrix> {
    if (run.plan.specifications.isNullOrEmpty()) return emptyList()
    return run.plan.sources.mapNotNull { source ->
        SpecificationChecks(app, git).matrix(git.read(source.id), run)
    }
}

internal fun TrialIntegration.requireCriteria(run: TrialResult) {
    val blocked = matrices(run).filter { it.blocker.isNotEmpty() }
    check(blocked.isEmpty()) {
        tr("Unconfirmed criteria", "Не подтверждены критерии") +
            " · " +
            blocked.joinToString { it.revision.task.title + " " + it.blocker.joinToString() }
    }
}
