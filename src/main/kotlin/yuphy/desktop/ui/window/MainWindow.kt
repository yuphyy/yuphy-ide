// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.window

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.Taskbar
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import javax.swing.JFrame
import javax.swing.Timer
import kotlin.math.min
import kotlin.system.exitProcess
import kotlinx.coroutines.delay
import yuphy.desktop.common.MAC
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.projectPath
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.ui.frame.Root
import yuphy.desktop.ui.frame.globalKey
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.windowIcons
import yuphy.engine.common.Product

/**
 * What the window begins with.
 *
 * @param check closes the program a little later: the window has opened, and that is all one wanted
 *   to know
 */
class WindowStart(val folder: String?, val chat: Boolean, val check: Boolean)

/**
 * Shows the window until the user closes it.
 *
 * @param request what a second start of the program asks for: a folder, "::chat" or an empty
 *   string; null when nobody asks
 */
fun showWindow(app: App, start: WindowStart, request: () -> String?) {
    val folder = start.folder ?: app.settings.recent.firstOrNull()
    application {
        val state =
            rememberWindowState(
                position = WindowPosition(Alignment.Center),
                size = sizeFor(app.settings),
            )
        Window(
            onCloseRequest = {
                app.closing.request(app.projects) {
                    if (state.placement == WindowPlacement.Floating)
                        app.update {
                            it.copy(
                                width = state.size.width.value.toInt(),
                                height = state.size.height.value.toInt(),
                            )
                        }
                    app.stop()
                    exitApplication()
                }
            },
            state = state,
            title = titleFor(app),
            onPreviewKeyEvent = { globalKey(app, it) },
        ) {
            LaunchedEffect(Unit) {
                app.window = window
                prepare(app, window)
                if (start.chat) app.showTalk(true)
                folder?.let(::projectPath)?.takeIf(app.services.projects::exists)?.let {
                    app.openProject(it, show = start.folder != null)
                }
                Timer(500) { request()?.let { answer(app, window, it) } }.start()
                if (start.check) {
                    delay(4000)
                    println("${Product.NAME}: the window has opened")
                    app.stop()
                    exitProcess(0)
                }
            }
            Root(app) { palette ->
                LaunchedEffect(palette.panel, palette.accent) {
                    val icons = windowIcons(palette)
                    window.iconImages = icons
                    if (MAC && Taskbar.isTaskbarSupported()) {
                        val bar = Taskbar.getTaskbar()
                        if (bar.isSupported(Taskbar.Feature.ICON_IMAGE))
                            bar.iconImage = icons.last()
                    }
                }
                if (WINDOWS)
                    LaunchedEffect(palette.dark, palette.bg, palette.ink) {
                        // Right after launch the window may not have its native handle yet.
                        repeat(3) {
                            WindowsCaption.paint(window.windowHandle, palette)
                            delay(300)
                        }
                    }
            }
        }
    }
}

/** The size of the last time, but not larger than the screen without its panels. */
private fun sizeFor(settings: Settings): DpSize {
    val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    return DpSize(min(settings.width, screen.width).dp, min(settings.height, screen.height).dp)
}

private fun titleFor(app: App): String {
    val project = if (app.talking) null else app.project?.project?.name()
    return if (project == null) Product.NAME else "$project – ${Product.NAME}"
}

private fun prepare(app: App, window: JFrame) {
    window.minimumSize = Dimension(940, 600)
    window.addWindowFocusListener(
        object : WindowFocusListener {
            override fun windowGainedFocus(e: WindowEvent) = app.windowActivated()

            override fun windowLostFocus(e: WindowEvent) {}
        }
    )
    // the content goes up to the top of the window, as in programs of the system
    if (MAC)
        with(window.rootPane) {
            putClientProperty("apple.awt.fullWindowContent", true)
            putClientProperty("apple.awt.transparentTitleBar", true)
            putClientProperty("apple.awt.windowTitleVisible", false)
        }
}

private fun answer(app: App, window: Frame, request: String) {
    if (request == CHAT) app.showTalk(true)
    else if (request.isNotEmpty()) projectPath(request)?.let { app.openProject(it) }
    if (window.extendedState and Frame.ICONIFIED != 0)
        window.extendedState = window.extendedState and Frame.ICONIFIED.inv()
    window.toFront()
    window.requestFocus()
}

/** Asks for an ordinary chat instead of a folder. */
const val CHAT = "::chat"
