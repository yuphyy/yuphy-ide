// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

/** A page starting at one revision or covering all local references. */
class HistoryPage(val rows: List<GraphRow>, val lanes: Int, val more: Boolean)

/** Everything the picture of branches shows. */
class GitFlowState(
    val scheme: BranchingScheme,
    val history: HistoryPage,
    val references: List<String>,
    /** The branch the project is on; empty between branches. */
    val branch: String,
    val kind: BranchKind?,
    /**
     * Commits of the current branch its base does not have, and the other way round; null when
     * there is nothing to compare with.
     */
    val own: Int?,
    val late: Int?,
    /** A release that is being prepared: a hotfix goes there too. */
    val release: String,
    /** Versions for the next release and hotfix. */
    val next: String,
    val patch: String,
    val plan: FinishPlan?,
    /** The address of the repository on its server, for a browser. */
    val web: String?,
) {
    val rows
        get() = history.rows

    val lanes
        get() = history.lanes

    val more
        get() = history.more
}
