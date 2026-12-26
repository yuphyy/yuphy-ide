// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import yuphy.desktop.application.git.*
import yuphy.desktop.application.port.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy

internal data class Publication(
    val item: PullJob,
    val source: PullRemote,
    val target: PullRemote,
    val view: TaskDiff,
    val published: String?,
    val commits: List<String>,
    val existing: Int?,
) {
    val pushed
        get() = published == view.source

    fun draft() =
        PullDraft(
            target.repo,
            view.targetBranch,
            source.repo,
            view.task.branch,
            view.source,
            Secrecy.mask(view.task.title),
            tr("Files changed", "Изменено файлов") +
                " · " +
                view.paths.size +
                if (item.exits.isEmpty()) ""
                else
                    "\n\n" +
                        tr(
                            "Task command history (exit codes)",
                            "История команд задачи (коды завершения)",
                        ) +
                        "\n" +
                        item.exits.joinToString("\n") { "- $it" },
            true,
        )
}

internal class PullActions(
    private val work: PullWorkspace,
    private val api: PullRequests,
    private val cancel: Cancel,
) {
    private val git = work.trees
    private val stale
        get() =
            tr(
                "The task, PR or branch changed. Refresh and review again.",
                "Задача, PR или ветка изменились. Обновите и проверьте ещё раз.",
            )

    private fun ensure(ok: Boolean, message: String = stale) {
        if (!ok) throw PullProblem(message)
    }

    private fun confirm(confirmed: Boolean) {
        cancel.check()
        ensure(confirmed, tr("Confirm this action first.", "Сначала подтвердите действие."))
    }

    private fun publicText(text: String) {
        ensure(
            text.isNotBlank() &&
                Secrecy.mask(text) == text &&
                text.lineSequence().none(Secrecy::hasSecret),
            tr("Check for empty text or secrets.", "Проверьте текст на пустые поля и секреты."),
        )
    }

    fun prepare(job: WorkTask, source: PullRemote, target: PullRemote): Publication {
        work.requireRemote(target)
        ensure(source in work.remotes(job.dir) && source in work.remotes())
        val item =
            work.jobs().singleOrNull { it.job == job && it.available } ?: throw PullProblem(stale)
        val view = work.review.inspect(job)
        ensure(
            !view.dirty &&
                !view.integrated &&
                view.paths.isNotEmpty() &&
                view.source != job.base &&
                (job.branch != view.targetBranch || source.repo != target.repo),
            tr(
                "Commit your task changes and check the destination branch.",
                "Сделайте коммит в задаче и проверьте целевую ветку.",
            ),
        )
        publicText(job.branch)
        publicText(view.targetBranch)
        ensure(
            api.branch(target.repo, view.targetBranch, cancel) == view.target &&
                git.run(job.dir, "merge-base", view.source, view.target) == job.base,
            tr(
                "The target or merge base differs. Sync the project first.",
                "Целевая ветка или основа отличается. Сначала синхронизируйте проект.",
            ),
        )
        val there = api.branch(source.repo, job.branch, cancel)
        git.clean(job.dir)
        ensure(there == null || git.run(job.dir, "merge-base", there, view.source) == there)
        val range = "${there?:job.base}..${view.source}"
        val commits =
            git.run(job.dir, "log", "--format=%h %s", range, "--")
                .lines()
                .filter(String::isNotBlank)
        val names =
            git.run(
                    job.dir,
                    "log",
                    "-m",
                    "--format=",
                    "--name-only",
                    "--no-renames",
                    "-z",
                    range,
                    "--",
                )
                .split('\u0000')
        // Include intermediate commits, even if a later commit deletes the file again.
        val patch =
            git.run(
                job.dir,
                "log",
                "-m",
                "--no-renames",
                "--no-ext-diff",
                "--no-textconv",
                "--format=%B",
                "-p",
                range,
                "--",
            )
        ensure(
            patch.lineSequence().none { Secrecy.hasSecret(it.removePrefix("+")) } &&
                names.none { Secrecy.isSecretFile(it.trimStart()) } &&
                view.paths.none(Secrecy::isSecretFile) &&
                commits.none { Secrecy.mask(it) != it },
            tr(
                "Check sensitive files and commit messages.",
                "Проверьте секретные файлы и сообщения коммитов.",
            ),
        )
        val plan = Publication(item, source, target, view, there, commits, null)
        return plan.copy(existing = api.existing(plan.draft(), cancel))
    }

    fun push(plan: Publication, confirmed: Boolean) {
        confirm(confirmed)
        val task = plan.view.task
        ensure(
            plan.source.writable && !plan.pushed && prepare(task, plan.source, plan.target) == plan
        )
        work.requireRemote(plan.source)
        ensure(plan.source in work.remotes(task.dir))
        val remote = plan.source.name
        git.run(
            task.dir,
            "-c",
            "remote.$remote.mirror=false",
            "push",
            "--no-follow-tags",
            "--recurse-submodules=no",
            remote,
            "${plan.view.source}:refs/heads/${task.branch}",
        )
        ensure(api.branch(plan.source.repo, task.branch, cancel) == plan.view.source)
    }

    fun publish(plan: Publication, draft: PullDraft, confirmed: Boolean): Int {
        confirm(confirmed)
        publicText(draft.title)
        if (draft.body.isNotEmpty()) publicText(draft.body)
        ensure(
            plan.pushed &&
                draft ==
                    plan.draft().copy(title = draft.title, body = draft.body, draft = draft.draft)
        )
        val current = prepare(plan.view.task, plan.source, plan.target)
        ensure(current.copy(existing = plan.existing) == plan)
        val number =
            current.existing
                ?: try {
                    api.create(draft, cancel)
                } catch (e: Exception) {
                    // The server may have accepted the request before the connection was lost.
                    cancel.check()
                    api.existing(draft, cancel) ?: throw e
                }
        val pull = api.details(draft.repo, number, cancel).pull
        ensure(
            pull.revision.run {
                branch == draft.branch &&
                    head == draft.head &&
                    source == draft.source &&
                    target == draft.target &&
                    base == plan.view.target
            }
        )
        link(plan.item, pull)
        return number
    }

    fun link(item: PullJob, pull: PullRequest) {
        fresh(pull)
        work.verifyLink(item, pull)
        work.links.update(listOf(pull), listOf(item.link(pull)))
    }

    private fun fresh(p: PullRequest): PullRequest {
        val current = api.details(p.revision.repo, p.revision.number, cancel).pull
        ensure(current.revision == p.revision && current.state == p.state)
        return current
    }

    fun files(p: PullRequest): List<PullFile> {
        val result = api.files(p.revision, cancel)
        fresh(p)
        return result
    }

    fun comment(p: PullRequest, note: PullNote, confirmed: Boolean) {
        confirm(confirmed)
        publicText(note.text)
        ensure(
            note.path.isBlank() && note.line == 0 ||
                note.line > 0 &&
                    files(p).any {
                        it.path == note.path && it.lines().any { row -> row.first == note.line }
                    }
        )
        fresh(p)
        api.comment(p.revision, note, cancel)
    }

    fun merge(p: PullRequest, method: MergeMethod, confirmed: Boolean) {
        confirm(confirmed)
        val current = fresh(p)
        ensure(
            current.blocker == null &&
                p.blocker == null &&
                method in current.methods &&
                method in p.methods &&
                current.updated == p.updated &&
                current.review == p.review
        )
        api.merge(current.revision, method, cancel)
        val result = api.details(p.revision.repo, p.revision.number, cancel).pull
        ensure(result.revision.id == p.revision.id && result.state == PullState.MERGED)
        work.links.update(listOf(result))
    }
}
