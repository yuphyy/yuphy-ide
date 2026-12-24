// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Card
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Tick
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c

/** What the work has taught: goes into AGENTS.md only when the user agrees. */
@Composable
internal fun MemoryCard(app: App, w: Workspace, m: Message) {
    app.live()
    val file = m.memoryFile
    if (m.memoryState == "declined") return
    if (m.memoryState == "saved") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Note(
                tr(
                    "Written to $file: every agent will read it.",
                    "Записано в $file: это прочитают все агенты.",
                )
            )
            Action(tr("Open the file", "Открыть файл"), Look.QUIET, small = true) {
                w.editor.open(w.base.resolve(file))
            }
        }
        return
    }
    val notes = m.memory.toList()
    val some = notes.any { it.on }
    Card(c.line) {
        Label(
            tr("Remember this for the project?", "Запомнить для проекта?"),
            weight = FontWeight.SemiBold,
        )
        Note(
            tr(
                "Goes to $file. All agents read it before every task, so keep only what is true and will be of use.",
                "Попадёт в $file. Его читают все агенты перед каждой задачей, поэтому оставьте только верное и полезное.",
            )
        )
        for (n in notes) {
            val on = n.on
            Tick(
                on,
                if (n.outdated) tr("Remove, it is outdated: ", "Убрать, устарело: ") + n.text
                else n.text,
            ) {
                w.memory.toggle(n)
            }
        }
        WrapRow {
            Action(tr("Write down", "Записать"), Look.MAIN, enabled = some) { w.memory.write(m) }
            Action(tr("No need", "Не нужно")) { w.memory.decline(m) }
        }
    }
}
