// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

/** A name that stands on a commit. */
class RefLabel(val name: String, val type: Type, val kind: BranchRole) {
    enum class Type {
        HERE,
        LOCAL,
        SERVER,
        TAG,
    }
}

/** What a line of the picture stands for; every one has its color. */
enum class BranchRole {
    MAIN,
    DEVELOP,
    FEATURE,
    RELEASE,
    HOTFIX,
    OTHER,
}

class Commit(
    val hash: String,
    val parents: List<String>,
    val time: Long,
    val author: String,
    val refs: List<String>,
    val subject: String,
)

/**
 * A piece of a line inside one row: from its top, middle or bottom in one lane to another place in
 * the same or another lane. All lines are made of such pieces, so a row can be drawn on its own.
 */
data class GraphSegment(val from: Int, val to: Int, val way: Way, val role: BranchRole) {
    /**
     * TOP: from the upper edge to the commit, BOTTOM: from the commit to the lower edge, PASS:
     * through the whole row.
     */
    enum class Way {
        TOP,
        BOTTOM,
        PASS,
    }
}

class GraphRow(
    val commit: Commit,
    val lane: Int,
    val role: BranchRole,
    val marks: List<RefLabel>,
    val segments: List<GraphSegment>,
) {
    val merge
        get() = commit.parents.size > 1
}

/**
 * Turns commits into lanes: the main branch always goes first, the branch for development second,
 * the others take free places.
 */
object CommitGraph {
    fun parse(text: String): List<Commit> =
        text.lines().mapNotNull { l ->
            val f = l.split('\u0000')
            if (f.size < 6) null
            else
                Commit(
                    f[0],
                    f[1].split(' ').filter { it.isNotEmpty() },
                    f[2].toLongOrNull() ?: 0,
                    f[3],
                    f[4].split(", ").filter { it.isNotEmpty() },
                    f[5],
                )
        }

    /**
     * Rows from the newest commit on, and how many lanes they need. @param here the branch the
     * project is on
     */
    fun build(commits: List<Commit>, s: BranchingScheme, here: String): Pair<List<GraphRow>, Int> =
        CommitGraphBuilder(commits, s, here).build()
}
