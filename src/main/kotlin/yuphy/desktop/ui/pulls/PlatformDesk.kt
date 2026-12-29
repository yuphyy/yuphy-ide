// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.pulls

import androidx.compose.runtime.*
import java.nio.file.Path
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.port.PullProblem
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.engine.common.Cancel

internal class PlatformDesk(val view: PullView) {
    var missingRepository by mutableStateOf(false)
        private set

    private val scope = view.workspace.scope
    private val drafts = view.center.drafts
    var state by mutableStateOf<PlatformSnapshot?>(null)
    var editing by mutableStateOf(false)
    var task by mutableStateOf(view.center.task)
    var proposal by mutableStateOf<ProposalBranch?>(null)
    var previous by mutableStateOf<ProposalDrafts.Text?>(null)
        private set

    var observed by mutableStateOf<PublicationFacts?>(null)
    var findings by mutableStateOf<Pair<LocalPull, PublicationFacts>?>(null)
    var issue by mutableStateOf("")
    var info by mutableStateOf("")
    var transfer by mutableStateOf<Transfer?>(null)
    var title by mutableStateOf("")
    var body by mutableStateOf("")
    private var operation by mutableStateOf<Cancel?>(null)
    val busy
        get() = operation != null

    fun idle(dir: Path) = view.app.projects.none { it.base == dir && it.inUse }

    private fun forgetChecks() {
        observed = null
        findings = null
        transfer = null
    }

    fun <T> work(run: (PlatformRepository) -> T, done: (T) -> Unit) {
        if (busy || !scope.gitEnabled) return
        val token = Cancel()
        val snapshot = state
        val plan = proposal
        operation = token
        issue = ""
        missingRepository = false
        info = ""
        scope.execute {
            val repo = runCatching { PlatformRepository(scope.services, scope.base, token) }
            val result = repo.mapCatching(run)
            val outdated =
                result.isFailure &&
                    plan != null &&
                    snapshot != null &&
                    !token.isCancelled &&
                    scope.gitEnabled &&
                    repo.mapCatching { it.prepare(snapshot, plan.task) }.getOrNull() != plan
            scope.ui {
                if (operation === token) {
                    operation = null
                    if (scope.gitEnabled)
                        result.fold(done) {
                            forgetChecks()
                            if (outdated) detach()
                            missingRepository =
                                it is yuphy.desktop.application.git.MissingRepository
                            issue =
                                when (it) {
                                    is yuphy.desktop.application.git.MissingRepository ->
                                        it.message ?: platformChanged
                                    is PullProblem -> it.message ?: platformChanged
                                    is IllegalArgumentException -> unsafeLink
                                    else ->
                                        tr(
                                            "Check Git, the selected branch, pending changes and permissions.",
                                            "Проверьте Git, выбранную ветку, несохранённые изменения и права.",
                                        )
                                }
                        }
                }
            }
        }
    }

    fun stop() {
        operation?.cancel() ?: return
        operation = null
        forgetChecks()
        issue =
            tr(
                "Stopped. Verify the result in Git before retrying.",
                "Остановлено. Перед повтором проверьте результат в Git.",
            )
    }

    val edited
        get() = proposal?.let { title != it.title || body != it.description } == true

    fun edit(title: String = this.title, body: String = this.body) {
        val plan = proposal ?: return
        this.title = title
        this.body = body
        drafts.keep(if (edited) ProposalDrafts.Text(plan, title, body) else null)
    }

    private fun detach() {
        proposal = null
        previous = state?.let { drafts.select(it, task) }
        title = ""
        body = ""
    }

    fun select(value: WorkTask?) {
        if (busy) return
        forgetChecks()
        view.confirm = null
        view.preview = ""
        task = value
        view.center.task = value
        issue = ""
        info = ""
        detach()
        val snapshot = state ?: return
        val text = previous ?: return
        if (editing || !idle(text.original.dir)) return
        if (value != null && snapshot.jobs.none { it.available && it.job == value }) return
        work({ it.prepare(snapshot, value) }) { fresh ->
            if (fresh == text.original) {
                proposal = fresh
                title = text.title
                body = text.body
                previous = null
            }
        }
    }

    fun reset(next: PlatformSnapshot) {
        val workspace = view.workspace
        if (workspace.commits.tree?.branch != next.current) workspace.refreshGit()
        val selected = if (state == null && task == null) drafts.selected(next) else task
        state = next
        editing = next.server == null || next.profile.target !in next.branches
        select(selected)
    }

    fun registryChanged(next: PlatformSnapshot) {
        val old = state
        if (old != null && next == old.copy(book = old.book.copy(registry = next.book.registry)))
            state = next
        else reset(next)
    }

    fun load() {
        if (state?.servers?.isEmpty() == true) state = null
        work({ it.snapshot() }, ::reset)
    }

    fun fetch(snapshot: PlatformSnapshot) {
        forgetChecks()
        work({ it.fetch(snapshot) }) { received ->
            if (proposal?.base?.let { it != received.local } == true) detach()
            transfer = received
        }
    }

    fun prepare(snapshot: PlatformSnapshot) {
        if (busy || snapshot != state) return
        if (edited || previous != null)
            view.ask(
                tr("Replace your edited PR draft?", "Заменить отредактированный черновик PR?")
            ) {
                rebuild(snapshot)
            }
        else rebuild(snapshot)
    }

    private fun rebuild(snapshot: PlatformSnapshot) {
        val current = task
        detach()
        observed = null
        work({ it.prepare(snapshot, current) }) {
            drafts.keep(null)
            previous = null
            proposal = it
            title = it.title
            body = it.description
        }
    }

    fun inspect(snapshot: PlatformSnapshot) {
        val plan = proposal
        observed = null
        work({ repo ->
            if (plan == null) {
                val server = repo.verify(snapshot)
                val target = repo.remoteHead(server.fetch, snapshot.profile.target)
                requirePlatform(
                    target != null,
                    tr("Target branch missing on the server.", "На сервере нет целевой ветки."),
                )
                null to target
            } else {
                requirePlatform(plan == repo.prepare(snapshot, plan.task))
                val facts = repo.facts(snapshot, plan.source, plan.target, plan.head)
                requirePlatform(plan == repo.prepare(snapshot, plan.task))
                facts to facts.target
            }
        }) { (facts, target) ->
            if (transfer?.incoming != target) transfer = null
            observed = facts
            info = tr("Git responded", "Git ответил") + " · " + snapshot.profile.remote
        }
    }

    fun publish(snapshot: PlatformSnapshot, plan: ProposalBranch) {
        work({ it.previewPush(snapshot, plan) }) { offer ->
            view.ask(
                listOf(
                        tr(
                            "Push these commits? Check all files and history first.",
                            "Отправить эти коммиты? Сначала проверьте файлы и историю.",
                        ),
                        offer.server.push?.address,
                        plan.source,
                        (offer.old ?: tr("New branch", "Новая ветка")) + " → " + plan.head,
                        offer.commits.joinToString("\n"),
                        tr("Outgoing paths", "Пути в отправляемых коммитах"),
                        offer.paths.joinToString("\n"),
                    )
                    .joinToString("\n")
            ) {
                if (!idle(plan.dir)) issue = platformChanged
                else
                    work({ it.push(snapshot, offer, true) }) {
                        forgetChecks()
                        info = tr("Published", "Опубликован") + " · " + plan.head.take(12)
                    }
            }
        }
    }

    fun open(
        snapshot: PlatformSnapshot,
        address: String,
        plan: ProposalBranch? = null,
        form: Boolean = false,
    ) {
        view.ask(
            tr("Open in the system browser?", "Открыть в системном браузере?") + "\n" + address
        ) {
            work({ repo ->
                repo.verify(snapshot)
                if (form) requirePlatform(repo.form(snapshot, checkNotNull(plan)) == address)
                else if (plan != null) requirePlatform(plan == repo.prepare(snapshot, plan.task))
                PlatformLinks(snapshot.profile).trusted(address)
            }) {
                view.browse(it)
                if (form)
                    info =
                        tr(
                            "Submit on the site and link the PR here.",
                            "Создайте PR на сайте и привяжите его здесь.",
                        )
            }
        }
    }
}
