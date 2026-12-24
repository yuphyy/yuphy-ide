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
    class Prompt(val workspace: Workspace, val tab: Tab.OpenFile, val resume: () -> Unit)

    var pending by mutableStateOf<Prompt?>(null)
        private set

    fun tab(workspace: Workspace, tab: Tab) {
        if (tab is Tab.OpenFile) request(listOf(workspace), tab) { workspace.editor.close(tab) }
        else workspace.editor.close(tab)
    }

    fun view(workspace: Workspace, tab: Tab.OpenFile) {
        request(listOf(workspace), tab) {
            if (tab.draft != null) workspace.editor.finishEditing(tab)
        }
    }

    fun request(projects: List<Workspace>, only: Tab.OpenFile? = null, finish: () -> Unit) {
        if (pending != null) return
        for (workspace in projects) {
            for (tab in workspace.editor.tabs.filterIsInstance<Tab.OpenFile>()) {
                if (only != null && tab !== only) continue
                val draft = tab.draft ?: continue
                if (draft.saving) {
                    app.flash(
                        tr("Wait for the file to finish saving.", "Дождитесь сохранения файла.")
                    )
                    return
                }
                if (draft.dirty) {
                    pending = Prompt(workspace, tab) { request(projects, only, finish) }
                    return
                }
            }
        }
        finish()
    }

    fun cancel() {
        pending = null
    }

    fun discard() {
        val prompt = pending ?: return
        pending = null
        prompt.workspace.editor.finishEditing(prompt.tab)
        prompt.resume()
    }

    fun save() {
        val prompt = pending ?: return
        pending = null
        val workspace = prompt.workspace
        workspace.editor.save(prompt.tab) { saved ->
            if (saved) prompt.resume()
            else {
                if (app.workspace !== workspace) app.openProject(workspace.base)
                workspace.editor.activate(prompt.tab)
            }
        }
    }
}
