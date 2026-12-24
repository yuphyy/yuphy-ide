// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.git.Branches
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Overlay
import yuphy.desktop.ui.kit.Sheet
import yuphy.desktop.ui.kit.silentClick
import yuphy.desktop.ui.state.App

/** Branches of the project. One field finds a branch or names a new one. */
@Composable
fun BranchWindow(app: App, w: Workspace) {
    app.live()
    val branches = w.branches
    val state = remember(w, app.settings) { BranchWindowState(app, w) }
    val keyboard = remember { FocusRequester() }
    val question = branches.question
    LaunchedEffect(state.entry, question) {
        if (question == null) runCatching { keyboard.requestFocus() }
    }
    LaunchedEffect(state.leaving, branches.doing) { state.closeWhenDone() }
    Overlay({ app.showBranches(false) }) {
        Sheet(Modifier.padding(top = 50.dp).width(680.dp).silentClick()) {
            if (question != null) BranchQuestionForm(w, question) { state.leaving = true }
            else {
                NameHeader(state, branches)
                Field(
                    state.text,
                    state::type,
                    Modifier.fillMaxWidth()
                        .focusRequester(keyboard)
                        .onPreviewKeyEvent(state::onKey),
                    hintFor(state),
                )
                BranchReport(app, w)
                FoundBranches(app, w, state)
            }
        }
    }
}

private fun hintFor(state: BranchWindowState): String =
    when {
        state.entry is NameEntry.Find ->
            tr("Find a branch or name a new one", "Найти ветку или назвать новую")
        state.entry is NameEntry.New && "{task}" in state.style.branch() ->
            tr("TASK-123 what it is for", "TASK-123 для чего она")
        else -> tr("A name", "Название")
    }

/** Says what the name in the field is for, when it is not only for the search. */
@Composable
private fun NameHeader(state: BranchWindowState, branches: Branches) {
    val now = state.entry
    if (now is NameEntry.Find) return
    Row(
        Modifier.padding(start = 9.dp, end = 4.dp, top = 3.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val from = if (now is NameEntry.New) (now.from?.name ?: branches.current?.name) else null
        Label(
            if (now is NameEntry.Rename)
                tr("A new name for ${now.branch.name}", "Новое имя для ${now.branch.name}")
            else if (from == null) tr("A new branch", "Новая ветка")
            else tr("A new branch from $from", "Новая ветка от $from"),
            Modifier.weight(1f),
            weight = FontWeight.SemiBold,
            lines = 1,
        )
        Action(tr("Back", "Назад"), Look.QUIET, small = true) { state.begin(NameEntry.Find) }
    }
}

@Composable
private fun FoundBranches(app: App, w: Workspace, state: BranchWindowState) {
    val branches = w.branches
    val now = state.entry
    if (now is NameEntry.Find && state.text.isBlank()) {
        val openPicture = {
            app.showBranches(false)
            w.showGitFlow()
        }
        ServerActions(branches, openPicture) { state.begin(NameEntry.New(null)) }
    }
    if (now is NameEntry.Rename) {
        val ready =
            state.text.isNotBlank() &&
                state.text.trim() != now.branch.name &&
                branches.doing == null
        Row(Modifier.padding(horizontal = 5.dp, vertical = 8.dp)) {
            Action(tr("Rename", "Переименовать"), Look.MAIN, enabled = ready) {
                state.rename(now.branch)
            }
        }
    } else {
        BranchList(
            app,
            branches,
            state.items,
            state.chosen,
            state::pick,
            state::go,
            { state.begin(NameEntry.New(it)) },
        ) {
            state.begin(NameEntry.Rename(it), it.name)
        }
    }
}
