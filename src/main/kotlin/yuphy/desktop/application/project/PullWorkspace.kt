// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.git.*
import yuphy.desktop.application.port.PullProblem
import yuphy.desktop.common.*
import yuphy.desktop.domain.git.*
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy

/** A receipt, not a second copy of the chat or its credentials. */
internal data class PullLink(
    val revision: PullRevision,
    val task: String,
    val title: String,
    val base: String,
    val path: String,
    val agent: String,
    val state: PullState,
    val stale: Boolean = false,
) {
    fun matches(pull: PullRequest) =
        revision.repo == pull.revision.repo &&
            revision.id == pull.revision.id &&
            revision.number == pull.revision.number

    fun belongsTo(job: WorkTask) =
        task == job.id && path == job.path && base == job.base && revision.branch == job.branch
}

internal class PullLinks(app: AppServices, owner: Path) {
    private val file =
        app.dataDir().resolve(app.projects.describe(owner).key()).resolve("pulls.json")

    private companion object {
        val lock = Any()
    }

    fun read(): List<PullLink> =
        synchronized(lock) {
            if (Files.notExists(file)) emptyList()
            else Gson().fromJson(Files.readString(file), Array<PullLink>::class.java).toList()
        }

    fun update(pulls: List<PullRequest>, add: List<PullLink> = emptyList()): List<PullLink> =
        synchronized(lock) {
            val previous = read()
            val links =
                previous
                    .map { link ->
                        val latest = pulls.firstOrNull(link::matches)
                        when {
                            latest == null -> link
                            latest.revision != link.revision -> link.copy(stale = true)
                            else -> link.copy(state = latest.state)
                        }
                    }
                    .toMutableList()
            for (link in add) {
                links.removeAll {
                    it.revision.id == link.revision.id && it.revision.repo == link.revision.repo
                }
                links.add(link)
            }
            if (previous != links) writeAtomically(file, Gson().toJson(links))
            links
        }
}

internal data class PullJob(
    val job: WorkTask,
    val agent: String,
    val exits: List<String>,
    val available: Boolean,
) {
    fun link(pull: PullRequest) =
        PullLink(
            pull.revision,
            job.id,
            Secrecy.mask(job.title),
            job.base,
            job.path,
            agent,
            pull.state,
        )
}

internal data class PullSnapshot(
    val jobs: List<PullJob>,
    val links: List<PullLink>,
    val overlaps: OverlapReport,
    val verified: Set<PullRevision>,
) {
    fun link(p: PullRequest) = links.firstOrNull { it.matches(p) }

    fun job(p: PullRequest) =
        link(p)
            ?.takeIf { it.revision == p.revision && p.revision in verified }
            ?.let { receipt -> jobs.firstOrNull { receipt.belongsTo(it.job) && it.available } }

    fun search(p: PullRequest) = link(p)?.run { "$title $agent $task" }.orEmpty()
}

internal class PullWorkspace(private val app: AppServices, base: Path, cancel: Cancel) {
    val trees = TaskTrees(app, cancel, true)
    val owner =
        if (app.taskWorkspace(app.projects.describe(base)))
            trees.read(base.fileName.toString()).origin
        else base.toRealPath()
    val links = PullLinks(app, owner)
    val review = TaskReview(trees)

    fun remotes(dir: Path = owner): List<PullRemote> =
        trees
            .run(dir, "remote")
            .lines()
            .filter { it.matches(Regex("[A-Za-z0-9_][A-Za-z0-9._/-]*")) }
            .mapNotNull { name ->
                val url = trees.run(dir, "remote", "get-url", "--all", name)
                val repo = PullRemote.github(url) ?: return@mapNotNull null
                val push = trees.run(dir, "remote", "get-url", "--push", "--all", name)
                PullRemote(name, repo, PullRemote.github(push) == repo)
            }

    fun requireRemote(remote: PullRemote) {
        if (remote !in remotes())
            throw PullProblem(
                tr(
                    "Git remote changed. Reopen Pull Requests.",
                    "Адрес Git изменился. Заново откройте Pull Requests.",
                )
            )
    }

    fun job(row: TaskRow): PullJob {
        val answer = row.saved?.messages?.lastOrNull { it.workReply }
        val agent =
            answer
                ?.roster
                ?.joinToString { it.name }
                .orEmpty()
                .ifBlank { answer?.model.orEmpty().ifBlank { answer?.by.orEmpty() } }
        val exits =
            answer
                ?.parts
                .orEmpty()
                .filter { it.command }
                .map {
                    it.tool +
                        " · " +
                        (if (it.timedOut) tr("timed out", "таймаут")
                        else it.exitCode?.toString() ?: "?")
                }
        return PullJob(row.task, Secrecy.mask(agent), exits, row.problem == null)
    }

    fun jobs() = TaskCatalog(app).rows(trees, owner).map(::job)

    fun verifyLink(item: PullJob, p: PullRequest) {
        val t = item.job
        val r = p.revision
        val remotes = remotes()
        trees.verify(t)
        if (
            !item.available ||
                t.origin != owner ||
                t.branch != r.branch ||
                remotes.none { it.repo == r.source } ||
                remotes.none { it.repo == r.repo } ||
                trees.head(t.dir) != r.head ||
                trees.run(t.dir, "merge-base", t.base, r.head) != t.base ||
                trees.run(t.dir, "merge-base", t.base, r.base) != t.base
        )
            throw PullProblem(
                tr(
                    "Check the two remotes, task branch, base and commit. Fetch missing commits first.",
                    "Проверьте оба адреса, ветку задачи, основу и коммит. Сначала получите недостающие коммиты.",
                )
            )
    }

    fun snapshot(pulls: List<PullRequest>): PullSnapshot {
        val jobs = jobs()
        val existing = links.read()
        val fresh =
            pulls.mapNotNull { pull ->
                val previous = existing.firstOrNull { it.matches(pull) }
                val candidate =
                    jobs.singleOrNull {
                        it.available &&
                            it.job.branch == pull.revision.branch &&
                            (previous == null || previous.belongsTo(it.job))
                    } ?: return@mapNotNull null
                runCatching {
                        verifyLink(candidate, pull)
                        candidate.link(pull)
                    }
                    .getOrNull()
            }
        return PullSnapshot(
            jobs,
            links.update(pulls, fresh),
            TaskOverlaps(review).scan(owner, jobs.map { it.job }),
            fresh.map { it.revision }.toSet(),
        )
    }
}
