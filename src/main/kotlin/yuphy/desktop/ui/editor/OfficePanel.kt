// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.sun.jna.Native
import java.awt.BorderLayout
import java.awt.Canvas
import java.awt.Color
import java.awt.EventQueue
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.util.concurrent.ArrayBlockingQueue
import javax.swing.JPanel
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.port.OriginalPreview
import yuphy.desktop.application.port.PreviewHost
import yuphy.desktop.ui.theme.c

@Composable
internal fun ColumnScope.OfficePanel(
    scope: ProjectScope,
    source: OriginalPreview.Office,
    covered: Boolean,
    unavailable: () -> Unit,
) {
    val background = c.bg
    val panel =
        remember(source) {
            val canvas = OfficeCanvas(scope, source, unavailable)
            JPanel(BorderLayout()).apply { add(canvas, BorderLayout.CENTER) }
        }
    // A heavyweight child window would otherwise draw on top of Compose dialogs.
    Box(Modifier.weight(1f).fillMaxWidth()) {
        SwingPanel(
            factory = { panel },
            modifier = if (covered) Modifier.size(0.dp) else Modifier.fillMaxSize(),
            update = {
                it.background = Color(background.toArgb(), true)
                it.getComponent(0).background = it.background
                it.isVisible = !covered
            },
        )
    }
}

private class OfficeCanvas(
    private val scope: ProjectScope,
    private val source: OriginalPreview.Office,
    private val unavailable: () -> Unit,
) : Canvas() {
    private var session: Host? = null

    init {
        addComponentListener(
            object : ComponentAdapter() {
                override fun componentResized(event: ComponentEvent) = showDocument()

                override fun componentShown(event: ComponentEvent) = showDocument()
            }
        )
    }

    override fun addNotify() {
        super.addNotify()
        EventQueue.invokeLater { showDocument() }
    }

    override fun removeNotify() {
        session?.close()
        session = null
        super.removeNotify()
    }

    private fun showDocument() {
        if (!isDisplayable || width == 0 || height == 0 || scope.disposed) return
        session?.let {
            it.resize()
            return
        }
        val handle = Native.getComponentID(this)
        val host = Host()
        session = host
        fun failed() {
            if (session === host && !host.closed) {
                host.close()
                unavailable()
            }
        }
        val deadline = scope.later(START_TIMEOUT) { if (!host.started) failed() }
        scope.background({ failed() }) {
            try {
                if (!host.closed) source.show(handle, host)
                if (!host.closed) scope.ui { failed() }
            } finally {
                deadline?.cancel(false)
            }
        }
    }

    // All COM calls, including resize and release, must run in the same apartment.
    private class Host : PreviewHost {
        private val changes = ArrayBlockingQueue<Unit>(1)
        @Volatile
        override var closed = false
            private set

        @Volatile
        var started = false
            private set

        override fun ready() {
            started = true
        }

        fun resize() {
            changes.offer(Unit)
        }

        fun close() {
            closed = true
            resize()
        }

        override fun waitForResize(): Boolean {
            if (!closed) changes.take()
            return !closed
        }
    }

    private companion object {
        const val START_TIMEOUT = 20_000L
    }
}
