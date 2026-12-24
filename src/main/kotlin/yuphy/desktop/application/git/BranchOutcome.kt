// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import yuphy.desktop.domain.git.BranchQuestion

/** The outcome of a piece of work with branches. */
class BranchOutcome(
    val done: String? = null,
    val problem: String? = null,
    /** What the user has to decide before the work goes on. */
    val question: BranchQuestion? = null,
    /** Files of the project have become different as well. */
    val moved: Boolean = false,
    /** A deleted branch and the commit it stood on. */
    val deleted: Pair<String, String>? = null,
    /** The server has refused the commits because it has newer ones. */
    val outdated: Boolean = false,
)
