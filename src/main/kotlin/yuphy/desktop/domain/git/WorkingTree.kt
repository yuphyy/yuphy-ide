// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

import java.nio.file.Path

/**
 * What is changed in the project and where its branch stands.
 *
 * @param upstream the branch of the server this one follows; [ahead] commits are not there yet,
 *   [behind] are only there
 * @param going "merge", "rebase"… when git has stopped in the middle of it
 */
data class WorkingTree(
    val repository: Boolean,
    val branch: String,
    val root: Path,
    val changes: List<Change>,
    val upstream: String = "",
    val ahead: Int = 0,
    val behind: Int = 0,
    val going: String? = null,
    val unborn: Boolean = false,
    val unavailable: Boolean = false,
)
