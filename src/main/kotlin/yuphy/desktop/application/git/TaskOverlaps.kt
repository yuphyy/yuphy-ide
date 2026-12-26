// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Path
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy

/** These names describe intent only. They are never passed to Git or added to the prompt. */
internal fun plannedPaths(input: String): List<String>? {
    val paths =
        input
            .lineSequence()
            .map { it.trim().replace('\\', '/') }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
    require(input.length <= 8192 && paths.size <= 64) {
        tr("Use up to 64 paths and 8192 characters.", "Укажите до 64 путей и 8192 символов.")
    }
    for (path in paths) {
        val parts = path.removeSuffix("/").split('/')
        require(
            parts.none { it.isBlank() || it == "." || it == ".." || it.equals(".git", true) } &&
                path.none { it.isISOControl() || it in ":*?" } &&
                !Secrecy.isSecretFile(path.removeSuffix("/")) &&
                Secrecy.mask(path) == path
        ) {
            tr(
                "Use relative paths without wildcards, private files or ..",
                "Укажите относительные пути без масок, секретных файлов и ..",
            )
        }
    }
    return paths.ifEmpty { null }
}

internal enum class OverlapStatus {
    CONFIRMED,
    POTENTIAL,
    UNKNOWN,
    NONE;

    fun label() =
        when (this) {
            CONFIRMED -> tr("Confirmed path overlap", "Пересечение по файлам")
            POTENTIAL -> tr("Potential overlap", "Возможное пересечение")
            UNKNOWN -> tr("Overlap unknown", "Пересечение неизвестно")
            NONE -> tr("No overlaps detected", "Пересечений не обнаружено")
        }
}

internal data class TaskPair(
    val first: WorkTask,
    val second: WorkTask,
    val actual: List<String>,
    val planned: List<String>,
) {
    fun other(task: WorkTask) = if (first == task) second else first
}

internal class OverlapReport(val paths: Map<WorkTask, Set<String>?>, val pairs: List<TaskPair>) {
    val unknown = paths.filterValues { it == null }.keys
    private val byTask =
        pairs
            .flatMap { listOf(it.first to it, it.second to it) }
            .groupBy({ it.first }, { it.second })

    fun matches(task: WorkTask) = byTask[task].orEmpty()

    fun status(task: WorkTask): OverlapStatus {
        val links = matches(task)
        return when {
            links.any { it.actual.isNotEmpty() } -> OverlapStatus.CONFIRMED
            task !in paths || unknown.isNotEmpty() -> OverlapStatus.UNKNOWN
            links.isNotEmpty() -> OverlapStatus.POTENTIAL
            else -> OverlapStatus.NONE
        }
    }
}

/** Compare each checkout with its own pinned base, even if the project has moved on. */
internal class TaskOverlaps(private val review: TaskReview) {
    fun scan(
        repository: Path,
        tasks: List<WorkTask>,
        cached: Map<WorkTask, Set<String>?> = emptyMap(),
    ): OverlapReport {
        val local = tasks.filter { it.origin == repository }.distinctBy { it.id }
        val paths =
            local.associateWith { task ->
                if (task in cached) cached[task]
                else
                    try {
                        review.touched(task)
                    } catch (e: Cancel.Cancelled) {
                        throw e
                    } catch (e: Exception) {
                        // A missing checkout or a failed Git command is different from a clean
                        // tree.
                        null
                    }
            }
        val pairs = buildList {
            for ((i, a) in local.withIndex()) for (j in i + 1 until local.size) {
                val b = local[j]
                if (a.common != b.common || a.dir == b.dir) continue
                val left = paths[a].orEmpty()
                val right = paths[b].orEmpty()
                val shared =
                    if (left.size <= right.size) CommitOverlaps.matching(left.asSequence(), right)
                    else CommitOverlaps.matching(right.asSequence(), left)
                val planned = sortedSetOf<String>()
                collect(a.planned.orEmpty(), right, b.planned.orEmpty(), planned)
                collect(b.planned.orEmpty(), left, a.planned.orEmpty(), planned)
                planned.removeAll(shared)
                if (shared.isNotEmpty() || planned.isNotEmpty())
                    add(TaskPair(a, b, shared.sorted(), planned.toList()))
            }
        }
        return OverlapReport(paths, pairs.sortedByDescending { it.actual.isNotEmpty() })
    }

    /** A directory declaration includes descendants, with a literal slash boundary. */
    private fun collect(
        plan: List<String>,
        actual: Set<String>,
        other: List<String>,
        matches: MutableSet<String>,
    ) {
        for (scope in plan) {
            if (scope.endsWith('/')) {
                actual.filterTo(matches) { it.startsWith(scope) }
                other.filterTo(matches) { it.startsWith(scope) }
            } else if (scope in actual || scope in other) matches.add(scope)
        }
    }
}
