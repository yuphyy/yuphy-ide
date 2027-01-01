// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.frame

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.MAC
import yuphy.desktop.ui.bb.UsageWindow
import yuphy.desktop.ui.chat.RequestEditor
import yuphy.desktop.ui.editor.UnsavedFiles
import yuphy.desktop.ui.git.BranchWatch
import yuphy.desktop.ui.git.BranchWindow
import yuphy.desktop.ui.kit.LocalAnimations
import yuphy.desktop.ui.kit.enterPanel
import yuphy.desktop.ui.settings.FeedbackWindow
import yuphy.desktop.ui.settings.SettingsDialog
import yuphy.desktop.ui.settings.SettingsDraft
import yuphy.desktop.ui.side.ProjectFileHint
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Bottom
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.state.SearchMode
import yuphy.desktop.ui.theme.Appearance
import yuphy.desktop.ui.theme.LocalPalette
import yuphy.desktop.ui.theme.Palette
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.colors

/** Everything inside the window. */
@Composable
fun Root(app: App, windowTheme: @Composable (Palette) -> Unit) {
    val s = app.settings
    val page = app.settingsPage
    val draft = if (page != null) remember { SettingsDraft(app) } else null
    val preview = draft?.settings ?: s
    CompositionLocalProvider(
        yuphy.desktop.ui.state.LocalMenus provides app.menus,
        LocalPalette provides
            remember(preview.theme, preview.customThemes, preview.themeColors) {
                Appearance.of(preview.theme).colors(preview)
            },
        LocalAnimations provides s.animations,
    ) {
        windowTheme(c)
        // a new language redraws everything
        key(s.language) {
            Box(Modifier.fillMaxSize().background(c.bg)) {
                val w = app.workspace
                Column(Modifier.fillMaxSize()) {
                    Header(app, w)
                    Box(
                        Modifier.weight(1f)
                            .fillMaxWidth()
                            .focusRequester(app.workFocus)
                            .focusGroup()
                            .enterPanel(w, horizontal = true)
                    ) {
                        if (w == null) Welcome(app) else key(w.project.key()) { WorkArea(app, w) }
                    }
                    StatusBar(app, w)
                }
                ProjectFileHint(app.fileDrag)
                if (w != null) RequestEditor(app, w)
                if (w != null) yuphy.desktop.ui.chat.AnalysisDialog(app, w)
                if (app.searchShown && w != null) SearchWindow(app, w)
                if (w != null && !w.talk) {
                    BranchWatch(app, w)
                    if (app.branchesShown) BranchWindow(app, w)
                }
                if (app.tasks.shown && w != null) yuphy.desktop.ui.tasks.TaskWindow(app, w)
                if (w?.scope?.taskId != null)
                    key(w) { yuphy.desktop.ui.tasks.TaskPageWindow(app, w) }
                if (w != null && app.sharing.owner === w)
                    yuphy.desktop.ui.tasks.SharedContextWindow(app, w)
                app.usageShown?.let { UsageWindow(app, it) }
                if (page != null && draft != null) SettingsDialog(app, page, draft)
                if (app.newProjectShown) NewProject(app)
                if (app.cloneShown) CloneWindow(app)
                if (app.feedbackShown) FeedbackWindow(app)
                UnsavedFiles(app.closing)
            }
        }
    }
}

/** Keys that work everywhere in the window. */
fun globalKey(app: App, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    if (e.key == Key.Escape) {
        if (app.menus.dismiss()) return true
        if (app.settingsPage != null && !app.feedbackShown && app.cancelSettings != null) {
            app.cancelSettings?.invoke()
            if (app.settingsPage == null) app.focusComposer()
            return true
        }
    }
    val command = if (MAC) e.isMetaPressed else e.isCtrlPressed
    app.workspace
        ?.analysis
        ?.takeIf { it.session != null && app.settingsPage == null }
        ?.let {
            if (e.key == Key.Escape) {
                if (it.busy) it.stop() else it.close()
                return true
            }
            return command && e.key !in listOf(Key.C, Key.V, Key.X, Key.A, Key.Z)
        }
    if (app.newProjectShown) return command && e.key !in listOf(Key.C, Key.V, Key.X, Key.A, Key.Z)
    app.workspace
        ?.taskPages
        ?.takeIf { it.shown }
        ?.let {
            if (e.key == Key.Escape) it.close()
            return e.key in listOf(Key.Escape, Key.Enter, Key.NumPadEnter) ||
                command && e.key !in listOf(Key.C, Key.V, Key.X, Key.A, Key.Z)
        }
    if (app.sharing.owner != null) {
        if (e.key == Key.Escape) app.sharing.close()
        return e.key != Key.C || !command
    }
    if (app.tasks.shown) {
        if (e.key == Key.Escape) app.tasks.close()
        return e.key == Key.Escape || command && e.key !in listOf(Key.C, Key.V, Key.X, Key.A, Key.Z)
    }
    if (app.fileDrag.file != null) {
        if (e.key == Key.Escape) app.fileDrag.cancel()
        return e.key == Key.Escape || command
    }
    if (app.closing.pending != null) {
        if (e.key == Key.Escape) app.closing.cancel()
        return e.key == Key.Escape || command
    }
    if (app.feedbackShown) {
        if (e.key != Key.Escape) return false
        app.feedbackShown = false
        if (app.settingsPage == null) app.focusComposer()
        return true
    }
    val answers = app.workspace?.answers
    if (answers?.editing != null && app.settingsPage == null) {
        if (e.key != Key.Escape) return false
        answers.cancelEdit()
        app.focusComposer()
        return true
    }
    if (e.key == Key.Escape) {
        if (app.searchShown) app.searchShown = false
        else if (app.usageShown != null) app.showUsage(null)
        else if (app.branchesShown) app.showBranches(false)
        else if (app.settingsPage != null) app.settingsPage = null
        else return app.workspace?.editor?.let(app::closeFind) == true
        app.focusComposer()
        return true
    }
    if (app.settingsPage != null) return false
    val w = app.workspace
    // On macOS Command+Tab belongs to the system. Control+Tab works on all platforms.
    if (e.key == Key.Tab && e.isCtrlPressed && !e.isMetaPressed && !e.isAltPressed) {
        if (app.searchShown || app.branchesShown || app.usageShown != null) return false
        return w?.editor?.cycle(backward = e.isShiftPressed) == true
    }
    if (!command) return false
    when (e.key) {
        Key.F -> {
            if (e.isAltPressed || app.branchesShown || app.usageShown != null) return false
            if (e.isShiftPressed) {
                if (w == null || w.talk) return false
                app.searchMode = SearchMode.CONTENT
                return true
            }
            if (app.searchShown) return false
            return w?.editor?.find() == true
        }
        Key.P,
        Key.K ->
            if (w != null) {
                if (app.branchesShown) app.showBranches(false)
                app.searchShown = app.searchMode != SearchMode.QUICK
            }
        Key.N ->
            if (w != null) {
                w.openChat(null)
                app.focusComposer()
            }
        Key.O -> app.ui { app.chooseProject() }
        Key.Comma -> app.settingsPage = Page.GENERAL
        Key.S -> {
            if (
                e.isAltPressed ||
                    e.isShiftPressed ||
                    app.searchShown ||
                    app.branchesShown ||
                    app.usageShown != null
            )
                return false
            val editor = w?.editor?.takeIf { it.visible } ?: return false
            val tab = editor.current as? Tab.OpenFile ?: return false
            if (tab.draft == null) return false
            editor.save(tab)
        }
        Key.W -> {
            val editor = w?.editor?.takeIf { it.visible } ?: return false
            app.closing.tab(w, editor.current ?: return false)
        }
        Key.L -> if (w != null && e.isShiftPressed) app.toggleLeftPanel() else return false
        Key.R -> if (w != null && e.isShiftPressed) app.toggleRightPanel(w) else return false
        Key.B ->
            if (app.talking || w == null) return false else app.showBranches(!app.branchesShown)
        Key.J -> if (app.talking) return false else app.toggleBottom(Bottom.TERMINAL)
        Key.G -> if (app.talking || w == null) return false else app.toggleBottom(Bottom.AGENTS)
        Key.One -> app.showTalk(true)
        Key.Two -> app.showTalk(false)
        else -> return false
    }
    return true
}

internal fun keyName(k: String) = if (MAC) "⌘$k" else "Ctrl+$k"

internal fun App.toggleLeftPanel() {
    if (side == null) side = panels.lastLeft else panels.toggleLeft()
    if (side == null) focusComposer()
}

internal fun App.toggleRightPanel(w: Workspace) {
    if (w.editor.visible && w.editor.current is Tab.Pulls)
        return w.editor.leavePulls(restore = true)
    w.editor.toggle()
    if (!w.editor.visible) focusComposer()
}
