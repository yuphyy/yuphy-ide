// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import yuphy.desktop.application.FolderRules
import yuphy.desktop.application.chat.Conversations
import yuphy.desktop.application.chat.TaskProvider
import yuphy.desktop.application.chat.taskProblem
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Attachment
import yuphy.engine.agent.AnalysisSource
import yuphy.engine.agent.EvidencePlan
import yuphy.engine.agent.OneModel
import yuphy.engine.api.Access
import yuphy.engine.api.CapabilityPolicy
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.file.TaskFiles
import yuphy.engine.llm.*
import yuphy.engine.material.SourceRef
import yuphy.engine.material.TableRead
import yuphy.engine.skill.AnalysisSkill

/** UI snapshots carry neither credentials nor access to the agent's tools. */
internal class AnalysisSession(private val w: Workspace, val choice: AnalysisChoice) {
    private val scope = w.scope
    private val app = w.services
    private val settings = app.settings.value
    private val credentials = app.providerKeys.revision
    private val connection = w.selection.connection
    private val model = w.selection.modelId
    private val selected = w.selection.now
    private val chat = w.chat
    val id = chat?.id ?: Conversations.newId()
    private val access = w.selection.access
    private val config = settings.config(connection.copy(model = model))
    private val policy = CapabilityPolicy.current(app, w.project)
    private val files = w.draft.files.toList()
    private val draft = w.draft.text
    private val owner = SourceRef.Owner(w.project.key(), id, "analysis", connection.id)
    private val revision = chat?.messages?.size
    private val words = Secrecy.mask(draft.trim())
    val requestedSkill =
        words
            .takeIf { it.startsWith("/") }
            ?.drop(1)
            ?.takeWhile { !it.isWhitespace() }
            ?.takeIf { name -> name.all { it.isLetterOrDigit() || it in "_-" } }
            .orEmpty()
    val question =
        if (requestedSkill.isEmpty()) words else words.drop(requestedSkill.length + 1).trimStart()
    val automatic = settings.autoSkills
    @Volatile
    var method: AnalysisSkill? = null
        private set

    @Volatile
    var names: List<String>? = null
        private set

    @Volatile
    var savedNames = listOf<String>()
        private set

    fun methods() {
        if (names != null) return
        scope.execute {
            val result = AnalysisSkill.names(app.skillsDir(), settings.disabledSkills)
            scope.ui {
                if (!cancel.isCancelled) {
                    names = result
                    scope.changed()
                }
            }
        }
    }

    val cancel = Cancel()
    val cli = connection.codex
    val recipient =
        (if (cli) "Codex CLI" else connection.host.substringAfterLast('@').substringBefore('?')) +
            " · " +
            model
    @Volatile
    var savedQuestion = question
        private set

    private var keyRevision: String? = null
    private var accepted = listOf<Attachment>()

    fun current() =
        !cancel.isCancelled &&
            !scope.disposed &&
            w.chat === chat &&
            revision == chat?.messages?.size &&
            w.selection.now == selected &&
            w.selection.access == access &&
            !w.selection.fullOnce &&
            app.providerKeys.revision == credentials &&
            app.settings.value == settings &&
            w.draft.files == files &&
            w.draft.text == draft &&
            w.selection.bb == null &&
            !w.answers.busy &&
            w.answers.queue.isEmpty() &&
            w.editor.tabs.filterIsInstance<Tab.OpenFile>().none { tab ->
                files.any { it.path == tab.file } && tab.draft?.dirty == true
            }

    fun problem(local: Boolean = false): String? {
        if (
            w.selection.bb != null ||
                !local &&
                    (!connection.ready ||
                        selected.model.isNotEmpty() && selected.model != model ||
                        chat?.connection?.let { it.isNotBlank() && it != connection.id } == true)
        )
            return tr(
                "Select a configured model in this chat first.",
                "Сначала выберите настроенную модель в этом чате.",
            )
        if (w.selection.fullOnce)
            return tr(
                "Turn off one-time full access first.",
                "Сначала снимите разовый полный доступ.",
            )
        if (!current())
            return tr(
                "Finish the current request and save any selected edits.",
                "Завершите текущий запрос и сохраните правки выбранных файлов.",
            )
        if (chat != null)
            scope.taskProblem(chat, false)?.let {
                return it
            }
        if (
            policy.decide(Access.READ, CapabilityPolicy.Effect.READ_SELECTED) !=
                CapabilityPolicy.Decision.ALLOW
        )
            return policy.reason()
        if (
            !local &&
                cli &&
                policy.decide(
                    Access.of(access) ?: config.access(),
                    CapabilityPolicy.Effect.PROCESS,
                ) == CapabilityPolicy.Decision.DENY
        )
            return tr(
                "CLI requires permission to run a process. Choose an HTTP model or review access.",
                "CLI требует разрешения на запуск процесса. Выберите HTTP-модель или проверьте доступ.",
            )
        return null
    }

    private fun endpoint(key: String = "") =
        EndpointFactory.create(
            config,
            key,
            model,
            EndpointFactory.reasoning(config, model, selected.effort, config.effort()),
        )

    private fun profile(endpoint: Endpoint): ProviderProfile {
        val profile = ProviderProfile.describe(config, endpoint)
        if (!choice.tools || cli) return profile
        val declared =
            ProviderProfile.Evidence(
                ProviderProfile.Support.YES,
                ProviderProfile.Support.YES,
                ProviderProfile.Source.SETTINGS,
                profile.identity().adapterVersion(),
            )
        return ProviderProfile(
            profile.identity(),
            profile.contextTokens(),
            profile.outputTokens(),
            profile.features() + (ProviderProfile.Feature.TOOLS to declared),
        )
    }

    private fun bound() {
        cancel.check()
        if (scope.taskId != null)
            TaskProvider(app)
                .verify(scope, id, connection.id + "/" + model, "alone", guard = PlanGuard(app))
    }

    private fun allowed(file: Attachment): Boolean {
        if (file.folder || file.stamp == null || !alive()) return false
        val path = file.path
        if (!path.startsWith(scope.base)) return scope.taskId == null
        if (!TaskFiles.safe(scope.base, path)) return false
        if (scope.taskId == null) return FolderRules(scope.base).accept(path)
        return TaskTrees(app, cancel)
            .result(
                scope.base,
                "check-ignore",
                "--no-index",
                "--",
                scope.base.relativize(path).toString(),
            )
            .code() == 1
    }

    fun pagePath(source: AnalysisSource, page: Int): java.nio.file.Path? {
        if (page < 1 || (page != source.visualPage() && page !in source.pages())) return null
        val file = accepted.firstOrNull { source.matches(it.path) } ?: return null
        if (
            !file.path.startsWith(scope.base) ||
                !allowed(file) ||
                CapabilityPolicy.current(app, w.project) != policy
        )
            return null
        bound()
        return file.path.takeIf { source.current(cancel) }
    }

    fun canSave() = alive()

    private fun alive() =
        !scope.disposed &&
            !cancel.isCancelled &&
            app.providerKeys.revision == credentials &&
            settings == app.settings.value

    private fun unchanged(): Boolean {
        if (!alive() || CapabilityPolicy.current(app, w.project) != policy) return false
        return runCatching {
                bound()
                if (!accepted.all(::allowed)) return false
                keyRevision?.let { if (it != ProviderProfile.revision(key())) return false }
                val ok = CompletableFuture<Boolean>()
                scope.ui { ok.complete(current()) }
                ok.get(5, TimeUnit.SECONDS)
            }
            .getOrDefault(false)
    }

    private fun key(): String {
        val selected = app.connection(connection.id, model)
        check(config == selected.config())
        return if (cli) "" else selected.key().get()
    }

    fun keyed(): Endpoint {
        check(unchanged())
        val key = key()
        savedNames = accepted.map { Secrecy.mask(it.shown, key) }
        savedQuestion = Secrecy.mask(question, key)
        keyRevision = ProviderProfile.revision(key)
        return endpoint(key)
    }

    fun local(index: Int): String {
        bound()
        val file = files[index]
        val request = choice.tables.getValue(index).request()
        val result =
            try {
                if (!allowed(file) || file.from != 0 || file.to != 0) throw SourceRef.denied()
                val project = file.path.startsWith(scope.base)
                val pinned =
                    SourceRef.local(
                            if (project) scope.base else file.path.parent,
                            file.path,
                            if (project) SourceRef.Origin.PROJECT else SourceRef.Origin.EXTERNAL,
                            owner,
                            file.stamp,
                            if (project) Long.MAX_VALUE else 50L * 1024 * 1024,
                        )
                        .pin(cancel)
                TableRead.local(pinned, request, ::alive, cancel)
            } catch (e: java.io.IOException) {
                throw LlmException(
                    LlmException.Kind.CONFIG,
                    if (e is java.nio.file.FileSystemException)
                        tr("Check file access.", "Проверьте доступ к файлу.")
                    else Secrecy.mask(e.message.orEmpty()).take(180),
                )
            }
        accepted = listOf(file)
        check(unchanged())
        return result
    }

    fun prepare(report: (List<AnalysisItem>) -> Unit): OneModel {
        val endpoint = endpoint()
        RequestBudget.verifyOptions(endpoint)
        val profile = profile(endpoint)
        val evidence = mutableListOf<AnalysisItem>()
        val fragments = EvidencePlan(choice.format, question, files.size)
        if (question.isBlank())
            throw LlmException(LlmException.Kind.CONFIG, tr("Add a question.", "Добавьте вопрос."))
        val included = mutableListOf<Attachment>()
        bound()
        for ((index, file) in files.withIndex()) {
            cancel.check()
            val name = Secrecy.mask(file.shown)
            val pdf = file.name.endsWith(".pdf", true) && file.from == 0 && file.to == 0
            val office = yuphy.engine.material.OfficeRead.supported(file.name)
            val table = TableRead.supported(file.name)
            val item =
                try {
                    val image =
                        choice.imagePages[index]
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?.let { it.toIntOrNull()?.takeIf { n -> n > 0 } ?: -1 } ?: 0
                    val range = if (pdf) 0 to 0 else choice.range(index, file)
                    when {
                        (office || table) && (file.from != 0 || file.to != 0) ->
                            AnalysisItem(
                                name,
                                error =
                                    tr(
                                        "Editor lines may not match Office coordinates. Attach the file and select a range.",
                                        "Строки редактора могут не совпасть с адресами Office. Прикрепите файл и выберите диапазон.",
                                    ),
                            )
                        range == null ->
                            AnalysisItem(
                                name,
                                error = tr("Check the range.", "Проверьте диапазон."),
                            )
                        !allowed(file) ->
                            AnalysisItem(
                                name,
                                error =
                                    tr(
                                        "File unavailable or excluded.",
                                        "Файл недоступен или исключён.",
                                    ),
                            )
                        else -> {
                            val source =
                                if (table)
                                    AnalysisSource.prepareTable(
                                        scope.base,
                                        file.path,
                                        owner,
                                        profile,
                                        choice.mode,
                                        question,
                                        (choice.tables[index] ?: TableChoice()).request(),
                                        ::alive,
                                        cancel,
                                        file.stamp,
                                        fragments,
                                    )
                                else if (pdf)
                                    AnalysisSource.preparePdf(
                                        scope.base,
                                        file.path,
                                        owner,
                                        profile,
                                        choice.mode,
                                        question,
                                        choice.ranges[index].orEmpty().trim(),
                                        image,
                                        ::alive,
                                        cancel,
                                        file.stamp,
                                        fragments,
                                    )
                                else
                                    AnalysisSource.prepare(
                                        scope.base,
                                        file.path,
                                        owner,
                                        profile,
                                        choice.mode,
                                        question,
                                        range.first,
                                        range.second,
                                        ::alive,
                                        cancel,
                                        file.stamp,
                                        fragments,
                                        image,
                                    )
                            included.add(file)
                            AnalysisItem(name, source)
                        }
                    }
                } catch (e: java.io.IOException) {
                    AnalysisItem(
                        name,
                        error =
                            if (e is java.nio.file.FileSystemException)
                                tr(
                                    "File changed or access denied.",
                                    "Файл изменён или доступ запрещён.",
                                )
                            else Secrecy.mask(e.message.orEmpty()).take(180),
                    )
                }
            evidence.add(item)
            report(evidence.toList())
            if (item.source == null && (office || table || file.name.endsWith(".pdf", true)))
                throw LlmException(LlmException.Kind.CONFIG, item.error)
        }
        accepted = included
        val limit =
            choice.attempts.trim().let {
                if (it.isEmpty()) 0 else it.toIntOrNull()?.takeIf { n -> n > 0 } ?: -1
            }
        val options =
            OneModel.Options(
                choice.mode,
                config.maxSteps(),
                limit,
                choice.tools,
                choice.fallback,
                choice.once,
                choice.strict,
                choice.json,
            )
        val selected = choice.skill ?: requestedSkill
        method =
            AnalysisSkill.choose(
                app.skillsDir(),
                settings.disabledSkills,
                w.project.key(),
                selected,
                choice.skill == null && automatic,
                question,
                included.map { it.path.fileName.toString() },
                null,
            )
        return OneModel(
            profile,
            endpoint,
            evidence.mapNotNull { it.source },
            question,
            options,
            ::unchanged,
            cancel,
            method,
        )
    }
}
