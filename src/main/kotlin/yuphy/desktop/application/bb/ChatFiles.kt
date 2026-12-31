// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.OfficeCopy

/** Files of a conversation: the ones for the agent of bb and the ones it has made for the user. */
internal class ChatFiles(
    private val client: BbClient,
    private val task: BbTask,
    private val folder: Path,
) {
    /** Arguments for bb with the files the agent has not got yet. */
    fun toSend(
        selected: List<yuphy.engine.material.SourceRef.Link>,
        recipient: String,
        cancel: yuphy.engine.common.Cancel,
    ): List<String> {
        val refs =
            selected.filter { it.source().origin() == yuphy.engine.material.SourceRef.Origin.CHAT }
        val new =
            refs
                .map { link ->
                    val source = link.source()
                    val file = source.path()
                    if (
                        link.limited() ||
                            source.owner().recipient() != recipient ||
                            source.owner().role() != "work" ||
                            file.parent != folder.toRealPath() ||
                            source.owner().chat() != folder.fileName.toString() ||
                            source.changedOnDisk(cancel)
                    )
                        throw BbException(
                            tr(
                                "Attachment changed. Select it again.",
                                "Вложение изменилось. Выберите его заново.",
                            )
                        )
                    file
                }
                .filter { mark(it) !in task.handed && !OfficeCopy.matches(it.fileName.toString()) }
        new.firstOrNull { Files.size(it) > MAX_SENT }
            ?.let {
                throw BbException(
                    tr(
                        "bb takes files up to 25 MB, and this one is larger: ",
                        "bb берёт файлы до 25 МБ, а этот больше: ",
                    ) + it.fileName
                )
            }
        for (link in refs) {
            if (link.source().path() in new)
                yuphy.engine.material.ReadRequest.checkOriginal(
                    link.source(),
                    cancel,
                    { !cancel.isCancelled },
                    false,
                )
        }
        val arguments =
            new.flatMap { file ->
                cancel.check()
                val source = refs.first { it.source().path() == file }.source()
                listOf("--file", client.hand(source, cancel, MAX_SENT.toLong()))
            }
        cancel.check()
        task.handed.addAll(new.map(::mark))
        return arguments
    }

    private fun mark(f: Path) = "${f.fileName}:${Files.size(f)}"

    /** Takes new files from the folder of the agent. */
    fun takeMade(): JsonArray {
        val list = JsonArray()
        if (task.path.isEmpty()) return list
        val received = mutableListOf<String>()
        for ((sum, name) in listNew()) {
            val clean = cleanName(name) ?: continue
            val out = client.script("cat -- " + ShellText.quote(name), task)
            val bytes = out.bytes
            if (!out.ok || sum.substringAfterLast('-').toLongOrNull() != bytes.size.toLong())
                throw incomplete()
            Files.createDirectories(folder)
            val f = Files.write(folder.resolve(clean), bytes)
            received.add("$sum $name")
            received.add(mark(f)) // it has this one itself
            list.add(
                JsonObject().apply {
                    addProperty("name", clean)
                    addProperty("size", bytes.size)
                }
            )
        }
        // On failure there was no files event. Include the whole batch on Continue.
        task.handed.addAll(received)
        return list
    }

    private fun incomplete() =
        BbException(tr("bb did not return all the files.", "bb вернул не все файлы."))

    /** Sums and names of the files that were not taken yet. */
    private fun listNew(): List<List<String>> {
        val out =
            client.script(
                "find . -type f -size -50000k ! -path '*/.*' ! -path './node_modules/*' ! -path '*/__pycache__/*' 2>/dev/null | head -n 60 | while IFS= read -r f; do printf '%s\\t%s\\n' \"${'$'}(cksum <\"${'$'}f\" | tr ' ' '-')\" \"${'$'}f\"; done",
                task,
            )
        if (!out.ok) throw incomplete()
        return out.text
            .lines()
            .filter { it.isNotBlank() }
            .map { line ->
                line.split('\t', limit = 2).also { if (it.size != 2) throw incomplete() }
            }
            .filter { "${it[0]} ${it[1]}" !in task.handed }
            .take(MAX_TAKEN)
    }

    private fun cleanName(name: String): String? =
        name
            .substringAfterLast('/')
            .replace(Regex("[\\\\:*?\"<>|\\p{Cntrl}]"), "_")
            .trimEnd('.', ' ')
            .takeIf { it.isNotEmpty() && !it.startsWith(".") }

    private companion object {
        const val MAX_SENT = 25_000_000
        const val MAX_TAKEN = 12
    }
}
