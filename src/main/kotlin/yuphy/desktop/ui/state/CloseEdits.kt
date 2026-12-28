// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr

/** One prompt at a time, including files in a hidden panel or another open project. */
internal class CloseEdits(private val app: App) {
    class Prompt(
        val workspace: Workspace,
        val tab: Tab.OpenFile,
        val resume: (discard: Boolean) -> Unit,
    )

    var pending by mutableStateOf<Prompt?>(null)
        private set

    fun tab(workspace: Workspace, tab: Tab) {
        if (tab is Tab.OpenFile)
            request(listOf(workspace), setOf(tab)) { workspace.editor.close(tab) }
        else workspace.editor.close(tab)
    }

    fun tabs(workspace: Workspace, keep: Tab? = null) {
        val editor = workspace.editor
        if (keep != null && keep !in editor.tabs) return
        // A save can finish after another file has opened. Only close the original selection.
        val targets = editor.tabs.filterTo(linkedSetOf()) { it !== keep }
        request(listOf(workspace), targets) {
            targets.forEach(editor::close)
            // Saving or discarding a draft normally closes its comparison too.
            if (
                keep is Tab.Versions &&
                    keep.draftFile != null &&
                    keep.draftFile in targets &&
                    editor.tabs.none { it.key == keep.key }
            )
                editor.show(keep)
        }
    }

    fun view(workspace: Workspace, tab: Tab.OpenFile) {
        request(listOf(workspace), setOf(tab)) {
            if (tab.draft != null) workspace.editor.finishEditing(tab)
        }
    }

    fun request(projects: List<Workspace>, only: Set<Tab>? = null, finish: () -> Unit) {
        checkDrafts(projects, only, emptyMap(), finish)
    }

    private fun checkDrafts(
        projects: List<Workspace>,
        only: Set<Tab>?,
        discarded: Map<Tab.OpenFile, String>,
        finish: () -> Unit,
    ) {
        if (pending != null) return
        for (workspace in projects) {
            for (tab in workspace.editor.tabs.filterIsInstance<Tab.OpenFile>()) {
                if (only != null && tab !in only) continue
                val draft = tab.draft ?: continue
                if (draft.saving) {
                    app.flash(
                        tr("Wait for the file to finish saving.", "Дождитесь сохранения файла.")
                    )
                    return
                }
                if (draft.dirty && discarded[tab] != draft.text) {
                    val text = draft.text
                    pending =
                        Prompt(workspace, tab) { discard ->
                            val approved = if (discard) discarded + (tab to text) else discarded
                            checkDrafts(projects, only, approved, finish)
                        }
                    return
                }
            }
        }
        if (only == null) {
            for (workspace in projects) {
                if (!workspace.conversations.readyToClose()) {
                    if (app.workspace !== workspace)
                        workspace.scope.flash?.let { app.flash(workspace.displayName + " — " + it) }
                    return
                }
            }
        }
        // Cancel or a failed save in a later tab must not destroy an earlier draft.
        if (discarded.isNotEmpty())
            for (workspace in projects) {
                for (tab in workspace.editor.tabs.filterIsInstance<Tab.OpenFile>()) if (
                    tab in discarded
                )
                    workspace.editor.finishEditing(tab)
            }
        finish()
    }

    fun cancel() {
        pending = null
    }

    fun discard() {
        val prompt = pending ?: return
        pending = null
        prompt.resume(true)
    }

    fun save() {
        val prompt = pending ?: return
        pending = null
        val workspace = prompt.workspace
        workspace.editor.save(prompt.tab) { saved ->
            if (saved) prompt.resume(false)
            else {
                if (app.workspace !== workspace) app.openProject(workspace.base)
                workspace.editor.activate(prompt.tab)
            }
        }
    }
}
