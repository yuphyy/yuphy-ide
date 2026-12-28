// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.io.IOException
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.DelegationProtocol
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.settings.Settings
import yuphy.engine.common.Secrecy
import yuphy.engine.document.content.Markdown
import yuphy.engine.document.content.MarkdownParser
import yuphy.engine.document.pdf.PdfDocuments

internal enum class ChatFormat(val ending: String) {
    MARKDOWN(".md"),
    PDF(".pdf"),
}

/**
 * Only immutable display text crosses to the background. No tools, reasoning or attachment paths.
 */
internal class ChatExport(private val scope: ProjectScope) {
    fun save(chat: Chat, format: ChatFormat, saveAs: (String) -> Path?) {
        val title = chat.title
        val entries = chat.messages.flatMap(::display)
        val app = scope.services
        val settings = app.settings.value
        scope.background {
            // Never pass a key to the file chooser, even as part of a suggested name.
            val keys = app.configuredSecrets(settings)
            fun mask(text: String) = keys.fold(text) { safe, key -> Secrecy.mask(safe, key) }
            val masker = Secrecy.Masker()
            val transcript =
                Transcript(
                    Secrecy.mask(mask(title)).ifBlank { tr("Chat", "Чат") },
                    entries.map { entry ->
                        val visible =
                            if (entry.answer) DelegationProtocol.hide(entry.text) else entry.text
                        entry.copy(text = mask(masker.mask(visible)).trimEnd())
                    },
                )
            scope.ui { choose(transcript, format, saveAs) }
        }
    }

    private fun choose(transcript: Transcript, format: ChatFormat, saveAs: (String) -> Path?) {
        val name =
            transcript.title.replace(Regex("""[^\p{L}\p{N} _-]+"""), " ").trim().clipLabel(60)
        val label = tr("Chat", "Чат") + if (name.isBlank()) "" else " - $name"
        val choice = saveAs(label + format.ending) ?: return
        val selected = choice.fileName?.toString()
        if (selected.isNullOrBlank() || selected == "." || selected == "..") {
            scope.flash(tr("Choose a file name.", "Выберите имя файла."))
            return
        }
        val destination =
            if (selected.endsWith(format.ending, true)) choice
            else choice.resolveSibling(selected + format.ending)
        scope.background {
            val notes = mutableListOf<String>()
            val bytes =
                when (format) {
                    ChatFormat.MARKDOWN -> transcript.markdown().toByteArray()
                    ChatFormat.PDF -> transcript.pdf(notes)
                }
            scope.services.editorStorage.saveDocument(destination, bytes)
            val saved = destination.fileName
            scope.ui {
                scope.flash(
                    if (notes.isEmpty()) tr("Chat saved to $saved", "Чат сохранён в «$saved»")
                    else
                        tr(
                            "Saved $saved. Some characters or pictures were omitted. For the text, export to Markdown.",
                            "Сохранён «$saved». Часть символов или изображений пропущена. Для сохранения текста выберите Markdown.",
                        )
                )
            }
        }
    }

    private fun display(message: Message): List<Entry> = buildList {
        val you = tr("You", "Вы")
        val agent = tr("Assistant", "Ассистент")
        val speaker = if (message.byAgent) agent else you
        if (message.role == Message.USER) add(Entry(you, message.text))
        if (message.byAgent) {
            // A streaming boundary can fall in the middle of a private block or a secret.
            val text = StringBuilder()
            fun flush() {
                if (text.isNotEmpty()) add(Entry(agent, text.toString(), answer = true))
                text.clear()
            }
            for (part in message.parts) when (part.type) {
                "text" -> text.append(part.text)
                "guidance" -> {
                    flush()
                    add(Entry(you, part.text))
                }
                else -> if (text.isNotEmpty() && text.last() != '\n') text.append('\n')
            }
            flush()
            if (message.error != null) add(Entry(agent, tr("Reply failed", "Ошибка ответа")))
            else if (message.stopped) add(Entry(agent, tr("Stopped", "Ответ остановлен")))
            else if (!message.done) add(Entry(agent, tr("In progress", "Ответ ещё не завершён")))
        }
        val names =
            (message.files + message.made.map { it.name }).map {
                it.substringAfterLast('/').substringAfterLast('\\')
            }
        if (names.isNotEmpty())
            add(Entry(speaker, tr("Files", "Файлы") + " — " + names.joinToString()))
    }

    private data class Entry(val speaker: String, val text: String, val answer: Boolean = false)

    private class Transcript(val title: String, val entries: List<Entry>) {
        private fun sections(emit: (String, String) -> Unit) {
            var previous = ""
            for (entry in entries) {
                if (entry.text.isBlank()) continue
                emit(if (entry.speaker == previous) "" else entry.speaker, entry.text)
                previous = entry.speaker
            }
        }

        fun markdown() = buildString {
            appendLine("# " + safeLine(title.replace(Regex("\\s+"), " ")))
            sections { speaker, body ->
                if (speaker.isNotEmpty()) appendLine().appendLine("## $speaker")
                appendLine()
                // Keep unfinished code fences inside one quoted message.
                var fence = ""
                for (line in body.lineSequence()) {
                    val value = line.trimStart()
                    if (fence.isNotEmpty()) {
                        appendLine("> " + line)
                        if (value.startsWith(fence) && value.trimEnd().all { it == fence.first() })
                            fence = ""
                    } else {
                        appendLine("> " + safeLine(line))
                        val marker = value.firstOrNull()
                        if (marker == '`' || marker == '~') {
                            val prefix = value.takeWhile { it == marker }
                            if (
                                prefix.length >= 3 &&
                                    line.length - value.length <= 3 &&
                                    marker !in value.drop(prefix.length)
                            )
                                fence = prefix
                        }
                    }
                }
            }
        }

        private fun safeLine(line: String) = line.replace("<", "&lt;").replace("![", "&#33;[")

        fun pdf(notes: MutableList<String>): ByteArray {
            try {
                val blocks = mutableListOf<Markdown.Block>()
                fun heading(level: Int, label: String) {
                    blocks.add(Markdown.Heading(level, listOf(Markdown.Run.plain(label))))
                }
                heading(1, title)
                sections { speaker, body ->
                    if (speaker.isNotEmpty()) heading(2, speaker)
                    blocks.addAll(MarkdownParser.parseLines(body))
                }
                // A path or URL in a message is never permission to read a picture.
                return PdfDocuments.create(blocks, { null }, notes)
            } catch (error: Exception) {
                throw IOException(
                    tr(
                        "Could not create the PDF. Try Markdown.",
                        "Не удалось создать PDF. Попробуйте Markdown.",
                    ),
                    error,
                )
            }
        }
    }
}

internal fun AppServices.configuredSecrets(settings: Settings) = buildSet {
    for (connection in settings.connections()) {
        val key = providerKeys.keyFor(connection, listOf(connection))
        if (key.isNotBlank()) add(key)
    }
    for (server in settings.bb) {
        if (server.web == null) continue
        val token = keys.get(server.secret).substringAfter('\n', "")
        if (token.isNotBlank()) add(token)
    }
}
