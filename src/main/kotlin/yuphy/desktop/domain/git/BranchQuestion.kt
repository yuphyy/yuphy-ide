// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

/** What the user has to decide before the work goes on. */
sealed class BranchQuestion {
    /**
     * Uncommitted changes do not let the program go to [target]. [create] is the name of a new
     * branch that begins there.
     */
    class Stuck(val target: Branch, val create: String?) : BranchQuestion()

    /** Both sides have commits of their own. */
    class Diverged(val upstream: String, val ahead: Int, val behind: Int) : BranchQuestion()

    class Push(
        val server: String,
        val branch: String,
        val commits: List<String>,
        val total: Int,
        val fresh: Boolean,
    ) : BranchQuestion()

    /** [lost] is how many commits no other branch has. */
    class Delete(val branch: Branch, val lost: Int) : BranchQuestion()

    class Abort(val what: String) : BranchQuestion()

    /**
     * [commits] is what the branch brings, [request] tells whether there is a server to ask for a
     * review on.
     */
    class Finish(val plan: FinishPlan, val commits: Int, val request: Boolean) : BranchQuestion()

    /**
     * What a finished branch has changed on other branches; [gone] is that branch when the server
     * still has it.
     */
    class Send(val server: String, val branches: List<String>, val tag: String, val gone: String) :
        BranchQuestion()

    companion object {
        /** So many commits are named before a push. */
        const val SHOWN = 12
    }
}
