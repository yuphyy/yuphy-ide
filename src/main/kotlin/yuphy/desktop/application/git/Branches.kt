// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.Branch
import yuphy.desktop.domain.git.BranchQuestion
import yuphy.desktop.domain.git.ShelvedChanges
import yuphy.engine.common.Cancel
import yuphy.engine.document.FileText
import yuphy.engine.git.GitStyle

/**
 * Branches of the project. The state belongs to the thread of the interface; git works in the
 * background, one command at a time.
 *
 * @param busy says why files of the project must not be changed now, or null
 * @param settled is called when git has done something, @param moved when files of the project have
 *   become different as well
 */
class Branches(
    private val scope: ProjectScope,
    private val busy: () -> String?,
    private val settled: () -> Unit,
    private val moved: () -> Unit,
) {
    val commands = BranchCommands(scope.services, scope.base)
    val sync = BranchSync(this, scope, busy)
    private val base = scope.base
    var list: List<Branch>? = null
        private set

    /** Why the list could not be read. */
    var trouble: String? = null
        private set

    var shelved: ShelvedChanges? = null
        private set

    /** What is being done now, or null. */
    var doing: String? = null
        private set

    var problem: String? = null
        private set

    var done: String? = null
        private set

    var question: BranchQuestion? = null
        private set

    /** A deleted branch and the commit it stood on: it can be brought back. */
    var deleted: Pair<String, String>? = null
        private set

    /** The server has refused the commits because it has newer ones. */
    var outdated = false
        private set

    private var cancel: Cancel? = null
    val current: Branch?
        get() = list?.firstOrNull { it.current }

    // -------------------------------------------------------------- the state --

    fun refresh() =
        scope.background({
            trouble = it
            scope.changed()
        }) {
            val found = commands.reader.branches()
            val kept = commands.reader.shelved()
            scope.ui {
                list = found
                shelved =
                    found
                        .firstOrNull { it.current }
                        ?.let { b ->
                            kept.firstOrNull { BranchReader.isPutAside(it.second, b.name) }?.first
                        }
                scope.changed()
            }
        }

    /** The user looks at something else: old messages are of no use. */
    fun forget() {
        if (doing != null) return
        problem = null
        done = null
        question = null
        outdated = false
        scope.changed()
    }

    /** @param files the work changes files of the project, so nobody else may be changing them */
    fun act(what: String, files: Boolean, work: (Cancel) -> BranchOutcome) {
        if (doing != null) return
        problem = if (files) busy() else null
        done = null
        question = null
        outdated = false
        if (problem != null) return scope.changed()
        val c = Cancel()
        cancel = c
        doing = what
        scope.changed()
        scope.background({ finish(BranchOutcome(problem = it)) }) {
            val said =
                try {
                    work(c)
                } catch (e: Cancel.Cancelled) {
                    BranchOutcome(done = tr("Stopped.", "Остановлено."), moved = files)
                }
            scope.ui { finish(said) }
        }
    }

    private fun finish(s: BranchOutcome) {
        doing = null
        cancel = null
        problem = s.problem
        done = s.done
        question = s.question
        outdated = s.outdated
        if (s.deleted != null) deleted = s.deleted
        if (s.moved) moved() else settled()
        refresh()
        scope.changed()
    }

    fun stop() {
        cancel?.cancel()
    }

    /** Says why something cannot be done. */
    fun refuse(why: String) {
        problem = why
        scope.changed()
    }

    // -------------------------------------------------------------- switching --

    /** Goes to a branch. A branch of a server gets a local one with the same name. */
    fun go(b: Branch) {
        if (b.current) return
        act(tr("Switching to ${b.short}…", "Перехожу в ${b.short}…"), true) {
            commands.switch(b, null)
        }
    }

    /**
     * A new branch from [from] or, when it is null, from where the project is now; uncommitted
     * changes go along.
     */
    fun create(name: String, from: Branch?) =
        act(tr("Creating $name…", "Создаю $name…"), true) {
            val wrong = commands.wrongName(name)
            if (wrong != null) return@act BranchOutcome(problem = wrong)
            if (from != null && !from.current) return@act commands.switch(from, name)
            val out = commands.git("switch", "-c", name)
            if (out.ok())
                BranchOutcome(
                    done = tr("The new branch is ready: ", "Новая ветка готова: ") + name,
                    moved = true,
                )
            else BranchOutcome(problem = GitMessages.explain(out.text()))
        }

    /**
     * Puts the changes aside, goes, and brings them back there when [carry]; otherwise they wait on
     * the branch they belong to.
     */
    fun stuck(a: BranchQuestion.Stuck, carry: Boolean) =
        act(
            tr(
                "Switching to ${a.create ?: a.target.short}…",
                "Перехожу в ${a.create ?: a.target.short}…",
            ),
            true,
        ) {
            val here = GitStyle.currentBranch(base).ifEmpty { "HEAD" }
            val put =
                commands.git("stash", "push", "--include-untracked", "-m", BranchReader.MARK + here)
            if (!put.ok()) return@act commands.failed(put)
            val out = commands.git(*commands.switchCommand(a.target, a.create))
            if (!out.ok()) {
                commands.git("stash", "pop", "--index").let {
                    if (!it.ok()) commands.git("stash", "pop")
                }
                return@act commands.failed(out)
            }
            if (!carry)
                return@act BranchOutcome(
                    done =
                        tr(
                            "Your changes wait on the branch $here: come back to it and return them.",
                            "Правки отложены в ветке $here: вернитесь в неё, чтобы достать их.",
                        ),
                    moved = true,
                )
            if (commands.git("stash", "pop").ok()) return@act commands.arrived(a.target, a.create)
            val n = commands.conflicts()
            // git keeps what it could not put back
            if (n > 0) commands.conflicted(n)
            else
                BranchOutcome(
                    problem =
                        tr(
                            "The changes could not be put back here, so they wait on the branch $here.",
                            "Вернуть правки здесь не вышло, они отложены в ветке $here.",
                        ),
                    moved = true,
                )
        }

    /** Brings back the changes that were put aside on this branch. */
    fun unshelve() {
        val s = shelved ?: return
        act(tr("Returning the changes…", "Возвращаю правки…"), true) {
            // numbers of the entries move when something is added
            val n = commands.reader.shelved().indexOfFirst { it.first.hash == s.hash }
            if (n < 0)
                return@act BranchOutcome(
                    problem = tr("These changes are not there any more.", "Этих правок уже нет.")
                )
            val out = commands.git("stash", "pop", "stash@{$n}")
            val bad = if (out.ok()) 0 else commands.conflicts()
            if (out.ok())
                BranchOutcome(done = tr("The changes are back.", "Правки вернулись."), moved = true)
            else if (bad > 0) commands.conflicted(bad) else commands.failed(out)
        }
    }

    // ---------------------------------------------------- joining and cleaning --

    /** Brings the commits of [b] into the current branch. */
    fun merge(b: Branch) =
        act(tr("Merging ${b.name}…", "Вливаю ${b.name}…"), true) {
            commands.join(b.name, "merge", "--no-edit")
        }

    fun rename(b: Branch, name: String) =
        act(tr("Renaming…", "Переименовываю…"), false) {
            val wrong =
                commands.shelvedOn(b.name)
                    ?: if (name.equals(b.name, true)) null else commands.wrongName(name)
            if (wrong != null) return@act BranchOutcome(problem = wrong)
            val out = commands.git("branch", "-m", b.name, name)
            if (!out.ok()) return@act BranchOutcome(problem = GitMessages.explain(out.text()))
            BranchOutcome(
                done =
                    tr("Renamed: ", "Переименована: ") +
                        name +
                        if (b.upstream.isEmpty() || b.gone) ""
                        else
                            tr(
                                ". The server keeps the old name until you push.",
                                ". На сервере старое имя, пока вы не отправите ветку.",
                            ),
                moved = b.current,
            )
        }

    fun delete(b: Branch) =
        act(tr("Looking at the commits…", "Смотрю коммиты…"), false) {
            commands.shelvedOn(b.name)?.let {
                return@act BranchOutcome(problem = it)
            }
            val lost =
                commands
                    .git(
                        "rev-list",
                        "--count",
                        "refs/heads/${b.name}",
                        "--not",
                        "--exclude=${b.name}",
                        "--branches",
                        "--remotes",
                        "--tags",
                    )
                    .text()
                    .trim()
                    .toIntOrNull() ?: 0
            BranchOutcome(question = BranchQuestion.Delete(b, lost))
        }

    fun delete(a: BranchQuestion.Delete) =
        act(tr("Deleting…", "Удаляю…"), false) {
            val at = commands.git("rev-parse", "refs/heads/${a.branch.name}").text().trim()
            val out = commands.git("branch", "-D", a.branch.name)
            if (out.ok())
                BranchOutcome(
                    done = tr("Deleted here: ", "Удалена у вас: ") + a.branch.name,
                    deleted = a.branch.name to at,
                )
            else BranchOutcome(problem = GitMessages.explain(out.text()))
        }

    fun restore() {
        val (name, at) = deleted ?: return
        act(tr("Bringing back $name…", "Возвращаю $name…"), false) {
            val out = commands.git("branch", "--no-track", name, at)
            if (!out.ok()) return@act BranchOutcome(problem = GitMessages.explain(out.text()))
            scope.ui { deleted = null }
            BranchOutcome(done = tr("It is back: ", "Вернулась: ") + name)
        }
    }

    // ------------------------------------------------------ an unfinished join --

    fun askToAbort(what: String) = ask(BranchQuestion.Abort(what))

    fun ask(q: BranchQuestion) {
        question = q
        scope.changed()
    }

    fun abort(a: BranchQuestion.Abort) =
        act(tr("Cancelling…", "Отменяю…"), true) {
            val out = commands.git(a.what, "--abort")
            if (out.ok())
                BranchOutcome(
                    done =
                        tr(
                            "Cancelled: the branch is as it was before.",
                            "Отменено: ветка такая же, как до этого.",
                        ),
                    moved = true,
                )
            else commands.failed(out)
        }

    /** The conflicts are resolved: git may finish. */
    fun proceed(what: String) =
        act(tr("Finishing…", "Завершаю…"), true) {
            val root = Path.of(commands.git("rev-parse", "--show-toplevel").text().trim())
            val files =
                commands
                    .git("ls-files", "-u", "-z", "--full-name")
                    .text()
                    .split('\u0000')
                    .filter { '\t' in it }
                    .map { it.substringAfter('\t') }
                    .distinct()
            val open =
                files.filter { f ->
                    runCatching {
                            FileText.read(root.resolve(f))?.lineSequence()?.any { l ->
                                l.startsWith("<<<<<<< ") || l.startsWith(">>>>>>> ")
                            } == true
                        }
                        .getOrDefault(false)
                }
            if (open.isNotEmpty())
                return@act BranchOutcome(
                    problem =
                        tr(
                            "There are still marks of a conflict in ",
                            "Остались метки конфликта: ",
                        ) + open.take(5).joinToString(", ")
                )
            for (f in files) commands.gitAt(root, "add", "-A", "--", f).let {
                if (!it.ok()) return@act commands.failed(it)
            }
            val out = commands.git("-c", "core.editor=true", what, "--continue")
            val n = commands.conflicts()
            if (n > 0) commands.conflicted(n)
            else if (out.ok())
                BranchOutcome(
                    done = tr("Done: everything has come together.", "Готово: всё соединилось."),
                    moved = true,
                )
            else commands.failed(out)
        }
}
