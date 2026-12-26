// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.git.*
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel

internal data class TrialTarget(val branch: String, val head: String)

internal data class TrialSource(
    val id: String,
    val branch: String,
    val base: String,
    val head: String,
    val reply: ReplyStamp,
)

internal data class TrialPlan(
    val repository: String,
    val common: String,
    val target: TrialTarget,
    val sources: List<TrialSource>,
    val gitVersion: String,
    val method: String = "merge-tree --write-tree / commit-tree",
)

internal data class TrialStep(val commit: String, val tree: String)

internal enum class TrialState {
    BUILDING,
    READY,
    CONFLICT,
    INTERRUPTED,
    FAILED,
    STALE,
}

internal data class TrialResult(
    val id: String,
    val plan: TrialPlan,
    val created: String,
    val state: TrialState,
    val steps: List<TrialStep> = emptyList(),
    val paths: List<String> = emptyList(),
    val folder: String? = null,
) {
    val gitCode
        get() =
            when (state) {
                TrialState.READY -> 0
                TrialState.CONFLICT -> 1
                else -> null
            }

    val candidate
        get() =
            steps.lastOrNull()?.takeIf {
                state == TrialState.READY && steps.size == plan.sources.size
            }
}

internal fun WorkTask.trialSource(decision: TaskDecision) =
    TrialSource(id, branch, base, decision.commit, decision.reply)

internal class TrialIntegration(
    private val app: AppServices,
    owner: Path,
    private val token: Cancel = Cancel(),
) {
    private val origin = owner.toRealPath()
    private val git = TaskTrees(app, token, localOnly = true)
    private val review = TaskReview(git)
    private val storage = TrialStorage(app, origin)
    private val stale
        get() =
            tr(
                "The target, a task or its decision changed. Refresh and review again.",
                "Цель, задача или решение изменились. Обновите список и проверьте заново.",
            )

    fun targets(): List<TrialTarget> {
        git.repository(origin)
        return git.run(
                origin,
                "for-each-ref",
                "--format=%(refname:strip=2)%00%(objectname)",
                "refs/heads/",
            )
            .lineSequence()
            .filter { it.isNotEmpty() }
            .map { TrialTarget(it.substringBefore('\u0000'), it.substringAfter('\u0000')) }
            .toList()
    }

    private fun version(): String {
        val version = git.run(origin, "--version")
        val match = Regex("""git version (\d+)\.(\d+)""").find(version)
        check(
            match != null &&
                (match.groupValues[1].toInt() > 2 ||
                    match.groupValues[1] == "2" && match.groupValues[2].toInt() >= 38)
        ) {
            tr(
                "Trial integration needs Git 2.38 or later.",
                "Для проверки совместимости нужен Git 2.38 или новее.",
            ) + " " + version
        }
        return version
    }

    private fun verify(plan: TrialPlan) {
        check(
            plan.repository == origin.toString() &&
                plan.common == git.repository(origin).toString() &&
                plan.target in targets()
        ) {
            stale
        }
        git.idle(origin)
        val sources = plan.sources
        require(
            sources.size >= 2 &&
                sources.distinctBy { it.id }.size == sources.size &&
                sources.none { it.branch == plan.target.branch }
        ) {
            tr(
                "Choose two or more different tasks outside the target branch.",
                "Выберите минимум две разные задачи вне целевой ветки.",
            )
        }
        val data = DependencyStore(app, origin).read()
        val pending = ArrayDeque(sources.map { it.id })
        val checked = mutableSetOf<String>()
        val progress = mutableMapOf<String, TaskProgress>()
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!checked.add(id)) continue
            val task = git.read(id)
            check(task.origin == origin && task.common == plan.common) { stale }
            val decision = checkNotNull(data.decisions[id]) { stale }
            val item = sources.find { it.id == id }
            check(decision.accepted && (item == null || item == task.trialSource(decision))) {
                stale
            }
            git.verify(task)
            git.clean(task.dir)
            check(git.head(task.dir) == decision.commit) { stale }
            val chat = TaskCatalog(app).history(task).chats.singleOrNull()
            progress[id] = taskProgress(chat, false, false)
            data.forTask(id).forEach { pending.add(it.predecessor) }
        }
        val report = data.evaluate(progress, checked.associateWith { true })
        check(checked.all { report.outcome(it) == TaskOutcome.ACCEPTED }) { stale }
        objects(plan)
    }

    private fun objects(plan: TrialPlan) {
        val target = plan.target.head
        for (sha in (plan.sources.map { it.head } + target).distinct()) {
            check(
                sha.matches(Regex("[0-9a-f]{40}([0-9a-f]{24})?")) &&
                    git.run(origin, "cat-file", "-t", sha) == "commit"
            ) {
                stale
            }
        }
        for (base in plan.sources.map { it.base }.distinct()) check(
            git.run(origin, "merge-base", target, base) == base
        ) {
            tr("The target lacks a task base.", "В целевой ветке нет основы одной из задач.")
        }
    }

    fun build(target: TrialTarget, sources: List<TrialSource>): TrialResult =
        storage.exclusive {
            val plan =
                TrialPlan(
                    origin.toString(),
                    git.repository(origin).toString(),
                    target,
                    sources.toList(),
                    version(),
                )
            verify(plan)
            val previous = storage.read()
            check(previous?.folder == null) {
                tr("Remove the previous candidate first.", "Сначала удалите предыдущий кандидат.")
            }
            val trial =
                TrialResult(
                    UUID.randomUUID().toString(),
                    plan,
                    Instant.now().toString(),
                    TrialState.BUILDING,
                )
            storage.save(trial)
            try {
                val result = combine(trial)
                verify(plan)
                token.check()
                if (result.state == TrialState.CONFLICT) storage.save(result)
                else storage.checkout(result, token) { verify(plan) }
            } catch (failure: Exception) {
                storage.failed(trial, token.isCancelled)
                throw failure
            }
        }

    private fun combine(trial: TrialResult): TrialResult {
        val plan = trial.plan
        val steps = mutableListOf<TrialStep>()
        var head = plan.target.head
        for (source in plan.sources) {
            val merged =
                review.mergeObjects(
                    origin,
                    head,
                    source.head,
                    "Trial " + trial.id + " / " + source.id,
                )
            if (merged.commit == null)
                return trial.copy(
                    state = TrialState.CONFLICT,
                    steps = steps,
                    paths = merged.conflicts,
                )
            head = merged.commit
            steps.add(TrialStep(head, merged.tree))
        }
        return trial.copy(steps = steps, paths = review.compare(origin, plan.target.head, head))
    }

    fun latest(): TrialResult? =
        storage.exclusive {
            val previous = storage.read() ?: return@exclusive null
            when (previous.state) {
                TrialState.BUILDING -> previous.copy(state = TrialState.INTERRUPTED)
                TrialState.READY,
                TrialState.CONFLICT ->
                    try {
                        verify(previous.plan)
                        if (previous.state == TrialState.READY) storage.checkTree(previous)
                        previous
                    } catch (problem: Exception) {
                        token.check()
                        previous.copy(state = TrialState.STALE)
                    }
                else -> previous
            }
        }

    fun discard(trial: TrialResult, confirmed: Boolean) =
        storage.exclusive {
            check(confirmed) { tr("Confirm removal first.", "Подтвердите удаление.") }
            token.check()
            storage.discard(trial)
        }
}
