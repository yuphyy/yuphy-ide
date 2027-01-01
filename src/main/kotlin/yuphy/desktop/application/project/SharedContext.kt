// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.GsonBuilder
import java.nio.file.Path
import java.time.Instant
import java.time.temporal.ChronoUnit
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.chat.ContextPreference
import yuphy.desktop.application.chat.ContextPreview
import yuphy.desktop.application.chat.SharedSnapshot
import yuphy.desktop.application.git.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy

private const val MAX_NEIGHBORS = 6
private const val MAX_PATHS = 6
private const val MAX_CHARS = 6000

/** Only facts are copied on the UI thread. Chat strings and tool output never enter a summary. */
internal class TaskFacts(
    val progress: TaskProgress,
    val succeeded: Int,
    val failed: Int,
    val unfinished: Int,
)

internal fun taskFacts(chat: Chat?, busy: Boolean, waiting: Boolean): TaskFacts {
    val commands =
        chat?.messages?.lastOrNull { it.workReply }?.parts.orEmpty().filter { it.command }
    val passed = commands.count { it.state == "ok" && it.exitCode == 0 && !it.timedOut }
    val failed = commands.count { it.failedCommand() }
    return TaskFacts(
        taskProgress(chat, busy, waiting),
        passed,
        failed,
        commands.size - passed - failed,
    )
}

internal class ContextFilter(app: AppServices) {
    private val connections = app.settings.value.connections()
    private val keys =
        connections
            .map { app.providerKeys.keyFor(it, connections) }
            .filter { it.isNotBlank() }
            .distinct()
    private val credentials =
        Regex(
            """(?i)\b(?:password|passwd|bearer|authorization|secret|token|api[ _-]?key)\b\s*[:= ]\s*\S+"""
        )
    private val assigned = Regex("""[\p{L}_-]{1,64}\s*[:=]\s*\S{8,}""")
    private val control = Regex("""[\p{Cc}\p{Cf}]""")

    fun safe(text: String): Boolean =
        text.length <= 8192 &&
            text.isNotBlank() &&
            !text.contains(control) &&
            !text.contains(credentials) &&
            !text.contains(assigned) &&
            !Secrecy.hasSecret(text) &&
            Secrecy.mask(text) == text &&
            keys.none { Secrecy.mask(text, it) != text }

    fun field(value: String, limit: Int): String =
        if (!safe(value) || value.split(Regex("""\s+""")).any { Secrecy.isSecretFile(it) })
            "[redacted]"
        else if (value.length <= limit) value
        else value.take(limit).trimEnd { it.isHighSurrogate() } + "…"

    fun paths(values: Collection<String>): List<String> =
        values
            .asSequence()
            .filter { it.length <= 140 && !Secrecy.isSecretFile(it) && safe(it) }
            .sorted()
            .take(MAX_PATHS)
            .toList()
}

private data class Summary(
    val outcome: TaskOutcome,
    val changedPaths: Int,
    val commandsPassed: Int,
    val commandsFailed: Int,
    val commandsUnfinished: Int,
)

/** Descriptive fields only. No model output, branch names, local directories or command lines. */
private data class Neighbor(
    val id: String,
    val title: String,
    val goal: String,
    val status: String,
    val planned: List<String>,
    val changed: List<String>,
    val dependsOn: List<String>,
    val decision: String,
    val reviewedCommit: String?,
    val summary: Summary,
)

internal fun Workspace.contextPreview(snapshot: SharedSnapshot) =
    ContextPreview(snapshot, scope, checkNotNull(chat), selection, draft)

/** Reads only local task metadata and Git path lists. A refresh never contacts a provider. */
internal class SharedContext(private val app: AppServices, private val cancel: Cancel = Cancel()) {
    private val trees = TaskTrees(app, cancel, localOnly = true)

    fun task(dir: Path): WorkTask {
        val task = trees.read(dir.fileName.toString())
        check(task.dir == dir)
        trees.verify(task)
        return task
    }

    fun preview(dir: Path, live: Map<String, TaskFacts>): SharedSnapshot {
        val current = task(dir)
        val preference =
            checkNotNull(ContextPreference(app, current).read()) {
                tr(
                    "Enable shared context for this project first.",
                    "Сначала включите общий контекст для этого проекта.",
                )
            }
        val data = DependencyStore(app, current.origin).read()
        check(current.id !in data.archived)
        val all =
            trees.list(current.origin).filter {
                it.common == current.common && it.id !in data.archived
            }
        val localIds = all.mapTo(hashSetOf()) { it.id }
        val direct = data.forTask(current.id).map { it.predecessor }.toSet()
        val neighbors =
            all.filter { it.id != current.id }
                .sortedByDescending { it.id in direct }
                .take(MAX_NEIGHBORS)
        val filter = ContextFilter(app)
        val rows = mutableListOf<Neighbor>()
        val created = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val gson = GsonBuilder().setPrettyPrinting().create()
        fun render() =
            gson.toJson(
                linkedMapOf(
                    "version" to 1,
                    "source" to "yuphy IDE / local Git and task board",
                    "updatedAt" to created.toString(),
                    "taskId" to current.id,
                    "dependsOn" to direct.filter { it in localIds }.take(MAX_NEIGHBORS),
                    "tasks" to rows,
                )
            )
        for (item in neighbors) {
            cancel.check()
            val facts =
                live[item.id]
                    ?: run {
                        val chat = TaskCatalog(app).history(item).chats.singleOrNull()
                        taskFacts(chat, false, false)
                    }
            if (facts.progress.archived) continue
            rows.add(describe(item, facts, data, localIds, filter))
            if (render().length > MAX_CHARS) rows.removeLast()
        }
        cancel.check()
        val json = render()
        check(json.length <= MAX_CHARS && Secrecy.mask(json) == json)
        return SharedSnapshot(
            current,
            preference,
            json,
            rows.map { it.title to it.summary.outcome.label() },
            created,
        )
    }

    private fun describe(
        item: WorkTask,
        facts: TaskFacts,
        data: TaskDependencies,
        localIds: Set<String>,
        filter: ContextFilter,
    ): Neighbor {
        val changed = TaskReview(trees).touched(item)
        val decision = data.decisions[item.id]
        val verified =
            decision?.let {
                if (it.accepted && runCatching { trees.clean(item.dir) }.isFailure) false
                else trees.head(item.dir) == it.commit
            }
        val outcome = facts.progress.outcome(decision, verified)
        val accepted =
            when (outcome) {
                TaskOutcome.ACCEPTED,
                TaskOutcome.REJECTED -> outcome.name
                else -> "UNREVIEWED"
            }
        val links =
            data
                .forTask(item.id)
                .map { it.predecessor }
                .filter { it in localIds }
                .take(MAX_NEIGHBORS)
        return Neighbor(
            item.id,
            filter.field(item.title, 80),
            filter.field(item.goal, 190),
            when {
                facts.progress.status != TaskStatus.READY -> facts.progress.status.name
                outcome == TaskOutcome.NEW -> "NOT_STARTED"
                else -> outcome.name
            },
            filter.paths(item.planned.orEmpty()),
            filter.paths(changed),
            links,
            accepted,
            decision?.commit?.takeIf { accepted != "UNREVIEWED" },
            Summary(outcome, changed.size, facts.succeeded, facts.failed, facts.unfinished),
        )
    }
}
