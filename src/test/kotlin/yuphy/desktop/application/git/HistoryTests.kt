// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import yuphy.desktop.testing.*

internal fun historyTests(b: Bench) {
    test("git flow: resolve a branch, tag and old hash without switching or changing files") {
        val folder = Files.createTempDirectory("history")
        fun git(vararg args: String) = sh(folder, "git", *args).trim()
        git("init", "-q", "-b", "main")
        git("commit", "--allow-empty", "-qm", "initial")
        val first = git("rev-parse", "HEAD")
        git("tag", "-a", "snapshot", "-m", "saved")
        git("branch", "feature/SHOP-4")
        git("update-ref", "refs/remotes/origin/feature/SHOP-4", first)
        git("commit", "--allow-empty", "-qm", "next")
        val tip = git("rev-parse", "HEAD")
        Files.writeString(folder.resolve("unsaved.txt"), "draft")
        val reader = GitFlowReader(BranchCommands(b.services, folder))
        val state = reader.read(1)
        same(tip, state.rows.single().commit.hash)
        yes(state.more)
        for (target in
            listOf(
                "refs/heads/feature/SHOP-4",
                "refs/remotes/origin/feature/SHOP-4",
                "refs/tags/snapshot",
                first,
                first.take(8),
            )) same(first, reader.resolve(state, target))
        same(tip, reader.resolve(state, "HEAD"))
        val older = reader.history(state.scheme, state.branch, 2, first)
        same(first, older.rows.single().commit.hash)
        yes(!older.more)
        for (bad in listOf("--help", "HEAD~1", "refs/heads/missing", "abc", "main:path")) yes(
            runCatching { reader.resolve(state, bad) }.isFailure
        )
        same("main", git("branch", "--show-current"))
        same(tip, git("rev-parse", "HEAD"))
        same("draft", Files.readString(folder.resolve("unsaved.txt")))
    }
}
