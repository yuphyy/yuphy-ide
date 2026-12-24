// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import yuphy.desktop.common.objects
import yuphy.desktop.common.text
import yuphy.desktop.common.tr

/** Describes a step of an agent of bb in the words of the chat. */
internal class BbStepText(private val short: (String) -> String) {
    /** @param change the step has a comparison of texts in its details */
    class Description(
        val label: String,
        val target: String,
        val tool: String = "Bb",
        val detail: String = "",
        val note: String = "",
        val change: Boolean? = null,
        val exitCode: Int? = null,
    )

    /** @param output what a command has printed until now */
    fun describe(item: JsonObject, ended: Boolean, output: String): Description {
        val look = item.get("presentation") as? JsonObject
        return when (val kind = item.text("type")) {
            "commandExecution" -> command(item, output)
            "fileChange" -> fileChange(item)
            "fileRead" -> Description(tr("Read", "Чтение"), short(item.text("path")))
            "search" ->
                Description(
                    tr("Search", "Поиск"),
                    listOf(item.text("query"), short(item.text("path")))
                        .filter { it.isNotEmpty() }
                        .joinToString("  "),
                )
            "webSearch" ->
                Description(
                    tr("Web search", "В сети"),
                    item.getAsJsonArray("queries")?.joinToString("; ") { it.asString } ?: "",
                    detail = item.text("resultText"),
                )
            "webFetch" ->
                Description(
                    tr("Page", "Страница"),
                    item.text("url"),
                    detail = item.text("resultText"),
                )
            "toolCall" -> toolCall(item, look)
            "delegation" -> Description(item.text("label"), "", "Agent", item.text("summary"))
            "backgroundTask" ->
                Description(
                    tr("In background", "В фоне"),
                    item.text("description"),
                    detail = item.text("error").ifEmpty { item.text("summary") },
                )
            else ->
                Description(
                    look
                        ?.getAsJsonObject("label")
                        ?.text(if (ended) "completed" else "pending")
                        ?.ifEmpty { null } ?: kind,
                    look?.text("title")?.let(short) ?: "",
                )
        }
    }

    private fun command(item: JsonObject, output: String): Description {
        val code = item.get("exitCode")?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()
        return Description(
            tr("Command", "Команда"),
            short(unwrap(item.text("command"))),
            "Bash",
            item.text("aggregatedOutput").ifEmpty { output },
            if (code == null || code == 0) "" else tr("exit code ", "код выхода ") + code,
            exitCode = code,
        )
    }

    private fun fileChange(item: JsonObject): Description {
        val files = item.get("changes")?.objects() ?: emptyList()
        val label =
            when (files.singleOrNull()?.text("kind")) {
                "add" -> tr("New file", "Новый файл")
                "delete" -> tr("Deleted", "Удалён")
                else -> tr("Edit", "Правка")
            }
        val more =
            if (files.size > 1) tr(" and ${files.size - 1} more", " и ещё ${files.size - 1}")
            else ""
        val target = files.firstOrNull()?.let { short(it.text("path")) + more } ?: ""
        val changes =
            files
                .filter { it.text("diff").isNotEmpty() }
                .joinToString("\n\n") {
                    (if (files.size > 1) short(it.text("path")) + "\n" else "") +
                        it.text("diff").trimEnd()
                }
        return Description(
            label,
            target,
            detail = changes.ifEmpty { item.text("error") },
            change = changes.isNotEmpty(),
        )
    }

    private fun toolCall(item: JsonObject, look: JsonObject?): Description {
        val arguments =
            (item.get("arguments") as? JsonObject)?.takeIf { it.size() > 0 }?.toString() ?: ""
        val name =
            listOf(item.text("server"), item.text("tool"))
                .filter { it.isNotEmpty() }
                .joinToString(" · ")
        val result =
            item
                .get("result")
                ?.takeIf { !it.isJsonNull }
                ?.let { if (it.isJsonPrimitive) it.asString else pretty(it) } ?: ""
        return Description(
            tr("Tool", "Инструмент"),
            look?.text("title")?.ifEmpty { null }
                ?: (name + if (arguments.isEmpty()) "" else " " + arguments.take(300)),
            detail = item.text("error").ifEmpty { result },
        )
    }

    companion object {
        private val WRAP = Regex("^(?:/\\S*/)?(?:ba|z)?sh -l?c (['\"])([\\s\\S]*)\\1$")
        private val PRETTY = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

        fun pretty(json: JsonElement): String = PRETTY.toJson(json)

        /** "/bin/bash -lc 'ls'" is only "ls" for a reader. */
        fun unwrap(command: String): String =
            WRAP.matchEntire(command.trim())?.groupValues?.get(2) ?: command
    }
}
