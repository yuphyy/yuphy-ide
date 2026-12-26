// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import yuphy.desktop.common.flag
import yuphy.desktop.common.text
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.GeneratedFile
import yuphy.desktop.domain.chat.MemoryNote
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.OfficeCopy
import yuphy.desktop.domain.chat.TokenUsage

/** Puts the events of an agent into an answer. */
class AnswerBuilder(private val answer: Message) {
    /** So many parts there were when the agent began this turn: a turn may be taken back. */
    private var turnBegan = 0
    /** The next words begin a part of their own. */
    private var fresh = true

    // bb replays its own events only. Keep local clarifications in the saved message even if
    // reconnection fails halfway through replay, or the project closes before the first record.
    private val waiting = ArrayDeque<IndexedValue<AnswerPart>>()

    // Rebuild the log separately. A second interruption must not truncate the saved history.
    private var replay: MutableList<AnswerPart>? = null

    internal fun replayBb(kept: Int) {
        val start = kept.coerceIn(0, answer.parts.size)
        for (index in start until answer.parts.size) {
            val part = answer.parts[index]
            if (part.type == "guidance") waiting.add(IndexedValue(index, part))
        }
        if (start < answer.parts.size)
            replay = (answer.parts.take(start) + waiting.map { it.value }).toMutableList()
    }

    internal fun beforeBbRecord(sequence: Long) {
        while (waiting.isNotEmpty()) {
            val next = waiting.first()
            val after = next.value.bbAfter
            // Older chats only have the position of the clarification in the original answer.
            val reached = if (after == null) parts.size >= next.index else sequence > after
            if (!reached) return
            waiting.removeFirst()
        }
    }

    private val parts: MutableList<AnswerPart>
        get() {
            val all = replay ?: answer.parts
            return if (waiting.isEmpty()) all else all.subList(0, all.size - waiting.size)
        }

    /** The agent has said that nothing more will come. */
    var finished = false
        private set

    /** Returns true when a permission is asked: the user must see it. */
    fun take(event: JsonObject, now: Long = System.currentTimeMillis()): Boolean {
        val ask = applyEvent(event, now)
        replay?.let { rebuilt ->
            if (ask || finished || rebuilt.size > answer.parts.size) {
                answer.parts = rebuilt
                replay = null
            }
        }
        return ask
    }

    private fun applyEvent(event: JsonObject, now: Long): Boolean {
        val type = event.text("type")
        if (type in ENDS_THOUGHT) endThought(now)
        when (type) {
            "text" -> addWords(event.text("text"), now)
            "think" -> addThought(event.text("text"), now)
            "turn" -> beginTurn()
            "rewind" -> takeBackTurn()
            "status" -> showStatus(event.text("text"), now)
            "step" -> return showStep(event, now)
            "todo" -> answer.todo = event.list("items")
            "notice" -> answer.notes.add(event.text("text"))
            "remember" -> addNotes(event)
            "usage" ->
                answer.usage =
                    GSON.fromJson(event, TokenUsage::class.java).also {
                        if (it.team == 0) it.team = answer.usage?.team ?: 0
                    }
            "spent" ->
                (answer.usage ?: TokenUsage().also { answer.usage = it }).team +=
                    event.get("tokens")?.asInt ?: 0
            "start" -> answer.model = event.text("model")
            "files" ->
                answer.made =
                    event.list<GeneratedFile>("files").filterTo(ArrayList()) {
                        !OfficeCopy.matches(it.name)
                    }
            "edited" -> answer.edited = event.list("files")
            "error" -> {
                answer.error = event.text("message")
                answer.settings = event.flag("settings")
            }
            "stopped" -> answer.stopped = true
            "done" -> finished = true
        }
        return false
    }

    // ---------------------------------------------------------------- words --

    private fun addWords(words: String, now: Long) {
        part("text", now).text += words
        answer.status = null
    }

    private fun addThought(words: String, now: Long) {
        val thought = part("think", now)
        thought.text += words
        if (thought.text.length > MAX_THOUGHT)
            thought.text = "…" + thought.text.takeLast(KEPT_THOUGHT)
    }

    private fun endThought(now: Long) {
        val last = parts.lastOrNull() ?: return
        if (last.type == "think" && last.ms == 0L) last.ms = maxOf(1, now - last.at)
    }

    /** The last part when it is of this type and the words belong to it, or a new one. */
    private fun part(type: String, now: Long): AnswerPart {
        val last = parts.lastOrNull()
        if (!fresh && last != null && last.type == type) return last
        fresh = false
        return addPart(type, now)
    }

    private fun addPart(type: String, now: Long) =
        AnswerPart().also {
            it.type = type
            it.at = now
            parts.add(it)
        }

    private fun beginTurn() {
        turnBegan = parts.size
        fresh = true
    }

    private fun takeBackTurn() {
        val current = parts
        current.subList(turnBegan, current.size).removeAll { it.type != "guidance" }
        fresh = true
    }

    // ---------------------------------------------------------------- steps --

    private fun showStatus(text: String, now: Long) {
        if (answer.status != text) answer.since = now
        answer.status = text
    }

    private fun showStep(event: JsonObject, now: Long): Boolean {
        val id = event.text("id")
        val step = parts.firstOrNull { it.type == "step" && it.id == id } ?: addPart("step", now)
        for ((name, value) in event.entrySet()) if (value is JsonPrimitive)
            STEP_FIELDS[name]?.invoke(step, value)
        val going = step.state == "run" || step.state == "wait"
        if (going) step.ms = 0 else if (step.ms == 0L) step.ms = maxOf(1, now - step.at)
        if (step.state != "wait") return false
        answer.status = null
        return true
    }

    private fun addNotes(event: JsonObject) {
        val new = event.list<MemoryNote>("items").onEach { it.on = true }
        answer.memory =
            (answer.memory.filter { old -> new.none { it.text == old.text } } + new).toMutableList()
        answer.memoryFile = event.text("file")
    }

    private inline fun <reified T> JsonObject.list(name: String): MutableList<T> =
        getAsJsonArray(name).mapTo(ArrayList()) { GSON.fromJson(it, T::class.java) }

    private companion object {
        val GSON = Gson()
        val ENDS_THOUGHT = setOf("text", "step", "turn", "done", "error", "stopped")
        const val MAX_THOUGHT = 24_000
        const val KEPT_THOUGHT = 16_000

        /** What an event may tell about a step. */
        val STEP_FIELDS: Map<String, (AnswerPart, JsonPrimitive) -> Unit> =
            mapOf(
                "id" to { p, v -> p.id = v.asString },
                "label" to { p, v -> p.label = v.asString },
                "tool" to { p, v -> p.tool = v.asString },
                "target" to { p, v -> p.target = v.asString },
                "state" to { p, v -> p.state = v.asString },
                "exitCode" to { p, v -> p.exitCode = v.asString.toIntOrNull() },
                "timedOut" to { p, v -> p.timedOut = v.asBoolean },
                "note" to { p, v -> p.note = v.asString },
                "detail" to { p, v -> p.detail = v.asString },
                "description" to { p, v -> p.description = v.asString },
                "kind" to { p, v -> p.kind = v.asString },
                "args" to { p, v -> p.args = v.asString },
                "diff" to { p, v -> p.diff = v.asBoolean },
                "by" to { p, v -> p.by = v.asString },
                "file" to { p, v -> p.file = v.asString },
                "parent" to { p, v -> p.parent = v.asString },
                "role" to { p, v -> p.role = v.asString },
                "taskId" to { p, v -> p.taskId = v.asString },
                "round" to { p, v -> p.round = v.asInt },
                "model" to { p, v -> p.model = v.asString },
                "outcome" to { p, v -> p.outcome = v.asString },
                "tokens" to { p, v -> p.tokens = v.asInt },
                "tokensPartial" to { p, v -> p.tokensPartial = v.asBoolean },
                "outside" to { p, v -> p.outside = v.asBoolean },
                "page" to { p, v -> p.page = v.asString },
                "at" to { p, v -> p.at = v.asLong },
                "ms" to { p, v -> p.ms = v.asLong },
            )
    }
}
