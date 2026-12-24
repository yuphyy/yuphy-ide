// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.bb

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import java.io.StringReader

/**
 * An agent of bb that leads the team. It has no tools of this program, so it writes a task as a
 * block at the end of its answer; the program does the task with the team and sends the outcome as
 * the next message.
 */
object DelegationProtocol {
    /**
     * @param tasks what is to be given to the team
     *     @param rest the answer without the blocks
     *     @param broken why a block cannot be read, or null
     */
    class Orders(val tasks: List<JsonObject>, val rest: String, val broken: String?)

    private val BLOCK =
        Regex("(?ms)^[ \\t]*(`{3,}|~{3,})[ \\t]*delegate[ \\t]*\\R(.*?)(?:^[ \\t]*\\1[ \\t]*$|\\z)")
    /** A card that only the pages of bb can draw: here the changed files are shown anyway. */
    private val CARD =
        Regex("(?ms)^[ \\t]*(`{3,}|~{3,})[ \\t]*ui[ \\t]*\\R(.*?)(?:^[ \\t]*\\1[ \\t]*$|\\z)")
    private val HALF = Regex("(?ms)^[ \\t]*(?:`{3,}|~{3,})[ \\t]*delegate\\b.*\\z")

    fun read(words: String): Orders {
        val tasks = ArrayList<JsonObject>()
        var broken: String? = null
        for (m in BLOCK.findAll(words)) {
            val o = task(m.groupValues[2])
            if (o == null) broken = m.groupValues[2].trim().take(300)
            else if (o.isJsonArray) o.asJsonArray.mapNotNullTo(tasks) { it as? JsonObject }
            else tasks.add(o.asJsonObject)
        }
        return Orders(tasks, BLOCK.replace(words, "").trim(), broken)
    }

    /** What the user sees while the block is still being written. */
    fun hide(words: String): String {
        val plain =
            if ("Changes(" !in words) words
            else CARD.replace(words) { if ("Changes(" in it.groupValues[2]) "" else it.value }
        return if ("delegate" !in plain) plain else HALF.replace(BLOCK.replace(plain, ""), "")
    }

    private fun task(text: String): JsonElement? {
        val t = text.trim()
        if (t.startsWith("{") || t.startsWith("["))
            return runCatching { JsonParser.parseReader(JsonReader(StringReader(t))) }
                .getOrNull()
                ?.takeIf { it.isJsonObject || it.isJsonArray }
        // "agent: Developer" line by line, as some models like to write
        val o = JsonObject()
        var key = ""
        val lines = LinkedHashMap<String, ArrayList<String>>()
        for (l in t.lines()) {
            val m =
                Regex(
                        "^(agent|title|task|accept|context|continue)\\s*:\\s*(.*)$",
                        RegexOption.IGNORE_CASE,
                    )
                    .matchEntire(l)
            if (m != null)
                lines
                    .getOrPut(m.groupValues[1].lowercase().also { key = it }) { ArrayList() }
                    .add(m.groupValues[2])
            else if (key.isNotEmpty()) lines.getValue(key).add(l)
        }
        if ("task" !in lines) return null
        for ((k, v) in lines) if (k == "accept")
            o.add(
                k,
                JsonArray().apply {
                    v.map { it.trim().removePrefix("-").trim() }
                        .filter { it.isNotEmpty() }
                        .forEach(::add)
                },
            )
        else o.addProperty(k, v.joinToString("\n").trim())
        return o
    }

    /**
     * What the agent must know to lead. [team] comes from the engine, the same for all who lead.
     */
    fun rules(team: String): String =
        """
$team
How to give a task: end your answer with this block and stop there. The program does the task with the agent and sends you the outcome as the next message; the files of the project here already have the changes then.

```delegate
{"agent": "name", "title": "the task in a few words", "task": "what must be the result and why", "accept": ["a condition that can be checked", "another one"], "context": "what you know and the agent does not: paths with line numbers, decisions, restrictions", "continue": "id of an earlier task to go on with, or leave it out"}
```

The agent does not see this conversation, it knows only what is in the block. When there is nothing to hand over, answer the user as usual, without the block. Do not use agents or tasks of your own program instead of this team."""
            .trim()

    /** Goes with every next question: in a long conversation the rules are far behind. */
    const val REMINDER =
        "You still lead the team you were told about: give it the work on the project with a delegate block at the end of your answer."

    fun outcome(results: List<Pair<String, String>>): String =
        results.joinToString("\n\n") { (title, text) -> "Outcome of the task «$title»:\n\n$text" } +
            "\n\nGo on: give the next task with a block, or answer the user if everything is done."

    fun unreadable(what: String): String =
        "The program could not read your delegate block:\n$what\n\nWrite it again: one JSON object with agent, title and task, nothing else in the block. If you did not want to hand anything over, answer the user without the block."

    /** So many times one answer may hand work over. */
    const val MAX_TASKS = 40
}
