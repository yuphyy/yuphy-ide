// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import yuphy.desktop.application.chat.teamIssue
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.domain.spec.*
import yuphy.engine.llm.*

internal data class FlowDispatch(
    val ticket: FlowTicket,
    val head: String,
    val current: () -> Boolean,
    val complete: (Development?) -> Unit,
)

internal data class FlowPreview(
    val snapshot: FlowSnapshot,
    val assignments: Map<String, Assignment>,
    val labels: Map<String, String>,
    val settings: Settings,
    val keys: Long,
) {
    val graph
        get() = snapshot.graph
}

// The JDK randomizes the iteration order of immutable maps between processes.
internal fun ProviderProfile.workflowIdentity() =
    listOf(
        identity(),
        contextTokens(),
        outputTokens(),
        features().entries.sortedBy { it.key.name }.map { it.key.name to it.value },
    )

private fun Reviewer.capability(settings: Settings, level: String): ProviderProfile {
    val config = settings.config(connection.copy(model = model))
    val endpoint =
        EndpointFactory.create(
            config,
            "",
            model,
            EndpointFactory.reasoning(config, model, level, config.effort()),
        )
    RequestBudget.verifyOptions(endpoint)
    val profile = ProviderProfile.describe(config, endpoint)
    check(!profile.identity().delegated() && profile.supports(ProviderProfile.Feature.TEXT)) {
        tr(
            "Select a specific model with text support.",
            "Выберите конкретную модель с поддержкой текста.",
        )
    }
    return profile
}

internal fun FlowChecks.plan(
    template: Workflow,
    settings: Settings,
    keys: Long,
    starting: Boolean,
): FlowPreview {
    val steps = template.steps
    val data = load(steps)
    val assignments = mutableMapOf<String, Assignment>()
    val labels = mutableMapOf<String, String>()
    val choices = settings.reviewersForTrial()
    val pins =
        data.values.map { item ->
            val id = item.task.id
            val agents = steps.filter { it.kind == StepKind.AGENT && it.task == id }
            if (agents.isEmpty()) return@map item.pin
            check(agents.size == 1) {
                tr("Use one worker step per task.", "Для задачи нужен один шаг разработки.")
            }
            val options = item.options
            val selection = item.book.recipients.forPlan(item.plan)
            val assignment =
                checkNotNull(
                    selection.resolve(item.version.outline, choices, options, item.access)
                ) {
                    assignmentChanged
                }
            val worker =
                choices.first {
                    it.team == null && it.connection.id + "/" + it.model == assignment.worker
                }
            val reviewer =
                choices.singleOrNull { it.key == assignment.reviewer }?.takeIf { options.review }
            val team = assignment.team
            if (team != "alone")
                check(
                    team.startsWith("team-") &&
                        settings.teamIssue(team.removePrefix("team-"), true) == null
                ) {
                    assignmentChanged
                }
            check(!options.review || reviewer != null) { assignmentChanged }
            val profile = worker.capability(settings, assignment.workerEffort)
            val reviewProfile = reviewer?.capability(settings, assignment.reviewerEffort)
            check(
                item.plan
                    ?.staffing
                    ?.permits(
                        settings,
                        item.version.outline,
                        assignment.worker,
                        team,
                        assignment.reviewer,
                        options,
                        false,
                    ) != false
            ) {
                assignmentChanged
            }
            assignments[id] = assignment
            labels[id] =
                listOf(
                        worker.workerLabel,
                        assignment.workerEffort,
                        team,
                        reviewer?.label.orEmpty(),
                        assignment.reviewerEffort.takeIf { options.review }.orEmpty(),
                    )
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
            val identity =
                fingerprint(
                    listOf(
                        item.identity,
                        assignment,
                        options,
                        profile.workflowIdentity(),
                        reviewProfile?.workflowIdentity(),
                        worker.connection,
                        reviewer?.connection,
                        reviewer?.role?.instructions(),
                        if (team == "alone") null
                        else listOf(settings.teams(), settings.connections()),
                    )
                )
            item.pin.copy(identity = identity)
        }
    val graph = template.copy(pins = pins)
    graph.validate()
    if (starting) {
        check(steps.count { it.kind.effect } <= graph.launches) { FlowReason.LIMIT.label() }
        for (step in steps) {
            val item = data.getValue(step.task)
            validate(step, item)
            if (step.kind == StepKind.AGENT && graph.tokens > 0)
                check(item.options.tokens in 1..graph.tokens) {
                    tr(
                        "Set a task token limit within the workflow budget.",
                        "Задайте лимит токенов задачи в пределах бюджета процесса.",
                    )
                }
        }
    }
    val readings = steps.associate { it.id to read(it, data) }
    val trial =
        if (
            steps.any {
                it.kind == StepKind.INTEGRATION ||
                    it.kind.criterion &&
                        data.getValue(it.task).findCriterion(it)?.integration == true
            }
        )
            candidate
        else null
    return FlowPreview(
        FlowSnapshot(graph, data, readings, trial),
        assignments,
        labels,
        settings,
        keys,
    )
}
