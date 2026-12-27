// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.port.PullProblem
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.engine.common.Cancel

/** Per-project cache. GitHub data is only fetched while this tab is visible. */
internal class PullCenter(private val scope: ProjectScope) {
    private val api = scope.services.pulls
    val drafts = ProposalDrafts()
    var remotes = listOf<PullRemote>()
        private set

    var remote: PullRemote? = null
        private set

    var rows = listOf<PullRequest>()
        private set

    var next: String? = null
        private set

    var selected: PullDetails? = null
        private set

    var snapshot: PullSnapshot? = null
        private set

    var files: List<PullFile>? = null
        private set

    var publication: Publication? = null
        private set

    var problem: String? = null
        private set

    var task: WorkTask? = null
    private var operation: Cancel? = null
    val busy
        get() = operation != null

    val available
        get() = !busy && problem == null && scope.gitEnabled

    private var writing = false

    private fun <T> run(
        write: Boolean = false,
        work: (PullWorkspace, Cancel) -> T,
        done: (T) -> Unit,
    ) {
        if (busy || !scope.gitEnabled) return
        val cancel = Cancel()
        operation = cancel
        writing = write
        scope.changed()
        scope.execute {
            try {
                val value = work(PullWorkspace(scope.services, scope.base, cancel), cancel)
                scope.ui {
                    if (operation === cancel) {
                        operation = null
                        problem = null
                        done(value)
                        scope.changed()
                    }
                }
            } catch (e: Exception) {
                val message =
                    if (e is PullProblem) e.message
                    else
                        tr(
                            "Check Git, the task folder and GitHub connection. Refresh before retrying.",
                            "Проверьте Git, папку задачи и связь с GitHub. Перед повтором обновите данные.",
                        )
                scope.ui {
                    if (operation === cancel) {
                        operation = null
                        problem = message
                        scope.changed()
                    }
                }
            }
        }
    }

    fun stop() {
        if (operation == null) return
        operation?.cancel()
        operation = null
        problem =
            if (writing)
                tr(
                    "Result unknown. Refresh GitHub before retrying.",
                    "Результат неизвестен. Перед повтором обновите GitHub.",
                )
            else tr("Refresh stopped.", "Обновление остановлено.")
        scope.changed()
    }

    fun reload(preferred: PullRemote? = remote, number: Int? = selected?.pull?.revision?.number) {
        if (busy) return
        val job = task
        val oldRemote = remote
        run(
            work = { w, c ->
                val found = w.remotes()
                if (found.isEmpty())
                    throw PullProblem(
                        tr(
                            "Add a GitHub.com SSH or HTTPS remote. Other hosts can use the browser from Git.",
                            "Добавьте адрес GitHub.com по SSH или HTTPS. Для других серверов откройте браузер из Git.",
                        )
                    )
                val chosen =
                    if (preferred == null) found.singleOrNull()
                    else preferred.takeIf { it in found }
                val page = chosen?.let { api.page(it.repo, null, c) }
                val all = page?.requests.orEmpty()
                val snapshot = w.snapshot(all)
                val match =
                    job?.let { j ->
                        snapshot.links.lastOrNull {
                            it.belongsTo(j) && it.revision.repo == chosen?.repo
                        }
                    }
                val pick =
                    number?.takeIf { chosen == oldRemote }
                        ?: match?.revision?.number
                        ?: all.firstOrNull()?.revision?.number
                val detail =
                    if (chosen != null && pick != null) api.details(chosen.repo, pick, c) else null
                val actual = listOfNotNull(detail?.pull) + all
                val links = w.links.update(actual)
                val combined =
                    (all.map { if (it.revision.number == pick) detail!!.pull else it } +
                            listOfNotNull(detail?.pull))
                        .distinctBy { it.revision.id }
                PullLoad(found, chosen, combined, page?.next, detail, snapshot.copy(links = links))
            }
        ) { load ->
            remotes = load.remotes
            remote = load.remote
            rows = load.rows
            next = load.next
            if (selected?.pull?.revision != load.detail?.pull?.revision) files = null
            selected = load.detail
            snapshot = load.snapshot
        }
    }

    fun more() {
        val server = remote ?: return
        val cursor = next ?: return
        val previous = rows
        run(
            work = { w, c ->
                w.requireRemote(server)
                val page = api.page(server.repo, cursor, c)
                val all = (previous + page.requests).distinctBy { it.revision.id }
                Triple(all, page.next, w.snapshot(all))
            }
        ) {
            rows = it.first
            next = it.second
            snapshot = it.third
        }
    }

    fun select(number: Int) {
        val server = remote ?: return
        run(
            work = { w, c ->
                w.requireRemote(server)
                val detail = api.details(server.repo, number, c)
                detail to w.links.update(listOf(detail.pull))
            }
        ) { (detail, links) ->
            if (selected?.pull?.revision != detail.pull.revision) files = null
            selected = detail
            rows = (listOf(detail.pull) + rows).distinctBy { it.revision.id }
            snapshot = snapshot?.copy(links = links)
        }
    }

    private fun <T> act(write: Boolean = true, action: PullActions.() -> T, done: (T) -> Unit) {
        val server = remote ?: return
        if (!available) return
        run(
            write,
            { w, c ->
                w.requireRemote(server)
                PullActions(w, api, c).action()
            },
            done,
        )
    }

    fun diff(p: PullRequest) = act(false, { files(p) }) { files = it }

    fun link(item: PullJob, p: PullRequest) = act(false, { link(item, p) }) { reload() }

    fun merge(p: PullRequest, method: MergeMethod) =
        act(action = { merge(p, method, true) }) { reload() }

    fun comment(p: PullRequest, note: PullNote, posted: () -> Unit) =
        act(action = { comment(p, note, true) }) {
            posted()
            reload()
        }

    fun prepare(job: WorkTask, source: PullRemote) {
        val server = remote ?: return
        act(false, { prepare(job, source, server) }) { publication = it }
    }

    fun dismiss() {
        publication = null
        scope.changed()
    }

    fun push(plan: Publication) =
        act(action = { push(plan, true) }) { prepare(plan.item.job, plan.source) }

    fun publish(plan: Publication, draft: PullDraft) =
        act(action = { publish(plan, draft, true) }) { number ->
            publication = null
            reload(number = number)
        }
}

private data class PullLoad(
    val remotes: List<PullRemote>,
    val remote: PullRemote?,
    val rows: List<PullRequest>,
    val next: String?,
    val detail: PullDetails?,
    val snapshot: PullSnapshot,
)
