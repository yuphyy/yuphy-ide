// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.AccessTarget
import yuphy.desktop.domain.chat.Attachment
import yuphy.desktop.domain.chat.PendingMessage
import yuphy.engine.Attachments

/** The message the user is writing. */
class MessageDraft(private val scope: ProjectScope) {
    internal var onTextChange: () -> Unit = {}
    var text = ""
        set(value) {
            if (field == value) return
            field = value
            onTextChange()
        }

    /** Grows when the text is replaced by the program: the field must show it. */
    var version = 0
        private set

    private val attached = ArrayList<Attachment>()
    val files: List<Attachment>
        get() = attached

    fun replace(words: String) {
        text = words
        version++
        scope.changed()
    }

    fun quote(fragment: String) {
        if (fragment.isBlank()) return
        val lines = fragment.lineSequence().joinToString("\n") { "> $it" }
        val before = if (text.isEmpty() || text.endsWith("\n\n")) text else text + "\n\n"
        replace(before + lines + "\n\n")
    }

    fun attach(paths: List<Path>, from: Int = 0, to: Int = 0) {
        val offers = Attachments.offer(scope.project, paths)
        if (offers.isEmpty() && paths.isNotEmpty())
            scope.flash(
                tr(
                    "A folder outside the project cannot be attached: add the files from it.",
                    "Папку вне проекта прикрепить нельзя: добавьте файлы из неё.",
                )
            )
        offers.forEach { add(Attachment(it.path(), it.name(), it.folder(), from, to, it.stamp())) }
        scope.changed()
    }

    private fun add(file: Attachment) {
        if (file !in attached) attached.add(file)
    }

    internal val inWorktree
        get() = scope.taskId != null

    internal fun describe(file: Attachment, preview: Boolean, show: (AttachmentInfo) -> Unit) {
        if (file !in attached) return
        scope.execute {
            val info = attachmentInfo(file, preview)
            scope.ui { if (attached.any { it === file }) show(info) }
        }
    }

    fun detach(file: Attachment) {
        attached.remove(file)
        scope.changed()
    }

    // A review can take the user to another chat. Keep each draft locally, without any grant.
    private data class Saved(val words: String, val files: List<Attachment>)

    private val saved = mutableMapOf<String?, Saved>()

    internal fun words(current: String?): Map<String, String> = buildMap {
        saved.forEach { (id, draft) ->
            if (draft.words.isNotEmpty()) put(id.orEmpty(), draft.words)
        }
        if (text.isNotEmpty() || scope.taskId != null) put(current.orEmpty(), text)
    }

    internal fun restore(words: Map<String, String>, current: String?) {
        words.forEach { (id, value) ->
            if (id == current.orEmpty()) replace(value)
            else saved[id.ifEmpty { null }] = Saved(value, emptyList())
        }
    }

    internal fun switchChat(from: String?, to: String?) {
        if (from == to) return
        if (text.isNotEmpty() || attached.isNotEmpty()) saved[from] = Saved(text, attached.toList())
        val next = saved.remove(to)
        attached.clear()
        if (next != null) attached.addAll(next.files)
        replace(next?.words.orEmpty())
    }

    internal fun forget(chat: String) {
        saved.remove(chat)
    }

    /** The message goes away with its files. */
    fun take(words: String, grant: AccessTarget? = null): PendingMessage {
        val message = PendingMessage(words, attached.toList(), fullOnce = grant)
        attached.clear()
        text = ""
        version++
        return message
    }

    /** Messages that were not sent come back before what is being written. */
    fun putBack(messages: List<PendingMessage>) {
        messages.flatMap { it.files }.forEach(::add)
        replace((messages.map { it.text } + text).filter { it.isNotBlank() }.joinToString("\n\n"))
    }
}
