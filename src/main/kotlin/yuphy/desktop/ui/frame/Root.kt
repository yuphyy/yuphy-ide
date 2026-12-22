package yuphy.desktop.ui.frame

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import yuphy.desktop.common.MAC
import yuphy.desktop.ui.bb.UsageWindow
import yuphy.desktop.ui.git.BranchWatch
import yuphy.desktop.ui.git.BranchWindow
import yuphy.desktop.ui.settings.SettingsDialog
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Bottom
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.theme.DARK
import yuphy.desktop.ui.theme.LIGHT
import yuphy.desktop.ui.theme.LocalPalette
import yuphy.desktop.ui.theme.c

/** Everything inside the window. */
@Composable
fun Root(app: App) {
    val s = app.settings
    CompositionLocalProvider(LocalPalette provides if (s.theme == "light") LIGHT else DARK) {
        // a new language redraws everything
        key(s.language) {
            Box(Modifier.fillMaxSize().background(c.bg)) {
                val w = app.workspace
                Column(Modifier.fillMaxSize()) {
                    Header(app, w)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (w == null) Welcome(app) else key(w.project.key()) { WorkArea(app, w) }
                    }
                    StatusBar(app, w)
                }
                if (app.searchShown && w != null) SearchWindow(app, w)
                if (w != null && !w.talk) {
                    BranchWatch(app, w)
                    if (app.branchesShown) BranchWindow(app, w)
                }
                app.usageShown?.let { UsageWindow(app, it) }
                val page = app.settingsPage
                if (page != null) SettingsDialog(app, page)
            }
        }
    }
}

/** Keys that work everywhere in the window. */
fun globalKey(app: App, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    val command = if (MAC) e.isMetaPressed else e.isCtrlPressed
    if (e.key == Key.Escape) {
        if (app.searchShown) app.searchShown = false
        else if (app.usageShown != null) app.showUsage(null)
        else if (app.branchesShown) app.showBranches(false)
        else if (app.settingsPage != null) app.settingsPage = null else return false
        app.focusComposer()
        return true
    }
    if (!command || app.settingsPage != null) return false
    val w = app.workspace
    when (e.key) {
        Key.P,
        Key.K ->
            if (w != null) {
                if (app.branchesShown) app.showBranches(false)
                app.searchShown = !app.searchShown
            }
        Key.N ->
            if (w != null) {
                w.openChat(null)
                app.focusComposer()
            }
        Key.O -> app.ui { app.chooseProject() }
        Key.Comma -> app.settingsPage = Page.GENERAL
        Key.W -> w?.editor?.current?.let(w.editor::close) ?: return false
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
