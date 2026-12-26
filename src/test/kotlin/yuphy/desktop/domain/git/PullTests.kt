// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

import yuphy.desktop.testing.*

internal fun pullSample(number: Int = 9) =
    PullRequest(
        PullRevision(
            "owner/demo",
            number,
            "PR_$number",
            "fork/demo",
            "feature/new",
            "a".repeat(40),
            "main",
            "b".repeat(40),
        ),
        "Fix task",
        "dev",
        PullState.OPEN,
        "2026-02-01",
        "2026-02-02",
        2,
        4,
        2,
        listOf(PullCheck("unit", CheckState.PASSED)),
        "SUCCESS",
        true,
        "APPROVED",
        "MERGEABLE",
        "CLEAN",
        MergeMethod.entries,
    )

fun pullTests() {
    val p = pullSample()
    test("Pulls: accept exact GitHub SSH and HTTPS and refuse credentials and lookalikes") {
        for (remote in
            listOf(
                "https://github.com/Owner/Demo.git",
                "git@github.com:Owner/Demo.git",
                "ssh://git@github.com/Owner/Demo",
            )) same("owner/demo", PullRemote.github(remote))
        for (url in
            listOf(
                "https://github.com.fake/a/b",
                "http://github.com/a/b",
                "https://login@github.com/a/b",
                "git@github.com:foo/bar/sh",
                "https://github.com/a/..",
                "file:///github.com/a/b",
            )) same(null, PullRemote.github(url))
    }
    test(
        "Pulls: loaded filters distinguish state, task agent, author, branch, number, CI and readiness"
    ) {
        val other =
            pullSample(10)
                .copy(
                    state = PullState.DRAFT,
                    created = "2026-03-01",
                    updated = "2026-03-02",
                    checks = emptyList(),
                )
        val all = listOf(p, other)
        for (q in listOf("#9", "@dev", "Fix", "NEW", "main", "fork/")) yes(
            p in PullFilter(q).select(all)
        )
        same(listOf(other), PullFilter(state = PullState.DRAFT).select(all))
        same(listOf(p), PullFilter(ci = CheckState.PASSED).select(all))
        same(
            listOf(p),
            PullFilter(task = "model").select(all) { if (it == p) "Task A Model" else "Task B" },
        )
        same(p, PullFilter(order = PullOrder.READY).select(all).first())
        same(other, PullFilter(order = PullOrder.CREATED).select(all).first())
        same(other, PullFilter().select(all).first())
    }
    test("Pulls: missing checks, partial responses, queue, rules and reviews cannot appear ready") {
        same(null, p.blocker)
        for (check in CheckState.entries.filter { it != CheckState.PASSED }) yes(
            p.copy(checks = listOf(PullCheck("CI", check))).blocker != null
        )
        for (state in PullState.entries.filter { it != PullState.OPEN }) yes(
            p.copy(state = state).blocker != null
        )
        for (result in
            listOf(
                p.copy(methods = emptyList()),
                p.copy(checks = emptyList()),
                p.copy(checksComplete = false),
                p.copy(queued = true),
                p.copy(rollup = "PENDING"),
                p.copy(review = "REVIEW_REQUIRED"),
                p.copy(review = "CHANGES_REQUESTED"),
                p.copy(mergeable = "UNKNOWN"),
                p.copy(gate = "BLOCKED"),
                p.copy(gate = "BEHIND"),
                p.copy(gate = "DIRTY"),
            )) yes(result.blocker != null)
    }
    test("Pulls: comments target real right hand lines across hunks and deletions") {
        val patch = "@@ -8,2 +10,2 @@ f\n before\n-old\n+new\n@@ -27 +30 @@\n+after"
        same(
            listOf(0, 10, 0, 11, 0, 30),
            PullFile("file", "modified", patch).lines().map { it.first },
        )
    }
}
