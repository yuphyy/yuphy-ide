// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.common.count
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.Branch
import yuphy.desktop.domain.git.BranchQuestion
import yuphy.engine.common.Cancel
import yuphy.engine.git.Git

/**
 * Commands of git that several actions with branches need. They run in the background, one at a
 * time.
 */
class BranchCommands(services: AppServices, val base: Path) {
    private val git = Git(services)
    val reader = BranchReader(git, base)

    fun git(vararg args: String): Git.Out = git.run(base, *args)

    fun gitAt(dir: Path, vararg args: String): Git.Out = git.run(dir, *args)

    /** A command that talks to a server: it can be stopped. */
    fun server(cancel: Cancel, seconds: Int, vararg args: String): Git.Out =
        git.runCancellable(base, cancel, seconds, *args)

    fun lines(vararg args: String): List<String> =
        git(*args).let {
            if (it.ok()) it.text().lines().filter(String::isNotBlank) else emptyList()
        }

    fun has(ref: String): Boolean = git("show-ref", "--verify", "--quiet", ref).ok()

    fun hasLocal(branch: String): Boolean = has("refs/heads/$branch")

    fun gitDir(): Path? =
        git("rev-parse", "--absolute-git-dir").let {
            if (it.ok()) Path.of(it.text().trim()) else null
        }

    fun conflicts(): Int =
        git("ls-files", "-u", "-z").let {
            if (it.ok())
                it.text()
                    .split('\u0000')
                    .filter { l -> '\t' in l }
                    .map { l -> l.substringAfter('\t') }
                    .distinct()
                    .size
            else 0
        }

    /** Commits of [a] that [b] does not have, and the other way round. */
    fun distance(a: String, b: String): Pair<Int, Int>? {
        val out = git("rev-list", "--left-right", "--count", "$a...$b")
        val n =
            if (out.ok()) out.text().trim().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
            else emptyList()
        return if (n.size == 2) n[0] to n[1] else null
    }

    fun wrongName(name: String): String? =
        when {
            !git("check-ref-format", "--branch", name).ok() ->
                tr("A branch cannot have such a name: ", "Ветку так назвать нельзя: ") + name
            hasLocal(name) ->
                tr("There is such a branch already: ", "Такая ветка уже есть: ") + name
            else -> null
        }

    /**
     * Why a branch must keep its name: changes that were put aside are found by it. Null when there
     * are none.
     */
    fun shelvedOn(branch: String): String? =
        if (reader.shelved().none { BranchReader.isPutAside(it.second, branch) }) null
        else
            tr(
                "Changes are put aside on the branch $branch. Go there and return them first.",
                "В ветке $branch отложены правки. Сначала перейдите в неё и верните их.",
            )

    // ------------------------------------------------------------- outcomes --

    fun failed(o: Git.Out) = BranchOutcome(problem = GitMessages.explain(o.text()), moved = true)

    fun conflicted(n: Int) =
        BranchOutcome(
            problem =
                tr("The changes do not fit together in ", "Изменения не сошлись: ") +
                    count(n, "file", "files", "файл", "файла", "файлов") +
                    tr(
                        ". Resolve the conflicts, or cancel.",
                        ". Разрешите конфликты или отмените.",
                    ),
            moved = true,
        )

    fun arrived(b: Branch, create: String?) =
        BranchOutcome(
            done =
                if (create != null) tr("The new branch is ready: ", "Новая ветка готова: ") + create
                else tr("Now on ", "Вы в ветке ") + b.short,
            moved = true,
        )

    // ------------------------------------------------------------- switching --

    fun switchCommand(b: Branch, create: String?): Array<String> =
        when {
            create != null -> arrayOf("switch", "--no-track", "-c", create, b.name)
            b.server.isEmpty() || hasLocal(b.short) -> arrayOf("switch", "--no-guess", b.short)
            else -> arrayOf("switch", "--track", "-c", b.short, b.name)
        }

    /** Goes to a branch, or to a new one from it when [create] is its name. */
    fun switch(b: Branch, create: String?): BranchOutcome {
        val out = git(*switchCommand(b, create))
        if (out.ok()) return arrived(b, create)
        val dirty =
            git("--no-optional-locks", "status", "--porcelain=v1", "-uall").let {
                it.ok() && it.text().isNotBlank()
            }
        // conflicts must be finished where they are, everything else can be put aside
        return if (dirty && !b.elsewhere && conflicts() == 0)
            BranchOutcome(question = BranchQuestion.Stuck(b, create))
        else BranchOutcome(problem = GitMessages.explain(out.text()))
    }

    /** Merges or rebases. Uncommitted changes that are in the way are put aside for this time. */
    fun join(with: String, vararg how: String): BranchOutcome {
        var out = git("-c", "core.editor=true", *how, with)
        if (!out.ok() && conflicts() == 0 && UnfinishedGit.of(gitDir()) == null)
            out = git("-c", "core.editor=true", *how, "--autostash", with)
        val n = conflicts()
        if (n > 0) return conflicted(n)
        if (!out.ok()) return failed(out)
        return BranchOutcome(
            done =
                tr(
                    "Done: the branch has everything from $with.",
                    "Готово: в ветке есть всё из $with.",
                ),
            moved = true,
        )
    }

    companion object {
        /** Seconds a server may take for an answer. */
        const val NETWORK = 300
    }
}
