// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import yuphy.desktop.domain.git.BranchRole
import yuphy.desktop.domain.git.RefLabel
import yuphy.desktop.testing.*

internal fun historyNavigationTests() {
    test("history: jump prefers exact refs and keeps local, remote and tag distinct") {
        val refs =
            listOf(
                "refs/heads/feature/SHOP-41",
                "refs/heads/feature/SHOP-4",
                "refs/remotes/origin/feature/SHOP-4",
                "refs/tags/feature/SHOP-4",
            )
        same("HEAD", destinations(refs, "").first().ref)
        same(refs[1], destinations(refs, "feature/SHOP-4").first().ref)
        same(4, destinations(refs, "shop-4").size)
        same("abc1234", destinations(refs, " ABC1234 ").single().ref)
        yes(destinations(refs, "--help").isEmpty())
        for ((type, ref) in
            listOf(
                RefLabel.Type.LOCAL to refs[1],
                RefLabel.Type.SERVER to refs[2],
                RefLabel.Type.TAG to refs[3],
            )) {
            val name = HistoryTarget(ref).name
            same(ref, RefLabel(name, type, BranchRole.FEATURE).reference())
        }
    }
    test("history: back, forward and a different path from a merge") {
        val trail = HistoryTrail()
        trail.visit("merge")
        trail.visit("left")
        trail.visit("left")
        same("merge", trail.target(-1))
        trail.move(-1)
        same(null, trail.target(-1))
        same("left", trail.target(1))
        trail.move(1)
        same("merge", trail.target(-1))
        trail.move(-1)
        trail.visit("right")
        same(null, trail.target(1))
        same("merge", trail.target(-1))
    }
}
