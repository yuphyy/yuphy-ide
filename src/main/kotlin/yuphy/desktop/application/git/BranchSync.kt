// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.BranchQuestion
import yuphy.desktop.domain.git.GitSource
import yuphy.engine.git.Git

/** Exchanges commits with the git servers of the project. */
class BranchSync(
    private val branches: Branches,
    private val scope: ProjectScope,
    private val busy: () -> String?,
) {
    private val commands = branches.commands

    /**
     * Takes work from another computer into the branch [name] here. A branch with commits of its
     * own is not overwritten: the work then gets a branch beside it. When the project is on this
     * very branch, its files move forward at once.
     */
    fun bring(name: String, prepare: () -> GitSource, got: (String) -> Unit) {
        val open = branches.current?.name == name
        branches.act(tr("Taking the work…", "Забираю работу…"), open) { c ->
            val source = prepare()
            c.check()
            fun once(to: String?) =
                commands.server(
                    c,
                    BranchCommands.NETWORK,
                    *source.config.toTypedArray(),
                    "fetch",
                    "--no-tags",
                    source.from,
                    source.ref + if (to == null) "" else ":refs/heads/$to",
                )
            // a packed file holds only the new commits: the old ones may not be here yet
            fun fetch(to: String?) =
                once(to).let { o ->
                    if (
                        !o.ok() &&
                            "prerequisite" in o.text() &&
                            commands.server(c, BranchCommands.NETWORK, "fetch", "--all").ok()
                    )
                        once(to)
                    else o
                }
            fun failed(o: Git.Out) =
                BranchOutcome(
                    problem =
                        if ("remote ref" in o.text())
                            tr(
                                "The git server has no branch $name yet. Ask the agent in this chat to commit and push it.",
                                "На сервере git ветки $name ещё нет. Попросите агента в этом чате сделать коммит и отправить её.",
                            )
                        else GitMessages.explain(o.text())
                )
            if (open) {
                val out = fetch(null)
                if (!out.ok()) return@act failed(out)
                val new = commands.git("rev-parse", "FETCH_HEAD").text().trim()
                val said =
                    if (commands.git("merge-base", "--is-ancestor", "HEAD", new).ok())
                        commands.join(new, "merge", "--ff-only")
                    else commands.join(new, "merge", "--no-edit")
                if (said.problem != null) return@act said
                scope.ui { got(name) }
                return@act BranchOutcome(
                    done = tr("The branch $name is fresh.", "Ветка $name обновлена."),
                    moved = true,
                )
            }
            var to = name
            var out = fetch(to)
            var n = 2
            while (!out.ok() && n < 20 && commands.hasLocal(to) && "rejected" in out.text()) {
                to = "$name-${n++}"
                out = fetch(to)
            }
            if (!out.ok()) return@act failed(out)
            scope.ui { got(to) }
            BranchOutcome(done = tr("The work is in the branch $to.", "Работа в ветке $to."))
        }
    }

    fun fetch() =
        branches.act(tr("Asking the server…", "Спрашиваю сервер…"), false) { c ->
            val out = commands.server(c, BranchCommands.NETWORK, "fetch", "--all")
            if (out.ok()) BranchOutcome(done = tr("The list is fresh.", "Список свежий."))
            else BranchOutcome(problem = GitMessages.explain(out.text()))
        }

    /** Takes new commits of the current branch from its server. */
    fun update() {
        val b = branches.current ?: return
        if (b.upstream.isEmpty() || b.gone) {
            return branches.refuse(
                if (b.gone)
                    tr(
                        "The server has no such branch any more.",
                        "На сервере этой ветки больше нет.",
                    )
                else
                    tr(
                        "This branch is not on the server yet: push it first.",
                        "Этой ветки на сервере ещё нет: сначала отправьте её.",
                    )
            )
        }
        branches.act(tr("Updating ${b.name}…", "Обновляю ${b.name}…"), true) { c ->
            val server = commands.git("config", "--get", "branch.${b.name}.remote").text().trim()
            if (server.isNotEmpty() && server != ".") {
                val out = commands.server(c, BranchCommands.NETWORK, "fetch", server)
                if (!out.ok()) return@act BranchOutcome(problem = GitMessages.explain(out.text()))
            }
            // an agent may have begun to work while the server was thinking
            busy()?.let {
                return@act BranchOutcome(problem = it)
            }
            val (ahead, behind) =
                commands.distance("HEAD", b.upstream)
                    ?: return@act BranchOutcome(
                        problem =
                            tr(
                                "The server has no such branch any more.",
                                "На сервере этой ветки больше нет.",
                            )
                    )
            when {
                behind == 0 ->
                    BranchOutcome(done = tr("Nothing new on the server.", "На сервере нового нет."))
                ahead == 0 -> commands.join(b.upstream, "merge", "--ff-only")
                else ->
                    when (rebases(b.name)) {
                        true -> commands.join(b.upstream, "rebase")
                        false -> commands.join(b.upstream, "merge", "--no-edit")
                        null ->
                            BranchOutcome(
                                question = BranchQuestion.Diverged(b.upstream, ahead, behind)
                            )
                    }
            }
        }
    }

    /** What the user has told git to do when both sides have commits; null when nothing is told. */
    private fun rebases(branch: String): Boolean? {
        for (key in listOf("branch.$branch.rebase", "pull.rebase")) {
            val v = commands.git("config", "--get", key)
            if (v.ok()) return v.text().trim().lowercase() !in setOf("false", "no", "off", "0")
        }
        return null
    }

    fun diverged(a: BranchQuestion.Diverged, rebase: Boolean) =
        branches.act(tr("Joining the commits…", "Соединяю коммиты…"), true) {
            if (rebase) commands.join(a.upstream, "rebase")
            else commands.join(a.upstream, "merge", "--no-edit")
        }

    /**
     * Shows what will go to the server. The branch always goes under its own name: a branch that
     * was made from origin/main may follow it, and its commits must not land there.
     */
    fun push() {
        val b = branches.current ?: return
        branches.act(tr("Looking at the commits…", "Смотрю коммиты…"), false) {
            val servers = commands.git("remote").text().lines().filter(String::isNotBlank)
            val follows = commands.git("config", "--get", "branch.${b.name}.remote").text().trim()
            val chosen = commands.git("config", "--get", "remote.pushDefault").text().trim()
            val server =
                listOf(chosen, follows, "origin").firstOrNull { it in servers }
                    ?: servers.singleOrNull()
                    ?: return@act BranchOutcome(
                        problem =
                            if (servers.isEmpty())
                                tr(
                                    "This repository has no server: add one with git remote add origin <address>.",
                                    "У репозитория нет сервера: добавьте его командой git remote add origin <адрес>.",
                                )
                            else
                                tr(
                                    "There are several servers. Choose one: git config remote.pushDefault <name>.",
                                    "Серверов несколько. Выберите один: git config remote.pushDefault <имя>.",
                                )
                    )
            val there = commands.has("refs/remotes/$server/${b.name}")
            val range =
                if (there) arrayOf("$server/${b.name}..HEAD")
                else arrayOf("HEAD", "--not", "--remotes=$server")
            val total = commands.git("rev-list", "--count", *range).text().trim().toIntOrNull() ?: 0
            if (total == 0 && there)
                return@act BranchOutcome(
                    done = tr("The server has everything already.", "На сервере уже всё есть.")
                )
            val names =
                commands.git("log", "-${BranchQuestion.SHOWN}", "--format=%s", *range).let {
                    if (it.ok()) it.text().lines().filter(String::isNotBlank) else emptyList()
                }
            BranchOutcome(question = BranchQuestion.Push(server, b.name, names, total, !there))
        }
    }

    fun push(a: BranchQuestion.Push) =
        branches.act(tr("Pushing to ${a.server}…", "Отправляю в ${a.server}…"), false) { c ->
            // a hook of the project may run its tests here
            val out =
                commands.server(
                    c,
                    6 * BranchCommands.NETWORK,
                    "push",
                    "--set-upstream",
                    a.server,
                    "refs/heads/${a.branch}:refs/heads/${a.branch}",
                )
            if (out.ok())
                return@act BranchOutcome(
                    done = tr("Pushed: ", "Отправлено: ") + "${a.server}/${a.branch}"
                )
            // the server refuses when it has commits that are not here
            val fresh = !a.fresh || "fetch first" in out.text()
            if (
                fresh &&
                    commands.server(c, BranchCommands.NETWORK, "fetch", a.server).ok() &&
                    (commands.distance("HEAD", "${a.server}/${a.branch}")?.second ?: 0) > 0
            ) {
                if (
                    commands.git("config", "--get", "branch.${a.branch}.merge").text().trim() !=
                        "refs/heads/${a.branch}"
                )
                    commands.git("branch", "--set-upstream-to=${a.server}/${a.branch}", a.branch)
                return@act BranchOutcome(
                    problem =
                        tr(
                            "The server has newer commits of this branch. Update it, then push again.",
                            "На сервере есть новые коммиты этой ветки. Обновите её и отправьте ещё раз.",
                        ),
                    outdated = true,
                )
            }
            BranchOutcome(problem = GitMessages.explain(out.text()))
        }
}
