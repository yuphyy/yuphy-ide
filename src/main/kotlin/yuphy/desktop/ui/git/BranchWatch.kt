// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.ui.state.App

/** "↑2 ↓1": commits that only this side has and commits that only the server has. */
fun arrows(ahead: Int, behind: Int): String =
    listOfNotNull(if (ahead > 0) "↑$ahead" else null, if (behind > 0) "↓$behind" else null)
        .joinToString(" ")

/**
 * Work with branches also begins outside the window: it opens when the user has to decide
 * something, otherwise a short message is enough.
 */
@Composable
fun BranchWatch(app: App, w: Workspace) {
    app.live()
    val b = w.branches
    // the picture of branches shows and asks everything itself
    val seen = w.editor.current is Tab.GitFlow
    LaunchedEffect(b.question, b.problem, b.done, app.branchesShown, seen) {
        if (app.branchesShown || seen) return@LaunchedEffect
        if (b.question != null || b.problem != null) app.showBranches(true)
        else
            b.done?.let {
                w.scope.flash(it)
                b.forget()
            }
    }
}
