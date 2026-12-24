// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

/** A branch. [name] is "main" for a local one and "origin/main" for one of a server. */
data class Branch(
    val name: String,
    /** The server this branch stands on; empty for a local one. */
    val server: String,
    val current: Boolean,
    /** What it follows, for example "origin/main"; empty when it follows nothing. */
    val upstream: String,
    /** The server has no such branch any more. */
    val gone: Boolean,
    val ahead: Int,
    val behind: Int,
    /** Seconds since 1970 of its last commit. */
    val time: Long,
    val author: String,
    val subject: String,
    /** Another folder where this branch is open: git does not open one branch twice. */
    val elsewhere: Boolean,
) {
    /** The name a local branch for it would have. */
    val short
        get() = if (server.isEmpty()) name else name.removePrefix("$server/")
}

/** Uncommitted changes that were put aside on this branch. */
data class ShelvedChanges(val hash: String, val time: Long)
