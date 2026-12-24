// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.frame

import androidx.compose.ui.unit.dp
import java.nio.file.Files
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes
import yuphy.desktop.ui.state.Bottom
import yuphy.desktop.ui.state.Panels
import yuphy.desktop.ui.state.Side

internal fun panelTests(b: Bench) {
    test("the left and bottom panels remember the selected tools independently") {
        val panels = Panels()
        same(Side.CHATS, panels.left)
        same(Bottom.TERMINAL, panels.bottom)
        panels.left = Side.FILES
        panels.bottom = Bottom.AGENTS
        panels.toggleLeft()
        yes(panels.left == null)
        same(Bottom.AGENTS, panels.bottom)
        panels.bottom = null
        panels.toggleLeft()
        same(Side.FILES, panels.left)
        yes(panels.bottom == null)
        same(Bottom.AGENTS, panels.lastBottom)
    }
    test("hiding the editor keeps the active tab and opening a file reveals it again") {
        val project = Files.createTempDirectory("panels")
        val file = Files.writeString(project.resolve("demo.kt"), "val n = 1")
        onUi {
            val w = b.workspace(project)
            try {
                val editor = w.editor
                yes(!editor.visible)
                editor.toggle()
                yes(editor.visible)
                editor.open(file)
                val tab = requireNotNull(editor.current)
                editor.toggle()
                yes(!editor.visible)
                editor.reload()
                yes(!editor.visible)
                same(tab, editor.current)
                editor.toggle()
                same(tab, editor.current)
                editor.toggle()
                editor.open(file)
                yes(editor.visible)
                same(1, editor.tabs.size)
                editor.close(tab)
                yes(!editor.visible)
            } finally {
                w.dispose()
            }
        }
    }
    test("resizing panels leaves space for chat and editor at small window sizes") {
        for (width in listOf(924, 1086, 1440, 1920)) {
            val room = width.dp - 52.dp
            val left = leftLimit(room, true)
            val remaining = room - left - 6.dp
            val right = rightLimit(remaining)
            yes(left >= LEFT_MIN && right >= RIGHT_MIN)
            yes(remaining - right - 6.dp >= 376.dp)
            yes(leftLimit(room, false) >= left)
        }
        for (height in listOf(490, 600, 820, 1180)) {
            val bottom = bottomLimit(height.dp)
            yes(bottom >= BOTTOM_MIN)
            yes(height.dp - bottom - 6.dp >= 350.dp)
        }
    }
}
