// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes
import yuphy.engine.git.GitStyle

internal fun branchNameTests() {
    test("branches: task extraction agrees with the preview and respects the team's pattern") {
        val pattern = """\[(SHOP-\d+)\]"""
        val team = GitStyle("", "{type}/{task}", pattern, "", false, "")
        for (text in listOf("SHOP-004", "[SHOP-004]", "shop-004 cart")) {
            same("feature/SHOP-004", BranchNames.nameFor(text, team))
            yes(!BranchNames.lacksTask(text, team))
        }
        for (text in listOf("SHOP-", "PAY-004", "SHOP-004x", "fix")) {
            same("", BranchNames.nameFor(text, team))
            yes(BranchNames.lacksTask(text, team))
        }
        same("release/1.2", BranchNames.nameFor("release/1.2", team))
        val withSlug = GitStyle("", "{type}/{task}-{slug}", pattern, "", false, "")
        same("bugfix/SHOP-004-cart", BranchNames.nameFor("fix SHOP-004 cart", withSlug))
        same("feature/cart", BranchNames.nameFor("cart", withSlug))
        same("", BranchNames.nameFor("fix", withSlug))
        val description = GitStyle("", "{type}/{slug}", pattern, "", false, "")
        same("", BranchNames.nameFor("!?", description, BranchKind.FEATURE))
        same("feature/shop-004", BranchNames.nameFor("SHOP-004", description, BranchKind.FEATURE))
        val prefixOnly = GitStyle("", "{type}/", pattern, "", false, "")
        same("", BranchNames.nameFor("SHOP-004", prefixOnly, BranchKind.FEATURE))
    }
}
