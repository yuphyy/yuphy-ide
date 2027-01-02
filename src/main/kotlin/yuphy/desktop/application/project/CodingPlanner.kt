// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.time.Instant
import java.util.UUID
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.chat.TaskProvider
import yuphy.desktop.application.editor.SearchPaths
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.engine.api.Access
import yuphy.engine.api.CapabilityPolicy
import yuphy.engine.common.Cancel
import yuphy.engine.git.Git
import yuphy.engine.llm.*
import yuphy.engine.material.SourceRef

internal data class CodeRequest(
    val version: Revision,
    val criterion: String,
    val scope: CodeScope,
    val choice: CodingChoice,
    val recipients: Recipients,
    val access: Access,
    val options: Automation,
    val agent: ProfileFile?,
    val stamp: String?,
    val learning: RepairLearning? = null,
)

internal class CodingPreview(
    val receipt: SpecStore.Bookmark,
    val previous: SpecStore.Bookmark?,
    val criterion: Criterion,
    val scope: CodeScope,
    val recipient: String,
    val profile: ProviderProfile,
    val route: CodingRoute,
    val budget: CodingBudget,
    val context: CodeContext,
    val materials: List<Resource>,
    val gap: String?,
    val credentials: Long,
    val revisions: String,
    val comparison: Comparison? = null,
) {
    val ready
        get() = gap == null
}

/** One immutable, cancellable local inspection. No transport, command executor or write tools. */
internal class CodingPlanner(
    private val app: AppServices,
    private val cancel: Cancel,
    private val request: CodeRequest,
    private val progress: Map<String, TaskProgress>,
) {
    private val version = request.version
    private val task = version.task
    private val settings = app.settings.value
    private val credentials = app.providerKeys.revision
    private val trees = TaskTrees(app, cancel)
    private val policy = CapabilityPolicy.current(app, app.projects.describe(task.dir))
    private val worker = version.outline.worker.ifEmpty { request.recipients.worker }
    private val team = version.outline.team.ifEmpty { request.recipients.team }
    private val agent = request.agent?.profile
    private val data = version.outline.resources.filter { it.audience.includes(false) }
    private val privacy = SpecPrivacy(app)
    private val store = SpecStore(app, task.origin)

    private fun checkState(head: String) {
        cancel.check()
        check(
            task.environment == "local" &&
                policy.mode() == CapabilityPolicy.Mode.TASK &&
                policy == CapabilityPolicy.current(app, app.projects.describe(task.dir)) &&
                policy.decide(request.access, CapabilityPolicy.Effect.READ_PROJECT) ==
                    CapabilityPolicy.Decision.ALLOW
        ) {
            tr("Select a trusted local task.", "Выберите доверенную локальную задачу.")
        }
        check(team == "alone") {
            tr("Choose a single worker in Skills.", "Выберите одного исполнителя в навыках.")
        }
        check(credentials == app.providerKeys.revision && settings == app.settings.value) {
            assignmentChanged
        }
        check(request.scope.valid && request.options.valid) { changedSpec }
        val catalog = TaskCatalog(app)
        catalog.requireFinished(task)
        val saved = catalog.history(task).chats.singleOrNull()
        if (saved != null)
            check(
                !saved.archived &&
                    (Access.of(saved.access) ?: settings.config().access()) == request.access
            ) {
                assignmentChanged
            }
        val plan = DevelopmentChecks(app, trees).prerequisites(task, progress)
        check(plan?.assignmentStamp == request.stamp) { assignmentChanged }
        TaskProvider(app)
            .verifyRoot(
                task.dir,
                task.id,
                worker,
                team,
                version,
                head,
                request.stamp,
                PlanGuard(app),
                trees,
            )
        request.agent?.let { bound ->
            val current = AgentProfiles(app, task.origin).load(bound.key, cancel)
            check(current == bound) {
                tr(
                    "Profile changed. Compare the versions and confirm again.",
                    "Профиль изменился. Сравните версии и подтвердите заново.",
                )
            }
            check(current.profile.role != "review") {
                tr("A reviewer cannot be the worker.", "Ревьюер не может быть исполнителем.")
            }
            for (id in current.profile.skills) {
                check(
                    data.singleOrNull { it.skill && it.name == id } != null &&
                        id !in version.outline.disabled
                ) {
                    tr(
                        "Approve the required worker skill in the specification.",
                        "Утвердите нужный навык исполнителя в ТЗ.",
                    ) + " · " + id
                }
            }
        }
        cancel.check()
    }

    fun preview(): CodingPreview {
        cancel.check()
        check(task.environment == "local" && task == trees.read(task.id)) { changedSpec }
        trees.verify(task)
        val head = trees.head(task.dir)
        checkState(head)
        val criterion =
            checkNotNull(
                version.outline.spec.criteria.singleOrNull { it.id == request.criterion }
            ) {
                changedSpec
            }
        val selected =
            checkNotNull(
                settings.reviewersForTrial().singleOrNull {
                    it.team == null && it.connection.id + "/" + it.model == worker
                }
            ) {
                assignmentChanged
            }
        val effort =
            request.recipients.workerLevel?.takeIf { it.recipient == worker }?.level.orEmpty()
        val connection = selected.connection
        check(connection.ready && selected.accepts(effort) && privacy.safe(selected.workerLabel)) {
            assignmentChanged
        }
        val config = settings.config(connection.copy(model = selected.model))
        val endpoint =
            EndpointFactory.create(
                config,
                "",
                selected.model,
                EndpointFactory.reasoning(config, selected.model, effort, config.effort()),
            )
        RequestBudget.verifyOptions(endpoint)
        val profile = declaredProfile(config, endpoint, request.choice.tools, connection.codex)
        check(!profile.identity().delegated()) {
            tr(
                "Select a specific model for a versioned plan.",
                "Выберите конкретную модель для фиксации версии плана.",
            )
        }
        if (agent != null) {
            check(agent.model == "default" || agent.model == endpoint.model()) {
                tr(
                    "Choose the model requested by the profile.",
                    "Выберите модель, указанную в профиле.",
                )
            }
            if (agent.temperature != null)
                check(
                    !connection.codex &&
                        endpoint.extraParams().get("temperature")?.let {
                            it.isJsonPrimitive &&
                                it.asJsonPrimitive.isNumber &&
                                it.asDouble == agent.temperature
                        } == true
                ) {
                    tr(
                        "Confirm the same temperature in the connection or remove this field.",
                        "Подтвердите ту же температуру в подключении или уберите это поле.",
                    )
                }
        }
        val learning = request.learning
        val operation = if (request.choice.tools) "tools" else "line"
        val comparison =
            learning
                ?.key(
                    app.projects.describe(task.origin).key(),
                    profile.identity(),
                    request.agent?.version,
                    operation,
                    if (request.choice.tools) "tools/1" else "markers/1",
                )
                ?.let { learning.read(it) }
        val route =
            request.choice.decide(
                profile,
                agent,
                policy,
                request.access,
                data.any { !it.skill },
                config.maxSteps(),
                comparison?.limited == true,
            )
        val brief =
            version.brief(false) +
                "\n" +
                agent?.body.orEmpty() +
                "\n" +
                criterion.id +
                "\n" +
                request.scope
        check(privacy.safe(brief) && privacy.safe(request.scope.toString())) { changedSpec }
        val acl =
            fingerprint(
                listOf(
                    request.access,
                    policy,
                    profile.identity(),
                    version.key,
                    task.id,
                    head,
                    data,
                    request.choice,
                )
            )
        val inputs = listOfNotNull(request.agent?.reference(acl))
        val staffing =
            settings.staffing(
                Recipients(
                    worker = worker,
                    team = team,
                    workerLevel = request.recipients.workerLevel,
                ),
                inputs,
            )
        check(staffing.current(settings, inputs)) { assignmentChanged }
        val owner =
            SourceRef.Owner(
                app.projects.describe(task.origin).key(),
                task.id,
                "work",
                connection.id,
            )
        val files = SearchPaths(task.dir, app.dataDir(), Git(app), cancel)
        val context =
            CodeSearch(task.dir, owner, cancel, privacy::safe).find(files.files(), request.scope)
        val budget = CodingBudget.calculate(profile, request.options, brief, route, context)
        val gap =
            when {
                request.choice.diagram ->
                    tr(
                        "The approved text cannot confirm a diagram. Provide an approved description first.",
                        "Утверждённый текст не подтверждает схему. Сначала добавьте утверждённое описание.",
                    )
                context.truncated ->
                    tr(
                        "Some required input is hidden or incomplete. Narrow the range.",
                        "Обязательные данные скрыты или неполны. Сузьте диапазон.",
                    )
                context.target == null ->
                    tr(
                        "Specify the exact file and signature or select lines. Text matches alone are inconclusive.",
                        "Уточните файл и сигнатуру или выберите строки. Совпадений текста недостаточно.",
                    )
                route.control == Control.RESTRICTED && request.scope.first == 0 ->
                    tr("Select the exact line range.", "Выберите точный диапазон строк.")
                else -> null
            }
        checkState(head)
        context.verify(cancel)
        val digest =
            fingerprint(
                listOf(
                    acl,
                    staffing.identity,
                    request.stamp,
                    request.scope,
                    request.criterion,
                    request.options,
                    budget.included.map { it.address to it.version },
                    route.limit,
                )
            )
        val receipt =
            SpecStore.Bookmark(
                UUID.randomUUID().toString(),
                version.key,
                head,
                digest,
                Instant.now().toString(),
            )
        return CodingPreview(
            receipt,
            store.bookmark(task),
            criterion,
            request.scope,
            selected.workerLabel,
            profile,
            route,
            budget,
            context,
            data,
            gap,
            credentials,
            fingerprint(settings),
            comparison,
        )
    }

    /** A separate user action. Rebuild against fresh Git, material and policy observations. */
    fun bookmark(original: CodingPreview) {
        val current = preview()
        check(
            original.ready && current.ready && current.receipt.digest == original.receipt.digest
        ) {
            changedSpec
        }
        cancel.check()
        store.mark(version, original.receipt)
    }
}
