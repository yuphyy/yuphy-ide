// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

import yuphy.desktop.common.tr
import yuphy.engine.common.Secrecy

data class PullRemote(val name: String, val repo: String, val writable: Boolean) {
    companion object {
        fun github(url: String): String? {
            val match =
                Regex(
                        """(?:https://github\.com/|git@github\.com:|ssh://git@github\.com/)([a-zA-Z0-9-]+/[a-zA-Z0-9_.-]+)/?""",
                        RegexOption.IGNORE_CASE,
                    )
                    .matchEntire(url) ?: return null
            return match.groupValues[1].removeSuffix(".git").lowercase().takeIf {
                it.substringAfter('/') !in listOf("", ".", "..") && Secrecy.mask(it) == it
            }
        }
    }
}

enum class PullState {
    OPEN,
    DRAFT,
    CLOSED,
    MERGED;

    fun label() =
        when (this) {
            OPEN -> tr("Open", "Открыт")
            DRAFT -> tr("Draft", "Черновик")
            CLOSED -> tr("Closed", "Закрыт")
            MERGED -> tr("Merged", "Принят")
        }
}

enum class CheckState {
    QUEUED,
    RUNNING,
    PASSED,
    FAILED,
    CANCELLED,
    SKIPPED,
    UNKNOWN;

    fun label() =
        when (this) {
            QUEUED -> tr("Queued", "В очереди")
            RUNNING -> tr("Running", "Выполняется")
            PASSED -> tr("Passed", "Успешно")
            FAILED -> tr("Failed", "Ошибка")
            CANCELLED -> tr("Cancelled", "Отменено")
            SKIPPED -> tr("Skipped", "Пропущено")
            UNKNOWN -> tr("Unknown", "Нет данных")
        }
}

data class PullCheck(
    val name: String,
    val state: CheckState,
    val duration: String = "",
    val link: String = "",
    val required: Boolean? = null,
)

enum class MergeMethod {
    MERGE,
    SQUASH,
    REBASE,
}

data class PullRevision(
    val repo: String,
    val number: Int,
    val id: String,
    val source: String,
    val branch: String,
    val head: String,
    val target: String,
    val base: String,
) {
    val url
        get() = "https://github.com/$repo/pull/$number"
}

data class PullRequest(
    val revision: PullRevision,
    val title: String,
    val author: String,
    val state: PullState,
    val created: String,
    val updated: String,
    val files: Int,
    val additions: Int,
    val deletions: Int,
    val checks: List<PullCheck>,
    val rollup: String,
    val checksComplete: Boolean,
    val review: String,
    val mergeable: String,
    val gate: String,
    val methods: List<MergeMethod>,
    val queued: Boolean = false,
) {
    val ci
        get() =
            when {
                checks.any { it.state == CheckState.FAILED } ||
                    rollup in listOf("ERROR", "FAILURE") -> CheckState.FAILED
                checks.any { it.state == CheckState.RUNNING } -> CheckState.RUNNING
                checks.any { it.state == CheckState.QUEUED } -> CheckState.QUEUED
                !checksComplete || checks.isEmpty() -> CheckState.UNKNOWN
                checks.any { it.state == CheckState.CANCELLED } -> CheckState.CANCELLED
                checks.any { it.state == CheckState.UNKNOWN } -> CheckState.UNKNOWN
                checks.any { it.state == CheckState.SKIPPED && it.required != false } ->
                    CheckState.SKIPPED
                rollup == "SUCCESS" &&
                    checks.any { it.state == CheckState.PASSED } &&
                    checks.all { it.state in listOf(CheckState.PASSED, CheckState.SKIPPED) } ->
                    CheckState.PASSED
                else -> CheckState.UNKNOWN
            }

    val blocker: String?
        get() =
            when {
                state != PullState.OPEN -> state.label()
                queued -> tr("In the merge queue", "В очереди на слияние")
                mergeable == "CONFLICTING" || gate == "DIRTY" ->
                    tr("Resolve conflicts first", "Сначала разрешите конфликты")
                gate == "BEHIND" -> tr("Update the source branch", "Обновите исходную ветку")
                review == "CHANGES_REQUESTED" -> tr("Changes requested", "Запрошены изменения")
                review == "OUTDATED" ->
                    tr("Review the latest commit again", "Проверьте новый коммит повторно")
                review == "REVIEW_REQUIRED" -> tr("Review required", "Нужна проверка кода")
                ci != CheckState.PASSED -> "CI · " + ci.label()
                methods.isEmpty() ->
                    tr(
                        "No available merge method or permission",
                        "Нет доступного способа или прав на слияние",
                    )
                gate != "CLEAN" ||
                    mergeable != "MERGEABLE" ||
                    review !in listOf("", "APPROVED") ||
                    revision.source.isBlank() ->
                    tr(
                        "Check branch rules and merge status on GitHub",
                        "Проверьте правила ветки и статус слияния на GitHub",
                    )
                else -> null
            }
}

data class PullFile(
    val path: String,
    val status: String,
    val patch: String,
    val previous: String = "",
)

data class PullComment(
    val author: String,
    val body: String,
    val path: String = "",
    val line: Int = 0,
    val resolved: Boolean = false,
    val outcome: String = "",
    val outdated: Boolean = false,
)

data class PullDetails(
    val pull: PullRequest,
    val body: String,
    val commits: List<String>,
    val discussion: List<PullComment>,
    val partial: Boolean = false,
)

data class PullPage(val requests: List<PullRequest>, val next: String?)

data class PullDraft(
    val repo: String,
    val target: String,
    val source: String,
    val branch: String,
    val head: String,
    val title: String,
    val body: String,
    val draft: Boolean,
)

data class PullNote(val text: String, val path: String = "", val line: Int = 0)

enum class PullOrder {
    UPDATED,
    CREATED,
    READY;

    fun label() =
        when (this) {
            UPDATED -> tr("Updated", "Обновление")
            CREATED -> tr("Created", "Создание")
            READY -> tr("Readiness", "Готовность")
        }
}

data class PullFilter(
    val search: String = "",
    val state: PullState? = null,
    val ci: CheckState? = null,
    val order: PullOrder = PullOrder.UPDATED,
    val task: String = "",
) {
    fun select(
        all: List<PullRequest>,
        linked: (PullRequest) -> String = { "" },
    ): List<PullRequest> =
        all.filter { p ->
                val r = p.revision
                (state == null || state == p.state) &&
                    (ci == null || ci == p.ci) &&
                    (task.isBlank() || linked(p).contains(task, true)) &&
                    listOf("#${r.number}", p.title, p.author, r.branch, r.target, r.source).any {
                        it.contains(search.trim().removePrefix("@"), true)
                    }
            }
            .sortedWith(
                compareBy<PullRequest> { order == PullOrder.READY && it.blocker != null }
                    .thenByDescending { if (order == PullOrder.CREATED) it.created else it.updated }
            )
}

/** GitHub accepts RIGHT only on new/context lines. Do not infer positions from the screen. */
fun PullFile.lines(): List<Pair<Int, String>> {
    var next = 0
    val hunk = Regex("""^@@ -\d+(?:,\d+)? \+(\d+)(?:,\d+)? @@""")
    return patch.lines().map { line ->
        if (line.startsWith("@@")) next = hunk.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val number = if (next > 0 && (line.startsWith("+") || line.startsWith(" "))) next++ else 0
        number to line
    }
}
