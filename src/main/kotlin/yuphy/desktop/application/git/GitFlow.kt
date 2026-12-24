// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.Branch
import yuphy.desktop.domain.git.BranchKind
import yuphy.desktop.domain.git.BranchNames
import yuphy.desktop.domain.git.Change
import yuphy.desktop.domain.git.Commit
import yuphy.desktop.domain.git.GitFlowState
import yuphy.desktop.domain.git.HistoryPage
import yuphy.engine.git.GitStyle

/**
 * The way of a change through the branches: begin, work, bring to the others. Works by the rules of
 * git-flow when the project has a branch for development, and by the simple ones (from the main
 * branch and back) when it has not.
 */
class GitFlow(private val scope: ProjectScope, private val branches: Branches) {
    private val commands = branches.commands
    private val reader = GitFlowReader(commands)
    private val updates = GitFlowUpdates(commands, reader)
    val finish = GitFlowFinish(scope, branches, reader, updates) { state?.plan }

    var state: GitFlowState? = null
        private set

    var trouble: String? = null
        private set

    private var limit = PAGE

    fun refresh() =
        scope.background(::failed) {
            val s = reader.read(limit)
            scope.ui {
                state = s
                trouble = null
                scope.changed()
            }
        }

    private fun failed(why: String) {
        trouble = why
        scope.changed()
    }

    fun more() {
        limit += PAGE
        refresh()
    }

    /** Looking at an older revision never moves HEAD or touches working files. */
    fun locate(
        target: String,
        onlyAncestors: Boolean,
        loaded: Int,
        failure: (String) -> Unit,
        found: (String, HistoryPage?) -> Unit,
    ) {
        val snapshot = state ?: return
        scope.background(failure) {
            val hash = reader.resolve(snapshot, target)
            val page =
                if (!onlyAncestors && snapshot.rows.any { it.commit.hash == hash }) null
                else reader.history(snapshot.scheme, snapshot.branch, loaded + PAGE, hash)
            scope.ui { found(hash, page) }
        }
    }

    // ----------------------------------------------------------- beginning --

    /** The name a branch will have. */
    fun name(k: BranchKind, text: String, style: GitStyle): String {
        val s = state?.scheme ?: return ""
        val prefix = s.prefixes.getValue(k)
        val raw = text.trim().removePrefix(prefix).trim()
        if (raw.isEmpty()) return ""
        val version =
            k == BranchKind.RELEASE || k == BranchKind.HOTFIX && GitFlowReader.VERSION.matches(raw)
        val made =
            if (version) BranchNames.nameFor(raw.removePrefix(s.tag), GitStyle.DEFAULT)
            else BranchNames.nameFor(raw, style, k)
        if (made.isEmpty()) return ""
        if (version) return prefix + made
        // the template of the team may have its own word before the slash
        return if (made.startsWith(prefix)) made
        else
            prefix +
                (BranchKind.entries
                    .firstOrNull { made.startsWith(it.id + "/") }
                    ?.let { made.removePrefix(it.id + "/") } ?: made)
    }

    fun begin(k: BranchKind, name: String) =
        branches.act(tr("Creating $name…", "Создаю $name…"), true) { c ->
            val s = reader.scheme()
            commands.wrongName(name)?.let {
                return@act BranchOutcome(problem = it)
            }
            val from = s.base(k)
            val note = updates.fetch(c)
            updates.bringUpToDate(from)?.let {
                return@act BranchOutcome(problem = it)
            }
            val said = commands.switch(localBranch(from), name)
            if (said.done == null) said
            else
                BranchOutcome(
                    done =
                        said.done + tr(" It begins from $from.", ". Начинается от $from.") + note,
                    moved = true,
                )
        }

    private fun localBranch(name: String) =
        Branch(name, "", false, "", false, 0, 0, 0, "", "", false)

    /** Creates a branch for development and leaves a note for other tools that know git-flow. */
    fun enable(develop: String) =
        branches.act(tr("Creating $develop…", "Создаю $develop…"), true) { c ->
            val s = reader.scheme()
            if (s.main.isEmpty())
                return@act BranchOutcome(
                    problem = tr("Make the first commit first.", "Сначала сделайте первый коммит.")
                )
            commands.wrongName(develop)?.let {
                return@act BranchOutcome(problem = it)
            }
            val note = updates.fetch(c)
            updates.bringUpToDate(s.main)?.let {
                return@act BranchOutcome(problem = it)
            }
            val out = commands.git("branch", "--no-track", develop, s.main)
            if (!out.ok()) return@act BranchOutcome(problem = GitMessages.explain(out.text()))
            for ((key, value) in
                listOf("branch.master" to s.main, "branch.develop" to develop) +
                    BranchKind.entries.map { "prefix.${it.id}" to s.prefixes.getValue(it) } +
                    listOf("prefix.versiontag" to s.tag)) commands.git(
                "config",
                "gitflow.$key",
                value,
            )
            BranchOutcome(
                done =
                    tr(
                        "Git Flow is on: features begin from $develop.",
                        "Git Flow включён: функции начинаются от $develop.",
                    ) + note
            )
        }

    // ---------------------------------------------------------- on the way --

    /** Brings what is new in the base into the current branch. */
    fun catchUp() {
        val s = state ?: return
        val from = s.scheme.base(s.kind ?: BranchKind.FEATURE)
        branches.act(tr("Taking what is new in $from…", "Подтягиваю $from…"), true) { c ->
            val note = updates.fetch(c)
            updates.bringUpToDate(from)?.let {
                return@act BranchOutcome(problem = it)
            }
            val out = commands.git("merge", "--no-edit", from)
            val n = commands.conflicts()
            if (n > 0) commands.conflicted(n)
            else if (out.ok())
                BranchOutcome(
                    done =
                        tr("The branch has everything from $from.", "В ветке есть всё из $from.") +
                            note,
                    moved = true,
                )
            else commands.failed(out)
        }
    }

    // ------------------------------------------------------------ a commit --

    /** What a commit has changed. For a merge: what it has brought into its branch. */
    class CommitDetails(
        val hash: String,
        val text: String,
        val files: List<Change>,
        val parent: String,
    ) {
        fun message(subject: String) = text.ifBlank { subject }
    }

    fun details(
        commit: Commit,
        failure: (String) -> Unit = ::failed,
        then: (CommitDetails) -> Unit,
    ) =
        scope.background(failure) {
            val message =
                commands.git("show", "-s", "--no-show-signature", "--format=%B", commit.hash)
            if (!message.ok()) throw java.io.IOException(GitMessages.explain(message.text()))
            val text = message.text().trimEnd()
            val parent = commit.parents.firstOrNull() ?: ""
            val range = if (parent.isEmpty()) arrayOf("--root", "--no-commit-id") else emptyArray()
            val out =
                commands.git(
                    "diff-tree",
                    *range,
                    "-r",
                    "-M",
                    "--name-status",
                    "-z",
                    *listOf(parent, commit.hash).filter { it.isNotEmpty() }.toTypedArray(),
                )
            if (!out.ok()) throw java.io.IOException(GitMessages.explain(out.text()))
            val details = CommitDetails(commit.hash, text, changes(out.text()), parent)
            scope.ui { then(details) }
        }

    /** Codes and names with zeros between them; a moved file has two names. */
    private fun changes(z: String): List<Change> {
        val parts = z.split('\u0000').iterator()
        val files = ArrayList<Change>()
        while (parts.hasNext()) {
            val code = parts.next().trim()
            if (code.isEmpty() || !parts.hasNext()) continue
            val old = if (code[0] == 'R' || code[0] == 'C') parts.next() else null
            if (parts.hasNext()) files.add(Change(parts.next(), old, code.take(1) + " "))
        }
        return files
    }

    /** Both versions of a file of a commit. */
    fun versions(l: CommitDetails, f: Change, then: (String, String) -> Unit) =
        scope.background(::failed) {
            fun at(commit: String, path: String) =
                if (commit.isEmpty()) ""
                else commands.git("show", "$commit:$path").let { if (it.ok()) it.text() else "" }
            val before = if (f.code.startsWith("A")) "" else at(l.parent, f.old ?: f.path)
            val after = if (f.isDeleted) "" else at(l.hash, f.path)
            scope.ui { then(before, after) }
        }

    private companion object {
        const val PAGE = 300
    }
}
