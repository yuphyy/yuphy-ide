// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Attachment
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.PendingMessage
import yuphy.engine.AgentEngine
import yuphy.engine.api.ProjectInfo
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.material.MaterialWork
import yuphy.engine.material.SourceRef

internal class AttachmentFailure(message: String) : java.io.IOException(message)

/** Only display names enter the prompt. References live for this one answer. */
internal class AttachedFiles(private val engine: AgentEngine, private val project: ProjectInfo) {
    class Prepared(val names: String, val links: List<SourceRef.Link>)

    fun prepare(
        chat: Chat,
        sent: PendingMessage,
        recipient: String,
        cancel: Cancel,
        bb: Boolean = false,
        mirror: Boolean = false,
    ): Prepared {
        val files = sent.again?.attachments ?: sent.files
        val earlier = sent.again
        if (files.isEmpty()) {
            if (earlier != null && earlier.files.isNotEmpty())
                throw AttachmentFailure(
                    tr(
                        "Select the attachments again before retrying.",
                        "Перед повтором выберите вложения заново.",
                    )
                )
            return Prepared(earlier?.pre.orEmpty(), emptyList())
        }
        val work = MaterialWork()
        val links = mutableListOf<SourceRef.Link>()
        val names =
            files.joinToString(", ") { f ->
                if (
                    bb &&
                        !f.folder &&
                        f.path.startsWith(project.base()) &&
                        !yuphy.desktop.application.FolderRules(project.base()).accept(f.path)
                )
                    throw AttachmentFailure(
                        tr("This path is excluded from sharing.", "Этот путь исключён из передачи.")
                    )
                val copy =
                    engine.attach(
                        project,
                        chat.id,
                        f.path,
                        f.stamp,
                        f.from,
                        f.to,
                        recipient,
                        work,
                        cancel,
                    )
                copy.link()?.let { links.add(it) }
                val name = Secrecy.mask(copy.name()).replace(Regex("[\u0000-\u001f`]"), "_")
                when {
                    bb ->
                        "`$name`" +
                            (if (copy.ofProject() && mirror)
                                tr(" (file of the project)", " (файл проекта)")
                            else "") +
                            lines(f)
                    copy.ofProject() ->
                        "`$name` (" + tr("file of the project", "файл проекта") + lines(f) + ")"
                    else ->
                        "`@chat/$name` (" + tr("in the folder of the chat", "в папке чата") + ")"
                }
            }
        cancel.check()
        return Prepared(tr("Attached files: ", "Прикреплённые файлы: ") + names + "\n\n", links)
    }

    private fun lines(f: Attachment): String =
        if (f.from <= 0) ""
        else if (f.from == f.to) tr(", line " + f.from, ", строка " + f.from)
        else tr(", lines " + f.from + "–" + f.to, ", строки " + f.from + "–" + f.to)
}
