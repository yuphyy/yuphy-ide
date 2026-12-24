// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import com.google.gson.Gson
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.BranchKind
import yuphy.desktop.domain.git.BranchingScheme
import yuphy.desktop.domain.git.CommitGraph
import yuphy.desktop.domain.git.FinishPlan
import yuphy.desktop.domain.git.GitFlowState
import yuphy.desktop.domain.git.HistoryPage
import yuphy.desktop.domain.git.ReviewPage
import yuphy.engine.common.Product
import yuphy.engine.git.GitStyle

/** Reads the way of the team through the branches: the names, the graph, the versions. */
class GitFlowReader(private val commands: BranchCommands) {
    /**
     * Settings of git-flow, if the team has them, and otherwise what the branches themselves tell.
     */
    private fun scheme(names: Set<String>, tags: List<String>): BranchingScheme {
        val said =
            commands.lines("config", "--get-regexp", "^gitflow\\.").associate {
                it.substringBefore(' ').lowercase() to it.substringAfter(' ', "")
            }
        fun first(vararg n: String) = n.firstOrNull { it in names } ?: ""
        val main =
            said["gitflow.branch.master"]?.takeIf { it in names }
                ?: first("main", "master", "trunk").ifEmpty {
                    commands
                        .lines("symbolic-ref", "--short", "refs/remotes/origin/HEAD")
                        .firstOrNull()
                        ?.substringAfter('/') ?: names.singleOrNull() ?: ""
                }
        val develop =
            said["gitflow.branch.develop"]?.takeIf { it in names }
                ?: first("develop", "development", "dev")
        val prefixes =
            BranchKind.entries.associateWith { k -> said["gitflow.prefix.${k.id}"] ?: "${k.id}/" }
        return BranchingScheme(
            main,
            develop.takeIf { it != main } ?: "",
            prefixes,
            said["gitflow.prefix.versiontag"]
                ?: tags
                    .firstOrNull { VERSION.matches(it) }
                    ?.let { VERSION.matchEntire(it)!!.groupValues[1] }
                ?: "v",
        )
    }

    private fun references() =
        commands
            .lines("for-each-ref", "--format=%(refname)", "refs/heads", "refs/remotes", "refs/tags")
            .filterNot { it.startsWith("refs/remotes/") && it.endsWith("/HEAD") }

    fun names(refs: List<String> = references()): Set<String> =
        refs
            .filterNot { it.startsWith("refs/tags/") }
            .mapTo(HashSet()) {
                if (it.startsWith("refs/heads/")) it.removePrefix("refs/heads/")
                else it.removePrefix("refs/remotes/").substringAfter('/')
            }

    private fun tags(): List<String> =
        commands
            .lines(
                "for-each-ref",
                "--sort=-v:refname",
                "--count=200",
                "--format=%(refname:short)",
                "refs/tags",
            )
            .filter { VERSION.matches(it) }

    fun scheme(): BranchingScheme = scheme(names(), tags())

    /** Only a known full ref, HEAD or a hexadecimal object name can reach git. */
    fun resolve(state: GitFlowState, target: String): String {
        if (target == "HEAD" || target in state.references || HASH.matches(target)) {
            val out =
                commands.git(
                    "rev-parse",
                    "--verify",
                    "--quiet",
                    "--end-of-options",
                    "$target^{commit}",
                )
            if (out.ok()) return out.text().trim()
        }
        throw IOException(
            tr(
                "No unique commit found. Check the name or enter a longer hash.",
                "Не удалось найти один коммит. Проверьте имя или введите более длинный хеш.",
            )
        )
    }

    fun history(
        s: BranchingScheme,
        branch: String,
        limit: Int,
        start: String? = null,
    ): HistoryPage {
        require(start == null || HASH.matches(start))
        val roots =
            if (start == null) arrayOf("--branches", "--remotes", "--tags", "HEAD")
            else arrayOf(start)
        val out =
            commands.git(
                "log",
                "--date-order",
                "--no-show-signature",
                "-${limit + 1}",
                "--decorate=full",
                "--format=%H%x00%P%x00%ct%x00%an%x00%D%x00%s",
                *roots,
                "--",
            )
        if (!out.ok() && start != null) throw IOException(GitMessages.explain(out.text()))
        val all = if (out.ok()) CommitGraph.parse(out.text()) else emptyList()
        val (rows, lanes) = CommitGraph.build(all.take(limit), s, branch)
        return HistoryPage(rows, lanes, all.size > limit)
    }

    fun read(limit: Int): GitFlowState {
        val tags = tags()
        val references = references()
        val names = names(references)
        val s = scheme(names, tags)
        val branch = GitStyle.currentBranch(commands.base)
        val kind = s.kind(branch)
        val from = ref(s.base(kind ?: BranchKind.FEATURE))
        val own =
            if (branch.isEmpty() || from == null || branch == s.main || branch == s.develop) null
            else commands.distance("HEAD", from)
        val (next, patch) = versions(tags, s)
        val release =
            if (s.full)
                names.firstOrNull { s.kind(it) == BranchKind.RELEASE && commands.hasLocal(it) }
                    ?: ""
            else ""
        return GitFlowState(
            s,
            history(s, branch, limit),
            references,
            branch,
            kind,
            own?.first,
            own?.second,
            release,
            next,
            patch,
            plan(),
            address(),
        )
    }

    /** Versions for the next release and hotfix. */
    private fun versions(tags: List<String>, s: BranchingScheme): Pair<String, String> {
        val last =
            tags.firstOrNull { it.startsWith(s.tag) }?.let { VERSION.matchEntire(it) }?.groupValues
                ?: return "1.0.0" to "0.0.1"
        val (major, minor, patch) = last.drop(2).map { it.toIntOrNull() ?: 0 }
        return "$major.${minor + 1}.0" to "$major.$minor.${patch + 1}"
    }

    /** The branch here, or the one of the server when there is none here. */
    fun ref(name: String): String? =
        if (name.isEmpty()) null
        else if (commands.hasLocal(name)) name
        else server()?.let { "$it/$name" }?.takeIf { commands.has("refs/remotes/$it") }

    fun server(): String? =
        commands.lines("remote").let { all -> if ("origin" in all) "origin" else all.firstOrNull() }

    fun address(): String? =
        server()
            ?.let { commands.lines("remote", "get-url", it).firstOrNull() }
            ?.let(ReviewPage::repository)

    // ------------------------------------------------------- an unfinished plan --

    private fun file(): Path? = commands.gitDir()?.resolve(Product.OLD_ID + "-flow.json")

    fun save(p: FinishPlan) {
        file()?.let { Files.writeString(it, Gson().toJson(p)) }
    }

    fun forgetPlan() {
        file()?.let(Files::deleteIfExists)
    }

    fun plan(): FinishPlan? =
        runCatching {
                file()?.takeIf(Files::isRegularFile)?.let {
                    Gson().fromJson(Files.readString(it), FinishPlan::class.java)
                }
            }
            .getOrNull()
            ?.takeIf {
                it.branch.isNotEmpty() && it.into.isNotEmpty() && commands.hasLocal(it.branch)
            }

    companion object {
        val HASH = Regex("[0-9a-fA-F]{4,64}")
        val VERSION = Regex("^([^0-9]*)(\\d+)\\.(\\d+)(?:\\.(\\d+))?$")
    }
}
