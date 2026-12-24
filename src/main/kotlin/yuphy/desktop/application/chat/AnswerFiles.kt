// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.net.URLDecoder
import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.editor.EditorTabs
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.GeneratedFile
import yuphy.desktop.domain.chat.Message
import yuphy.engine.AgentEngine
import yuphy.engine.common.Lang

/** Links in the reply and the list below it refer to the same local files. */
internal class AnswerFiles(private val scope: ProjectScope, private val editor: EditorTabs) {
    private fun folder(chat: Chat) =
        AgentEngine.chatDir(scope.services, scope.project.key(), chat.id)

    fun path(chat: Chat, file: GeneratedFile): Path? {
        val folder = folder(chat)
        val relative = runCatching { Path.of(file.name) }.getOrNull() ?: return null
        if (relative.isAbsolute || file.name.isBlank() || relative.any { it.toString() == ".." })
            return null
        return folder.resolve(relative).normalize().takeIf { it != folder && it.startsWith(folder) }
    }

    fun follow(
        chat: Chat,
        answer: Message,
        target: String,
        label: String,
        saveAs: (String) -> Path?,
    ) {
        val first = label.dropWhile { !it.isLetter() }.takeWhile { it.isLetter() }
        val download = Lang.matches(DOWNLOAD, first)
        val file = match(answer, target)
        if (file == null) {
            if (download && scope.talk && answer.bbTask != null) {
                scope.flash(
                    if (answer.done)
                        tr(
                            "This file is missing from the bb reply.",
                            "В ответе bb нет такого файла.",
                        )
                    else
                        tr(
                            "Wait for bb to finish preparing the files.",
                            "Дождитесь, пока bb подготовит файлы.",
                        )
                )
            } else editor.open(target)
            return
        }
        val source = path(chat, file)
        if (source == null) {
            scope.flash(tr("This chat file is unavailable.", "Файл чата недоступен."))
            return
        }
        if (!download) {
            editor.open(source)
            return
        }
        val destination = saveAs(source.fileName.toString()) ?: return
        val directory = folder(chat)
        scope.background {
            scope.services.editorStorage.saveCopy(directory, source, destination)
            val name = destination.fileName
            scope.ui { scope.flash(tr("Saved a copy of $name", "Сохранена копия «$name»")) }
        }
    }

    private fun match(answer: Message, target: String): GeneratedFile? {
        if (answer.made.isEmpty()) return null
        val link = target.replace('\\', '/').removePrefix("./")
        val decoded =
            runCatching { URLDecoder.decode(link.replace("+", "%2B"), Charsets.UTF_8) }
                .getOrDefault(link)
        for (name in listOf(link, decoded)) {
            if (".." in name.split('/')) continue
            answer.made
                .firstOrNull { it.name == name }
                ?.let {
                    return it
                }
            // bb copies results out of nested folders under their final filename.
            if (answer.bbTask != null)
                answer.made
                    .singleOrNull { it.name == name.substringAfterLast('/') }
                    ?.let {
                        return it
                    }
        }
        return null
    }

    private companion object {
        val DOWNLOAD = Lang.both("Download", "Скачать")
    }
}
