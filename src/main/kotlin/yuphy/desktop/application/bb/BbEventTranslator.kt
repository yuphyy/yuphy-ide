// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import yuphy.desktop.common.event
import yuphy.desktop.common.flag
import yuphy.desktop.common.objects
import yuphy.desktop.common.text
import yuphy.desktop.common.tr

/**
 * Turns the log of a task of bb into the events the chat understands, see
 * [yuphy.desktop.application.chat.AnswerBuilder].
 */
class BbEventTranslator(
    /** Finds a question by its id, see [BbQuestionCard]. */
    lookup: (String) -> JsonObject? = { null },
    private val emit: (JsonObject) -> Unit,
) {
    /** Folder of the task there: paths are shown without it. */
    var root = ""
    var seq = 0L
        private set

    /** "completed", "failed" or "interrupted" when the last turn has ended. */
    var outcome: String? = null
        private set

    var problem: String? = null
        private set(value) {
            field = value?.let(::bbProblem)
        }

    var began = false
        private set

    /** The last thing the agent has said. */
    private val last = StringBuilder()
    val words: String
        get() = last.toString().trim()

    /** The same agent gets the next message, and its new turn has not begun yet. */
    fun again() {
        outcome = null
        problem = null
        began = false
        last.clear()
    }

    /**
     * Questions the user has not answered yet. The agent may have ended its turn and wait for the
     * answer.
     */
    val waits = LinkedHashSet<String>()
    /** Files the agent said it has changed. */
    val files = LinkedHashSet<String>()

    private val stepText = BbStepText(::short)
    private val questionCard = BbQuestionCard(::short, lookup)
    private val texts = HashMap<String, StringBuilder>()
    private val outputs = HashMap<String, StringBuilder>()
    private val open = LinkedHashMap<String, JsonObject>()
    internal val unfinishedCommand: Boolean
        get() = open.values.any { it.text("tool") == "Bash" && it.text("state") == "run" }

    private val helpers = HashMap<String, String>()
    internal var continued = false
    private val counters = HashMap<String, BbTokenUsage>()
    private var speaking = ""
    /** When bb has written the record. */
    private var at = 0L

    fun take(e: JsonObject) {
        seq = maxOf(seq, e.get("seq")?.asLong ?: 0)
        e.get("createdAt")
            ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }
            ?.let { at = it.asLong }
        val d = e.get("data") as? JsonObject ?: return
        val type = e.text("type")
        when (type) {
            "system/thread-provisioning" ->
                d.getAsJsonArray("entries")
                    ?.lastOrNull { it.asJsonObject.text("type") == "step" }
                    ?.let { status(preparing(it.asJsonObject.text("text"))) }
            "turn/started" ->
                if (!d.has("parentToolCallId")) {
                    began = true
                    outcome = null
                    problem = null
                    status(tr("Thinking…", "Думает…"))
                }
            "turn/completed" -> {
                if (d.text("parentToolCallId").isNotEmpty()) return
                outcome = d.text("status")
                (d.get("error") as? JsonObject)?.let { problem = it.text("message") }
                if (outcome == "completed")
                    for (s in open.values.toList()) if (
                        s.text("state") == "run" && s.text("tool") != "Bash"
                    )
                        step(s) { addProperty("state", "ok") }
            }
            "item/started",
            "item/completed",
            "item/backgroundTask/progress",
            "item/backgroundTask/completed",
            "item/delegation/progress",
            "item/delegation/completed" ->
                (d.get("item") as? JsonObject)?.let { item(it, type.endsWith("completed")) }
            "item/agentMessage/delta" ->
                if (!d.has("parentToolCallId")) text("text", d.text("itemId"), d.text("delta"))
            "item/reasoning/summaryTextDelta",
            "item/reasoning/textDelta" ->
                if (!d.has("parentToolCallId")) text("think", d.text("itemId"), d.text("delta"))
            "item/plan/delta" -> text("text", d.text("itemId"), d.text("delta"))
            "item/commandExecution/outputDelta" -> {
                val id = d.text("itemId")
                val all = outputs.getOrPut(id) { StringBuilder() }
                if (d.get("reset")?.asBoolean == true) all.clear()
                all.append(d.text("delta"))
                if (all.length > 24_000) all.delete(0, all.length - 16_000)
                open[id]?.let { s -> step(s) { addProperty("detail", all.toString()) } }
            }
            "turn/plan/updated" -> todo(d.getAsJsonArray("plan"))
            "system/interaction/lifecycle" -> (d.get("interaction") as? JsonObject)?.let(::question)
            "provider/error" ->
                if (d.get("willRetry")?.asBoolean == true)
                    status(
                        tr(
                            "The provider of the model has answered with an error, bb tries again…",
                            "Провайдер модели ответил ошибкой, bb пробует ещё раз…",
                        )
                    )
                else problem = d.text("detail").ifEmpty { d.text("message") }
            "system/error" ->
                problem =
                    listOf(d.text("message"), d.text("detail"))
                        .filter { it.isNotEmpty() }
                        .joinToString("\n")
            "client/turn/rejected" -> problem = d.text("message")
            "system/thread/interrupted" -> {
                outcome = "interrupted"
                if (d.has("cause"))
                    problem =
                        tr(
                            "bb has lost the computer the agent worked on.",
                            "bb потерял связь с машиной, на которой работал агент.",
                        )
            }
            "provider/modelFallback" ->
                send("notice") {
                    addProperty(
                        "text",
                        tr("bb has changed the model: ", "bb сменил модель: ") +
                            d.text("originalModel") +
                            " → " +
                            d.text("fallbackModel"),
                    )
                }
            "thread/tokenUsage/updated" ->
                (d.get("tokenUsage") as? JsonObject)?.let { usage(it, d.text("parentToolCallId")) }
        }
    }

    private fun send(type: String, fill: JsonObject.() -> Unit = {}) = emit(event(type, fill))

    private var said = ""

    fun status(text: String) {
        if (text != said) send("status") { addProperty("text", text) }
        said = text
    }

    private fun preparing(step: String): String =
        tr("bb prepares the code: ", "bb готовит код: ") + short(step)

    /** Pieces of a text; a new message begins a new paragraph. */
    private fun text(kind: String, id: String, piece: String) {
        if (piece.isEmpty()) return
        val all = texts.getOrPut(id) { StringBuilder() }
        if (speaking != id) {
            send("turn")
            if (kind == "text") last.clear()
        }
        speaking = id
        all.append(piece)
        if (kind == "text") last.append(piece)
        said = ""
        send(kind) { addProperty("text", piece) }
    }

    /** The whole text comes at the end; only what was not shown yet is added. */
    private fun whole(kind: String, id: String, full: String) {
        val shown = texts[id]?.toString() ?: ""
        if (full.length > shown.length && full.startsWith(shown))
            text(kind, id, full.substring(shown.length))
    }

    private fun usage(usage: JsonObject, parent: String) {
        val report =
            counters.getOrPut(parent) { BbTokenUsage() }.read(usage, continued && parent.isEmpty())
                ?: return
        if (parent.isEmpty()) return emit(report)
        val helper = open[parent]?.takeIf { it.text("tool") == "Agent" } ?: return
        step(helper) {
            add("tokens", report.get("reported"))
            add("tokensPartial", report.get("partial"))
        }
    }

    private fun todo(steps: JsonArray?) {
        if (steps == null || steps.isEmpty) return
        send("todo") {
            add(
                "items",
                JsonArray().apply {
                    for (s in steps) add(
                        JsonObject().apply {
                            addProperty("text", s.asJsonObject.text("step"))
                            addProperty(
                                "status",
                                when (s.asJsonObject.text("status")) {
                                    "active" -> "in_progress"
                                    "completed" -> "completed"
                                    else -> "pending"
                                },
                            )
                        }
                    )
                },
            )
        }
    }

    private fun step(s: JsonObject, fill: JsonObject.() -> Unit) {
        s.fill()
        if (at > 0) {
            if (!s.has("at")) s.addProperty("at", at)
            if (s.text("state") in setOf("run", "wait")) s.remove("ms")
            else if (!s.has("ms")) s.addProperty("ms", maxOf(1, at - s.get("at").asLong))
        }
        emit(s.deepCopy())
    }

    private fun short(path: String): String =
        if (root.isEmpty()) path else path.replace("$root/", "").replace("$root\\", "")

    // ---------------------------------------------------------------- steps --

    private fun item(item: JsonObject, ended: Boolean) {
        val id = item.text("id")
        val parent = item.text("parentToolCallId")
        if (
            (item.get("presentation") as? JsonObject)?.flag("suppress") == true ||
                words(item, id, parent)
        )
            return
        val kind = item.text("type")
        if (kind == "fileChange")
            item.get("changes")?.objects()?.forEach { files.add(short(it.text("path"))) }
        if (kind == "delegation") helpers[id] = item.text("label")
        if (kind == "backgroundTask") helpersOfWorkflow(id, item)
        val s = open.getOrPut(id) { event("step") { addProperty("id", id) } }
        val d = stepText.describe(item, ended, outputs[id]?.toString() ?: "")
        s.addProperty("label", d.label)
        s.addProperty("target", d.target)
        s.addProperty("tool", d.tool)
        if (d.note.isNotEmpty()) s.addProperty("note", d.note)
        if (d.change != null) s.addProperty("diff", d.change)
        if (d.detail.isNotEmpty())
            s.addProperty(
                "detail",
                if (d.detail.length > MAX_DETAIL) d.detail.take(MAX_DETAIL) + "\n…" else d.detail,
            )
        if (kind == "delegation") {
            s.addProperty("role", HELPER)
            if (item.text("model").isNotEmpty()) s.addProperty("model", item.text("model"))
            s.helperTokens(item)
        }
        if (parent.isNotEmpty()) {
            s.addProperty("by", helpers[parent] ?: tr("helper", "помощник"))
            s.addProperty("parent", parent)
        }
        val reported = state(item, ended)
        val code = d.exitCode
        if (code != null) s.addProperty("exitCode", code)
        val state =
            when {
                reported != "ok" -> reported
                code != null && code != 0 -> "err"
                kind == "commandExecution" && code == null -> "run"
                else -> "ok"
            }
        said = ""
        step(s) { addProperty("state", state) }
        if (state == "run") status(tr("Working…", "Работает…"))
    }

    /** True for a record that is not a step: a text, a thought, a plan. */
    private fun words(item: JsonObject, id: String, parent: String): Boolean {
        when (item.text("type")) {
            "agentMessage",
            "plan" -> if (parent.isEmpty()) whole("text", id, item.text("text"))
            "reasoning" ->
                if (parent.isEmpty())
                    whole(
                        "think",
                        id,
                        listOf("summary", "content").firstNotNullOfOrNull { n ->
                            item
                                .getAsJsonArray(n)
                                ?.takeIf { !it.isEmpty }
                                ?.joinToString("\n\n") { it.asString }
                        } ?: "",
                    )
            "userMessage" -> {}
            "planSteps" -> todo(item.getAsJsonArray("steps"))
            "contextCompaction" -> status(tr("Shortens the conversation…", "Сжимает разговор…"))
            else -> return false
        }
        return true
    }

    private fun state(item: JsonObject, ended: Boolean): String =
        if (item.text("approvalStatus") == "denied") "denied"
        else
            when (item.text("status")) {
                "completed" -> "ok"
                "failed" -> "err"
                "interrupted",
                "canceled",
                "cancelled" -> "denied"
                "" -> if (ended) "ok" else "run"
                else -> "run"
            }

    private fun JsonObject.helperTokens(item: JsonObject) {
        val tokens = item.text("tokens").toIntOrNull()?.takeIf { it >= 0 } ?: return
        addProperty("tokens", tokens)
        addProperty("tokensPartial", false)
    }

    /** A workflow in the background has agents of its own. */
    private fun helpersOfWorkflow(task: String, item: JsonObject) {
        for (o in (item.get("workflow") as? JsonObject)?.get("agents")?.objects() ?: return) {
            val name = o.text("label").ifEmpty { tr("helper", "помощник") }
            val id = "$task#${o.text("index")}"
            val state = WORKFLOW_STATES[o.text("state")] ?: continue
            val s =
                open.getOrPut(id) {
                    event("step") {
                        addProperty("id", id)
                        addProperty("tool", "Agent")
                        addProperty("role", HELPER)
                        addProperty("label", name)
                        addProperty("target", "")
                    }
                }
            helpers[id] = name
            val before = s.deepCopy()
            s.addProperty("model", o.text("model"))
            s.addProperty("state", state)
            // a helper of a workflow tells only the last thing it did
            s.addProperty(
                "target",
                if (state == "run") o.text("lastToolSummary").ifEmpty { o.text("lastToolName") }
                else "",
            )
            s.helperTokens(o)
            for ((from, to) in listOf("startedAt" to "at", "durationMs" to "ms")) o.get(from)
                ?.takeIf { it.isJsonPrimitive && it.asDouble > 0 && (to != "ms" || state != "run") }
                ?.let { s.addProperty(to, it.asLong) }
            o.text("error")
                .ifEmpty { o.text("resultPreview") }
                .let { if (it.isNotEmpty()) s.addProperty("detail", it) }
            if (s != before) step(s) {}
        }
    }

    // ------------------------------------------------------------ questions --

    private fun question(q: JsonObject) {
        val id = q.text("id")
        val payload = q.getAsJsonObject("payload") ?: return
        val status = q.text("status")
        val state =
            when (status) {
                "pending" -> "wait"
                "resolving" -> "run"
                "resolved" ->
                    if ((q.get("resolution") as? JsonObject)?.text("decision") == "deny") "denied"
                    else "ok"
                else -> "denied"
            }
        if (state == "wait") waits.add(id)
        // an answer to a question that was asked at the end of a turn begins the next one
        else if (waits.remove(id) && outcome == "completed" && status != "interrupted")
            outcome = null
        val card = open.getOrPut(id) { questionCard.of(id, q, payload, files.lastOrNull()) }
        step(card) { addProperty("state", state) }
    }

    companion object {
        const val HELPER = "helper"
        private const val MAX_DETAIL = 24_000
        private val WORKFLOW_STATES =
            mapOf("done" to "ok", "failed" to "err", "skipped" to "denied", "running" to "run")
    }
}
