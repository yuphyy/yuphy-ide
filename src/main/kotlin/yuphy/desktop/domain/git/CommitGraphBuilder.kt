// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

/** Finds a lane for every branch and the pieces of lines for every row. */
internal class CommitGraphBuilder(
    private val commits: List<Commit>,
    private val scheme: BranchingScheme,
    private val here: String,
) {
    /** One branch in the picture: a chain of commits by their first parents. */
    private class Chain(val role: BranchRole) {
        var top = Int.MAX_VALUE
        var bottom = -1
        var lane = -1

        fun cover(from: Int, to: Int) {
            top = minOf(top, from)
            bottom = maxOf(bottom, to)
        }
    }

    private val row: Map<String, Int> = commits.withIndex().associate { (i, c) -> c.hash to i }
    private val marks = commits.map(::marksOf)
    /** The chain every commit belongs to. */
    private val owner = arrayOfNulls<Chain>(commits.size)
    private val chains = ArrayList<Chain>()
    /**
     * Lines of merges that cannot go in the lane of the merged branch: by the row and the number of
     * the parent.
     */
    private val aside = HashMap<Pair<Int, Int>, Chain>()
    private val lanes = ArrayList<MutableList<Chain>>()
    private val segments = List(commits.size) { LinkedHashSet<GraphSegment>() }

    fun build(): Pair<List<GraphRow>, Int> {
        followBranches()
        followMerges()
        measureChains()
        chooseLanes()
        drawLines()
        return commits.mapIndexed { i, c ->
            GraphRow(c, ownerOf(i).lane, ownerOf(i).role, marks[i], segments[i].toList())
        } to lanes.size
    }

    private fun ownerOf(i: Int): Chain = owner[i]!!

    // ------------------------------------------------------- whose commits these are --

    /**
     * Gives the commits from this one down to the branch, until the ones that belong to somebody.
     */
    private fun walk(from: Int, role: BranchRole) {
        if (owner[from] != null) return
        val chain = Chain(role).also(chains::add)
        var i: Int? = from
        while (i != null && owner[i] == null) {
            owner[i] = chain
            i = commits[i].parents.firstOrNull()?.let(row::get)
        }
    }

    private fun walkFrom(fits: (RefLabel) -> Boolean, role: BranchRole) =
        marks.forEachIndexed { i, m -> if (m.any(fits)) walk(i, role) }

    /** The long branches first, their local names before the ones of a server. */
    private fun followBranches() {
        for (role in listOf(BranchRole.MAIN, BranchRole.DEVELOP)) for (type in
            listOf(RefLabel.Type.HERE, RefLabel.Type.LOCAL, RefLabel.Type.SERVER)) walkFrom(
            { it.kind == role && it.type == type },
            role,
        )
        for (role in
            listOf(
                BranchRole.RELEASE,
                BranchRole.HOTFIX,
                BranchRole.FEATURE,
                BranchRole.OTHER,
            )) walkFrom({ it.kind == role && it.type != RefLabel.Type.TAG }, role)
    }

    /** Branches that were merged and deleted are known only from the words of the merge. */
    private fun followMerges() =
        commits.forEachIndexed { i, c ->
            for (parent in c.parents.drop(1)) row[parent]?.let { walk(it, mergedRole(c.subject)) }
            if (owner[i] == null) walk(i, BranchRole.OTHER)
        }

    private fun mergedRole(subject: String): BranchRole =
        MERGED.find(subject)?.groupValues?.get(1)?.let { roleOf(it.removePrefix("origin/")) }
            ?: BranchRole.OTHER

    // --------------------------------------------------------------------- lanes --

    /**
     * A line of a merge goes in the lane of the branch that was merged, so its lane is busy from
     * the merge on. When that branch has newer commits, the line would seem to come from them, so
     * it gets a lane of its own.
     */
    private fun measureChains() =
        commits.forEachIndexed { i, c ->
            val own = ownerOf(i)
            own.cover(i, i)
            c.parents.forEachIndexed { n, parent ->
                val to = row[parent] ?: commits.size
                val far = if (n == 0) own else row[parent]?.let(::ownerOf) ?: own
                val busy = far !== own && (i + 1 until to).any { owner[it] === far }
                val chain =
                    if (busy)
                        Chain(far.role).also {
                            aside[i to n] = it
                            chains.add(it)
                        }
                    else far
                chain.cover(i, to)
            }
        }

    private fun chooseLanes() {
        val alone = aside.values.toSet()
        val long =
            chains.filter {
                (it.role == BranchRole.MAIN || it.role == BranchRole.DEVELOP) && it !in alone
            }
        val hasMain = long.any { it.role == BranchRole.MAIN }
        long.forEach { put(it, if (it.role != BranchRole.MAIN && hasMain) 1 else 0) }
        val from = if (long.isEmpty()) 0 else long.maxOf { it.lane } + 1
        chains.filter { it !in long }.sortedBy { it.top }.forEach { put(it, from) }
    }

    /** The first lane from [first] on that is free all the way. */
    private fun put(chain: Chain, first: Int) {
        var n = first
        while (
            n < lanes.size && lanes[n].any { it.top <= chain.bottom && chain.top <= it.bottom }
        ) n++
        while (lanes.size <= n) lanes.add(ArrayList())
        lanes[n].add(chain)
        chain.lane = n
    }

    // --------------------------------------------------------------------- lines --

    private fun drawLines() =
        commits.forEachIndexed { i, c ->
            val own = ownerOf(i)
            c.parents.forEachIndexed { n, parent ->
                val to = row[parent]
                val far = to?.let(::ownerOf)
                // down its own lane, and at the end to the parent
                if (n == 0) draw(i, to, own.lane, own.lane, far?.lane, own.role)
                // merged from what is not read, or from its own line, which is drawn already
                else if (far != null && far !== own)
                    draw(i, to, own.lane, (aside[i to n] ?: far).lane, far.lane, far.role)
            }
        }

    /**
     * A line from a row to another one through the lane [by]; without the end it goes to the last
     * row.
     */
    private fun draw(from: Int, to: Int?, start: Int, by: Int, end: Int?, role: BranchRole) {
        segments[from].add(GraphSegment(start, by, GraphSegment.Way.BOTTOM, role))
        for (r in from + 1 until (to ?: commits.size)) segments[r].add(
            GraphSegment(by, by, GraphSegment.Way.PASS, role)
        )
        if (to != null && end != null)
            segments[to].add(GraphSegment(by, end, GraphSegment.Way.TOP, role))
    }

    // -------------------------------------------------------------------- labels --

    private fun roleOf(name: String): BranchRole =
        when (name) {
            scheme.main -> BranchRole.MAIN
            scheme.develop -> BranchRole.DEVELOP
            else ->
                when (scheme.kind(name)) {
                    BranchKind.FEATURE,
                    BranchKind.BUGFIX -> BranchRole.FEATURE
                    BranchKind.RELEASE -> BranchRole.RELEASE
                    BranchKind.HOTFIX -> BranchRole.HOTFIX
                    null -> BranchRole.OTHER
                }
        }

    private fun marksOf(c: Commit): List<RefLabel> =
        c.refs
            .mapNotNull { ref ->
                val name = ref.removePrefix("HEAD -> ")
                val tag = name.removePrefix("tag: refs/tags/")
                val local = name.removePrefix("refs/heads/")
                val far = name.removePrefix("refs/remotes/")
                when {
                    tag != name -> RefLabel(tag, RefLabel.Type.TAG, BranchRole.OTHER)
                    local != name ->
                        RefLabel(
                            local,
                            if (name != ref || local == here) RefLabel.Type.HERE
                            else RefLabel.Type.LOCAL,
                            roleOf(local),
                        )
                    far != name ->
                        if (far.endsWith("/HEAD")) null
                        else RefLabel(far, RefLabel.Type.SERVER, roleOf(far.substringAfter('/')))
                    name == "HEAD" -> RefLabel("HEAD", RefLabel.Type.HERE, BranchRole.OTHER)
                    else -> null
                }
            }
            .sortedBy { it.type }

    private companion object {
        val MERGED =
            Regex(
                "^Merge (?:remote-tracking )?(?:branch|pull request #\\d+ from) '?(?:[^/\\s']+(?=/(?:feature|bugfix|release|hotfix)/)/)?([^\\s']+)'?"
            )
    }
}
