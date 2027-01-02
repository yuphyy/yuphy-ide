// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.git.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.desktop.domain.spec.*
import yuphy.engine.api.Access
import yuphy.engine.common.Cancel

internal data class FlowContext(
    val access: Map<String, String> = emptyMap(),
    val progress: Map<String, TaskProgress> = emptyMap(),
    val pulls: List<PullRequest> = emptyList(),
    val snapshot: PullSnapshot? = null,
)

internal data class FlowTask(
    val row: TaskRow,
    val matrix: Matrix,
    val book: RunBook,
    val plan: TaskPlan?,
    val access: Access,
    val identity: String,
) {
    val version
        get() = matrix.revision

    val task
        get() = row.task

    val pin
        get() = FlowPin(task.id, version.key, matrix.head, identity)

    val options
        get() = book.options ?: Automation()

    fun findCriterion(step: FlowStep) =
        version.outline.spec.criteria.singleOrNull { it.id == step.criterion }

    fun criterion(step: FlowStep) = checkNotNull(findCriterion(step)) { changedSpec }
}

internal data class FlowReading(
    val phase: FlowPhase,
    val proof: String = "",
    val exit: Int? = null,
) {
    val reason
        get() =
            when (phase) {
                FlowPhase.COMPLETED -> FlowReason.RESULT
                FlowPhase.FAILED -> FlowReason.REJECTED
                FlowPhase.BLOCKED -> FlowReason.CHANGED
                else -> FlowReason.UNCONFIRMED
            }
}

internal val noFlowProof
    get() = FlowReading(FlowPhase.WAITING)

internal fun FlowTask.readRemote(step: FlowStep, context: FlowContext): FlowReading {
    val link = row.pulls.singleOrNull { it.revision.number == step.pull } ?: return noFlowProof
    val result = context.pulls.firstOrNull(link::matches) ?: return noFlowProof
    val signal =
        row.remoteSignals(listOf(result), context.snapshot, false).singleOrNull {
            it.number == step.pull && it.verified
        } ?: return noFlowProof
    if (result.revision.head != matrix.head || result.revision != link.revision) return noFlowProof
    val status =
        when {
            step.kind == StepKind.PULL ->
                when (signal.state) {
                    PullState.MERGED -> FlowPhase.COMPLETED
                    PullState.CLOSED -> FlowPhase.FAILED
                    else -> FlowPhase.WAITING
                }
            signal.ci == CheckState.PASSED && result.checksComplete -> FlowPhase.COMPLETED
            signal.ci in listOf(CheckState.FAILED, CheckState.CANCELLED) -> FlowPhase.FAILED
            else -> FlowPhase.WAITING
        }
    val identity =
        if (step.kind == StepKind.PULL) listOf(result.revision, signal.state)
        else listOf(result.revision, signal.ci, result.checks, result.rollup, result.checksComplete)
    return FlowReading(status, fingerprint(identity))
}

internal class FlowChecks(
    private val app: AppServices,
    owner: Path,
    val context: FlowContext,
    private val cancel: Cancel = Cancel(),
) {
    val origin = owner.toRealPath()
    private val trees = TaskTrees(app, cancel, localOnly = true)
    private val checks = SpecificationChecks(app, trees)
    private val store = SpecStore(app, origin)
    private val integration by lazy { TrialIntegration(app, origin, cancel) }
    val candidate by lazy {
        integration
            .latest()
            ?.takeIf { it.state == TrialState.READY }
            ?.also { integration.verifyCandidate(it) }
    }

    fun load(steps: List<FlowStep>): Map<String, FlowTask> {
        val ids = steps.flatMap { it.tasks }.toSet()
        val tasks = TaskCatalog(app).rows(trees, origin, ids)
        val data = DependencyStore(app, origin).read()
        check(app.gitEnabled(app.projects.describe(origin)) && tasks.size == ids.size) {
            changedSpec
        }
        return tasks.associate { row ->
            val task = row.task
            val id = task.id
            check(
                task.origin == origin &&
                    task.environment == "local" &&
                    row.problem == null &&
                    task.id !in data.archived &&
                    row.saved?.archived != true
            ) {
                changedSpec
            }
            val matrix =
                checkNotNull(checks.matrix(task)) {
                    tr("Approve the specification first.", "Сначала утвердите ТЗ.") +
                        " " +
                        task.title
                }
            val book = store.runs(task).takeIf { it.options != null } ?: store.runs(null)
            val access =
                Access.of(context.access[id] ?: row.saved?.access.orEmpty())
                    ?: app.settings.value.config().access()
            val plan = data.plans[id]
            val stamp =
                fingerprint(
                    listOf(
                        task,
                        matrix.revision.key,
                        access.id(),
                        plan?.assignmentStamp,
                        data.forTask(id),
                        steps
                            .filter { it.task == id && it.kind.remote }
                            .map { step ->
                                row.pulls.singleOrNull { it.revision.number == step.pull }?.revision
                            },
                    )
                )
            id to FlowTask(row, matrix, book, plan, access, stamp)
        }
    }

    fun validate(step: FlowStep, item: FlowTask) {
        if (step.kind.effect) {
            DevelopmentChecks(app, trees).prerequisites(item.task, context.progress)
            check(!item.matrix.dirty) {
                tr(
                    "Commit or set aside changes first.",
                    "Сначала сохраните изменения в коммите или отложите их.",
                )
            }
        }
        if (step.kind.remote)
            check(item.row.pulls.singleOrNull { it.revision.number == step.pull } != null) {
                tr(
                    "Link this exact PR in Pull Requests first.",
                    "Сначала привяжите этот PR в разделе Pull Requests.",
                )
            }
        if (!step.kind.criterion) return
        val c = item.criterion(step)
        if (step.kind == StepKind.REVIEW)
            check(c.method in listOf(Method.REVIEW, Method.COMBINED)) { changedSpec }
        if (step.kind == StepKind.COMMAND) {
            check(
                !c.integration &&
                    c.method in listOf(Method.TEST, Method.COMBINED) &&
                    c.command.isNotBlank() &&
                    CheckInput(listOf(c.command), 120).valid &&
                    SpecPrivacy(app).safe(c.command) &&
                    app.checkAccess() &&
                    item.access.mayRun() &&
                    app.checkAccess(item.row.saved?.access.orEmpty())
            ) {
                FlowReason.ACCESS.label()
            }
        }
    }

    fun command(item: FlowTask, step: FlowStep): FlowReading {
        check(step.kind == StepKind.COMMAND)
        validate(step, item)
        val c = item.criterion(step)
        val result = checks.test(item.matrix, c, c.command, item.access.id(), true)
        val now = checks.matrix(item.task)
        if (now == null || now.dirty || now.stamp != item.matrix.stamp)
            return FlowReading(FlowPhase.UNKNOWN)
        val observed = assessment(step, now)
        if (result.exitCode == null || observed.exit != result.exitCode)
            return FlowReading(FlowPhase.UNKNOWN)
        return observed
    }

    private fun assessment(step: FlowStep, matrix: Matrix): FlowReading {
        val row = matrix.rows.single { it.criterion.id == step.criterion }
        val proof =
            when (step.kind) {
                StepKind.REVIEW -> row.review
                StepKind.COMMAND -> row.test
                else -> null
            }
        val status = if (step.kind == StepKind.CRITERION) row.status else proof?.status
        val result =
            when (status) {
                Status.PASS -> FlowPhase.COMPLETED
                Status.FAIL -> FlowPhase.FAILED
                else -> FlowPhase.WAITING
            }
        return FlowReading(
            result,
            fingerprint(listOf(step.task, matrix.stamp, step.criterion, proof ?: row)),
            if (step.kind == StepKind.COMMAND)
                proof?.detail?.substringAfterLast(" · ")?.toIntOrNull()
            else null,
        )
    }

    fun read(step: FlowStep, inputs: Map<String, FlowTask>): FlowReading {
        val item = inputs.getValue(step.task)
        if (step.kind == StepKind.AGENT) {
            val result = item.row.session ?: return noFlowProof
            return FlowReading(FlowPhase.COMPLETED, fingerprint(result))
        }
        if (step.tasks.any { inputs.getValue(it).matrix.dirty }) return noFlowProof
        if (step.kind.criterion && item.findCriterion(step) == null)
            return FlowReading(FlowPhase.BLOCKED)
        if (step.kind.remote) return item.readRemote(step, context)
        if (step.kind == StepKind.INTEGRATION) {
            val run = candidate ?: return noFlowProof
            val gate = run.checks ?: return noFlowProof
            if (
                run.plan.sources.map { it.id } != step.tasks ||
                    run.plan.sources.any { source ->
                        val selected = inputs.getValue(source.id)
                        selected.matrix.head != source.head ||
                            run.plan.specifications?.get(source.id) != selected.version.key
                    }
            )
                return noFlowProof
            val outcome =
                when {
                    gate.passed -> FlowPhase.COMPLETED
                    gate.commands.any { it.state == TrialCheckState.EXITED && !it.passed } ->
                        FlowPhase.FAILED
                    else -> FlowPhase.WAITING
                }
            return FlowReading(
                outcome,
                fingerprint(
                    listOf(
                        run.plan,
                        run.candidate,
                        run.id,
                        gate.id,
                        gate.seconds,
                        gate.commands.map { it.command to it.exitCode },
                    )
                ),
            )
        }
        if (step.kind == StepKind.DECISION)
            return FlowReading(FlowPhase.COMPLETED, fingerprint(item.pin))
        val matrix =
            if (item.criterion(step).integration) {
                val run = candidate ?: return noFlowProof
                if (run.checks?.passed != true || run.plan.sources.none { it.id == step.task })
                    return noFlowProof
                checks.matrix(item.task, run) ?: return noFlowProof
            } else item.matrix
        return assessment(step, matrix)
    }
}
