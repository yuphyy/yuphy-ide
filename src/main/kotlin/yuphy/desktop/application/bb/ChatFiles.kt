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
    fun toSend(): List<String> {
        if (!Files.isDirectory(folder)) return emptyList()
        val all =
            Files.list(folder).use { s ->
                s.filter { Files.isRegularFile(it) && !it.fileName.toString().startsWith(".") }
                    .sorted()
                    .toList()
            }
        val new =
            all.filter { mark(it) !in task.handed && !OfficeCopy.matches(it.fileName.toString()) }
        new.firstOrNull { Files.size(it) > MAX_SENT }
            ?.let {
                throw BbException(
                    tr(
                        "bb takes files up to 25 MB, and this one is larger: ",
                        "bb берёт файлы до 25 МБ, а этот больше: ",
                    ) + it.fileName
                )
            }
        task.handed.addAll(new.map(::mark))
        return new.flatMap { listOf("--file", client.hand(it)) }
    }

    private fun mark(f: Path) = "${f.fileName}:${Files.size(f)}"

    /** Takes new files from the folder of the agent. */
    fun takeMade(): JsonArray {
        val list = JsonArray()
        if (task.path.isEmpty()) return list
        for ((sum, name) in listNew()) {
            val bytes =
                client.script("cat -- " + ShellText.quote(name), task).let {
                    if (it.ok) it.bytes else null
                } ?: continue
            val clean = cleanName(name) ?: continue
            Files.createDirectories(folder)
            val f = Files.write(folder.resolve(clean), bytes)
            task.handed.add("$sum $name")
            task.handed.add(mark(f)) // it has this one itself
            list.add(
                JsonObject().apply {
                    addProperty("name", clean)
                    addProperty("size", bytes.size)
                }
            )
        }
        return list
    }

    /** Sums and names of the files that were not taken yet. */
    private fun listNew(): List<List<String>> {
        val out =
            client.script(
                "find . -type f -size -50000k ! -path '*/.*' ! -path './node_modules/*' ! -path '*/__pycache__/*' 2>/dev/null | head -n 60 | while IFS= read -r f; do printf '%s\\t%s\\n' \"${'$'}(cksum <\"${'$'}f\" | tr ' ' '-')\" \"${'$'}f\"; done",
                task,
            )
        if (!out.ok) return emptyList()
        return out.text
            .lines()
            .map { it.split('\t', limit = 2) }
            .filter { it.size == 2 && "${it[0]} ${it[1]}" !in task.handed }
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
