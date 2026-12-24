// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Attachment
import yuphy.desktop.domain.chat.Chat
import yuphy.engine.AgentEngine
import yuphy.engine.api.ProjectInfo

/**
 * Files of a message: the ones from elsewhere are copied to the folder of the chat, and the agent
 * is told where all of them are. Slow.
 */
internal class AttachedFiles(private val engine: AgentEngine, private val project: ProjectInfo) {
    fun forModel(chat: Chat, files: List<Attachment>): String =
        describe(files) { f ->
            val copy = engine.attach(project, chat.id, f.path)
            val place =
                if (copy.ofProject())
                    "`${copy.name()}` (" + tr("file of the project", "файл проекта")
                else "${copy.path()} (" + tr("in the folder of the chat", "в папке чата")
            place + lines(f) + ")"
        }

    /** Files from elsewhere are in the folder of the chat then and go along with the question. */
    fun forBb(chat: Chat, files: List<Attachment>, mirror: Boolean): String =
        describe(files) { f ->
            val copy = engine.attach(project, chat.id, f.path)
            "`${copy.name()}`" +
                (if (copy.ofProject() && mirror) tr(" (file of the project)", " (файл проекта)")
                else "") +
                lines(f)
        }

    private fun describe(files: List<Attachment>, one: (Attachment) -> String): String =
        if (files.isEmpty()) ""
        else
            tr("Attached files: ", "Прикреплённые файлы: ") +
                files.joinToString(", ", transform = one) +
                "\n\n"

    private fun lines(f: Attachment): String =
        if (f.from <= 0) ""
        else if (f.from == f.to) tr(", line ${f.from}", ", строка ${f.from}")
        else tr(", lines ${f.from}–${f.to}", ", строки ${f.from}–${f.to}")
}
