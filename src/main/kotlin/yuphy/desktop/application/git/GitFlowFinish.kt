// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.BranchKind
import yuphy.desktop.domain.git.BranchQuestion
import yuphy.desktop.domain.git.BranchingScheme
import yuphy.desktop.domain.git.FinishPlan
import yuphy.desktop.domain.git.ReviewPage
import yuphy.engine.common.Cancel
import yuphy.engine.git.GitStyle

/** Finishes a branch: merges it where it belongs, makes the tag of a version, sends the outcome. */
class GitFlowFinish(
    private val scope: ProjectScope,
    private val branches: Branches,
    private val reader: GitFlowReader,
    private val updates: GitFlowUpdates,
    /** The plan that was begun and not finished. */
    private val begun: () -> FinishPlan?,
) {
    private val commands = branches.commands

    // ----------------------------------------------------------- finishing --

    /** Looks at the branch and asks how to finish it. */
    fun prepare() =
        branches.act(tr("Looking at the branch…", "Смотрю ветку…"), false) { c ->
            val s = reader.scheme()
            val branch = GitStyle.currentBranch(commands.base)
            if (branch.isEmpty() || branch == s.main || branch == s.develop)
                return@act BranchOutcome(
                    problem =
                        tr(
                            "Go to the branch you want to finish.",
                            "Перейдите в ветку, которую хотите завершить.",
                        )
                )
            val k = s.kind(branch) ?: BranchKind.FEATURE
            val note = updates.fetch(c)
            val target =
                reader.ref(s.base(k))
                    ?: return@act BranchOutcome(
                        problem = tr("There is no branch ${s.base(k)}.", "Ветки ${s.base(k)} нет.")
                    )
            val release =
                if (s.full && k == BranchKind.HOTFIX)
                    reader.names().firstOrNull {
                        s.kind(it) == BranchKind.RELEASE && commands.hasLocal(it)
                    }
                else null
            val into =
                when {
                    k == BranchKind.FEATURE || k == BranchKind.BUGFIX -> listOf(s.base(k))
                    // a release that is being prepared must get the correction too, and it will
                    // bring it to the development
                    release != null -> listOf(s.main, release)
                    else -> listOfNotNull(s.main, s.develop.takeIf { s.full })
                }
            val tag =
                if (
                    k == BranchKind.RELEASE ||
                        k == BranchKind.HOTFIX && GitFlowReader.VERSION.matches(s.short(branch))
                )
                    s.tag + s.short(branch)
                else ""
            val commits = commands.distance("HEAD", target)?.first ?: 0
            val done = reader.plan()?.takeIf { it.branch == branch }
            BranchOutcome(
                done = note.trim().ifEmpty { null },
                question =
                    BranchQuestion.Finish(
                        done ?: FinishPlan(k.id, branch, into, tag, branch, true),
                        commits,
                        reader.server() != null,
                    ),
            )
        }

    /** Does the whole plan, or the rest of it. */
    fun carryOut(plan: FinishPlan) =
        branches.act(tr("Finishing ${plan.branch}…", "Завершаю ${plan.branch}…"), true) { c ->
            merge(plan, c)
        }

    fun goOn() = begun()?.let(::carryOut)

    /** The branch stays as it is; what has been merged already stays merged. */
    fun leave() =
        branches.act(tr("Cancelling…", "Отменяю…"), false) {
            reader.forgetPlan()
            BranchOutcome(done = tr("The branch was left as it is.", "Ветка оставлена как есть."))
        }

    /** Why the plan cannot be carried out now, or null. */
    private fun obstacle(p: FinishPlan): String? {
        if (UnfinishedGit.of(commands.gitDir()) != null || commands.conflicts() > 0)
            return tr(
                "First resolve the conflicts and finish the merge.",
                "Сначала разрешите конфликты и завершите слияние.",
            )
        val dirty = commands.lines("--no-optional-locks", "status", "--porcelain=v1", "-uno")
        if (dirty.isNotEmpty())
            return tr(
                "There are uncommitted changes. Commit them first: ",
                "Есть незакоммиченные правки. Сначала закоммитьте их: ",
            ) + dirty.take(5).joinToString(", ") { it.drop(3) }
        if (!commands.hasLocal(p.branch))
            return tr("There is no branch ${p.branch}.", "Ветки ${p.branch} нет.")
        return commands.shelvedOn(p.branch)
    }

    private fun merge(p: FinishPlan, c: Cancel): BranchOutcome {
        obstacle(p)?.let {
            return BranchOutcome(problem = it)
        }
        val s = reader.scheme()
        val note = updates.fetch(c)
        for (t in p.into) updates.bringUpToDate(t)?.let {
            return BranchOutcome(problem = it)
        }
        if (p.tag.isNotEmpty() && commands.has(tagRef(p)) && !inside(p.branch, tagRef(p)))
            return BranchOutcome(
                problem =
                    tr(
                        "There is a tag ${p.tag} already, on other commits. Rename the branch: its version must be new.",
                        "Метка ${p.tag} уже есть, на других коммитах. Переименуйте ветку: версия должна быть новой.",
                    )
            )
        reader.save(p)
        for (t in p.into) mergeInto(t, p, s, c)?.let {
            return it
        }
        return cleanUp(p, note)
    }

    private fun tagRef(p: FinishPlan) = "refs/tags/${p.tag}"

    /** Null when all is well; what is done already is not done again. */
    private fun mergeInto(
        target: String,
        p: FinishPlan,
        s: BranchingScheme,
        c: Cancel,
    ): BranchOutcome? {
        // the development gets the tagged commit, so its history knows the version
        val tagged = target != s.main && p.tag.isNotEmpty() && commands.has(tagRef(p))
        val what = if (tagged) tagRef(p) else "refs/heads/${p.branch}"
        if (!inside(what, "refs/heads/$target")) {
            c.check()
            val go = commands.git("switch", "--no-guess", target)
            if (!go.ok()) return commands.failed(go)
            val out =
                commands.git(
                    "merge",
                    "--no-ff",
                    "-m",
                    "Merge ${if (tagged) "tag '${p.tag}'" else "branch '${p.branch}'"} into $target",
                    what,
                )
            val n = commands.conflicts()
            if (n > 0) return commands.conflicted(n)
            if (!out.ok()) return commands.failed(out)
        }
        if (target != s.main || p.tag.isEmpty() || commands.has(tagRef(p))) return null
        val out =
            commands.git("tag", "-a", p.tag, "-m", p.note.ifBlank { p.tag }, "refs/heads/$target")
        return if (out.ok()) null else commands.failed(out)
    }

    /** Everything is merged: the branch itself is not needed any more. */
    private fun cleanUp(p: FinishPlan, note: String): BranchOutcome {
        if (GitStyle.currentBranch(commands.base) == p.branch)
            commands.git("switch", "--no-guess", p.into.last()).let {
                if (!it.ok()) return commands.failed(it)
            }
        var deleted: Pair<String, String>? = null
        if (p.delete) {
            val at = commands.git("rev-parse", "refs/heads/${p.branch}").text().trim()
            val out = commands.git("branch", "-D", p.branch)
            if (!out.ok()) return commands.failed(out)
            deleted = p.branch to at
        }
        reader.forgetPlan()
        val server = reader.server()
        val gone =
            if (server != null && p.delete && commands.has("refs/remotes/$server/${p.branch}"))
                p.branch
            else ""
        val done =
            tr(
                "Finished: ${p.branch} is in ${p.into.joinToString(tr(" and ", " и "))}",
                "Готово: ${p.branch} теперь в ${p.into.joinToString(" и ")}",
            ) +
                (if (p.tag.isEmpty()) "." else tr(", the tag is ${p.tag}.", ", метка ${p.tag}.")) +
                note
        return BranchOutcome(
            done = done,
            question =
                if (server == null) null else BranchQuestion.Send(server, p.into, p.tag, gone),
            moved = true,
            deleted = deleted,
        )
    }

    /** Everything of [what] is in [where] already. */
    private fun inside(what: String, where: String) =
        commands.git("merge-base", "--is-ancestor", "$what^{commit}", "$where^{commit}").ok()

    // --------------------------------------------------------------- servers --

    /** Sends what a finished branch has changed. */
    fun send(a: BranchQuestion.Send, clean: Boolean) =
        branches.act(tr("Pushing to ${a.server}…", "Отправляю в ${a.server}…"), false) { c ->
            val refs =
                a.branches.map { "refs/heads/$it:refs/heads/$it" } +
                    (if (a.tag.isEmpty()) emptyList()
                    else listOf("refs/tags/${a.tag}:refs/tags/${a.tag}"))
            fun push(vararg how: String) =
                commands.server(
                    c,
                    6 * BranchCommands.NETWORK,
                    "push",
                    *how,
                    a.server,
                    *refs.toTypedArray(),
                )
            // all together or nothing; a very simple server cannot do that
            val out =
                push("--atomic").let { o ->
                    if (!o.ok() && "does not support --atomic" in o.text()) push() else o
                }
            if (!out.ok()) return@act BranchOutcome(problem = GitMessages.explain(out.text()))
            val said =
                tr("Pushed: ", "Отправлено: ") +
                    (a.branches + listOf(a.tag)).filter { it.isNotEmpty() }.joinToString(", ")
            if (!clean || a.gone.isEmpty()) return@act BranchOutcome(done = said)
            val del =
                commands.server(c, BranchCommands.NETWORK, "push", a.server, "--delete", a.gone)
            if (del.ok() || "remote ref does not exist" in del.text())
                BranchOutcome(
                    done =
                        said +
                            tr(
                                ". ${a.gone} was deleted on the server.",
                                ". ${a.gone} удалена на сервере.",
                            )
                )
            else BranchOutcome(done = said, problem = GitMessages.explain(del.text()))
        }

    /** Pushes the branch and opens the page of the server where a review is asked. */
    fun request(p: FinishPlan) =
        branches.act(tr("Pushing ${p.branch}…", "Отправляю ${p.branch}…"), false) { c ->
            val server =
                reader.server()
                    ?: return@act BranchOutcome(
                        problem = tr("This repository has no server.", "У репозитория нет сервера.")
                    )
            val out =
                commands.server(
                    c,
                    6 * BranchCommands.NETWORK,
                    "push",
                    "--set-upstream",
                    server,
                    "refs/heads/${p.branch}:refs/heads/${p.branch}",
                )
            if (!out.ok()) return@act BranchOutcome(problem = GitMessages.explain(out.text()))
            reader.forgetPlan()
            val page = ReviewPage.request(reader.address(), p.branch, p.into.first(), out.text())
            if (page != null) scope.ui { scope.services.system.browse(page)?.let(scope::flash) }
            BranchOutcome(
                done =
                    tr("Pushed: ", "Отправлено: ") +
                        p.branch +
                        if (page != null)
                            tr(
                                ". The page of a new pull request opens in the browser.",
                                ". В браузере откроется страница нового pull request.",
                            )
                        else
                            tr(
                                ". Open a pull request on the page of your server.",
                                ". Откройте pull request на странице вашего сервера.",
                            )
            )
        }
}
