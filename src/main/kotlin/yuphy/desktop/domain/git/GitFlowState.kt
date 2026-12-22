package yuphy.desktop.domain.git

/** Everything the picture of branches shows. */
class GitFlowState(
    val scheme: BranchingScheme,
    val rows: List<GraphRow>,
    val lanes: Int,
    /** There are older commits that were not read. */
    val more: Boolean,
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
)
