// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes

internal fun recoveryHintTests() {
    test("a missing Git path gets a specific next step") {
        val empty =
            recoveryHint("git add: error: pathspec '.' did not match any file(s) known to git")!!
        yes("empty folder" in empty && "git init" !in empty)
        yes("relative" in recoveryHint("pathspec 'wrong.c'")!!)
        yes("connection" in recoveryHint("connection refused")!!)
    }
}
