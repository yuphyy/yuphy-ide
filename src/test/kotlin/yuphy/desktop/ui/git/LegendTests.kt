// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.ui.unit.dp
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.domain.git.BranchRole
import yuphy.desktop.domain.git.Commit
import yuphy.desktop.domain.git.GraphRow
import yuphy.desktop.domain.git.GraphSegment
import yuphy.desktop.domain.git.RefLabel
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes

internal fun legendTests() {
    test("history keeps titles aligned and dates visible even with ten lanes") {
        for (width in listOf(280, 395, 475, 540, 620, 850)) for (lanes in listOf(1, 3, 10, 14)) {
            val columns = HistoryColumns(width.dp, lanes, false)
            yes(columns.subject >= 136.dp)
            yes(columns.date >= 60.dp)
            if (width < 470) same(0.dp, columns.refs)
            yes(columns.spacing * (lanes - 1) + 21.dp <= columns.graph)
        }
        yes(HistoryColumns(760.dp, 2, false).author > 0.dp)
        yes(HistoryColumns(760.dp, 2, false).hash > 0.dp)
    }
    test("Git Flow keeps the task number on a remote branch in front of unrelated labels") {
        val server = RefLabel("origin/feature/TASK-003", RefLabel.Type.SERVER, BranchRole.FEATURE)
        val other = RefLabel("archived", RefLabel.Type.LOCAL, BranchRole.OTHER)
        val row =
            GraphRow(
                Commit("demo", emptyList(), 0L, "", emptyList(), ""),
                1,
                BranchRole.FEATURE,
                listOf(other, server),
                emptyList(),
            )
        same(listOf(server, other), visibleRefs(row))
        same("feature/TASK-003", server.compactName())
        same("origin/feature/TASK-003", server.name)
        same(
            "fork/topic",
            RefLabel("fork/topic", RefLabel.Type.SERVER, BranchRole.OTHER).compactName(),
        )
        same(
            "origin/local",
            RefLabel("origin/local", RefLabel.Type.LOCAL, BranchRole.OTHER).compactName(),
        )
    }
    test("Git Flow searches title, author, refs and hash and preserves a single-line message") {
        val title = "An exceptionally long subject ".repeat(6)
        val row =
            GraphRow(
                Commit("abc456", emptyList(), 0L, "Даша", emptyList(), title),
                0,
                BranchRole.FEATURE,
                listOf(
                    RefLabel("feature/TASK-02", RefLabel.Type.HERE, BranchRole.FEATURE),
                    RefLabel("origin/feature/TASK-02", RefLabel.Type.SERVER, BranchRole.FEATURE),
                    RefLabel("v2.0", RefLabel.Type.TAG, BranchRole.OTHER),
                ),
                emptyList(),
            )
        for (word in
            listOf("long subject", "  даша", "TASK-02", "ABC4", "v2.0", "origin/feature")) yes(
            row.matches(word)
        )
        yes(!row.matches("unknown"))
        same(listOf("feature/TASK-02", "v2.0"), visibleRefs(row).map { it.name })
        same(title, GitFlow.CommitDetails("abc", title, emptyList(), "").message("other"))
        same(title, GitFlow.CommitDetails("abc", "", emptyList(), "").message(title))
    }
    test("Git Flow legend includes labels and crossing lines, ignoring tags") {
        val row =
            GraphRow(
                Commit("demo", emptyList(), 0L, "", emptyList(), ""),
                0,
                BranchRole.DEVELOP,
                listOf(
                    RefLabel("release/2", RefLabel.Type.LOCAL, BranchRole.RELEASE),
                    RefLabel("v1", RefLabel.Type.TAG, BranchRole.OTHER),
                ),
                listOf(GraphSegment(1, 1, GraphSegment.Way.PASS, BranchRole.FEATURE)),
            )
        same(
            setOf(BranchRole.DEVELOP, BranchRole.RELEASE, BranchRole.FEATURE),
            legendRoles(listOf(row)),
        )
    }
}
