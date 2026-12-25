// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.chat

import com.google.gson.annotations.SerializedName

/**
 * A piece of an answer: "text", "think", "step" or "guidance". The JSON names are shared by agent
 * events and saved chats.
 */
class AnswerPart {
    @SerializedName("k") var type = ""
    var text = ""
    var at = 0L
    /** Last bb record seen before this clarification was delivered. Absent in older chats. */
    var bbAfter: Long? = null
    var ms = 0L
    var id = ""
    var label = ""
    var tool = ""
    var target = ""
    var state = ""
    var exitCode: Int? = null
    var timedOut = false
    /** A permission granted by bb is not evidence that a command actually ran. */
    val command: Boolean
        get() =
            tool == "Bash" ||
                tool == "PowerShell" ||
                (kind == "bb-run" && (state == "wait" || state == "denied"))

    var note = ""
    var detail = ""
    var description = ""
    val asksForAnswer: Boolean
        get() = kind == "question" || kind == "bb-ask" || kind == "bb-answer"

    var kind = ""
    var args = ""
    var diff = false
    /** Name of the agent of the team that did it; empty for the agent of the chat. */
    var by = ""
    /** The file a task is handed over with. */
    var file = ""
    /** Id of the step of the agent that did it; [by] is its name. */
    var parent = ""
    /**
     * For a step that is a whole agent: what it is in the team, its model, its verdict and the
     * tokens it has taken.
     */
    var role = ""
    /** The handover round may span multiple runs, including a request to clarify a verdict. */
    var taskId = ""
    var round = 0
    var model = ""
    var outcome = ""
    var tokens = 0
    /** Null in earlier chats or when the worker sent no counters. */
    var tokensPartial: Boolean? = null
    /** Whether the team ran this agent outside the built-in model client. */
    var outside: Boolean? = null
    /** The page of bb where its work can be seen. */
    var page = ""
}

class TodoItem {
    var text = ""
    var status = ""
}

/** A file the agent has changed. [run] and [n] find its previous version on the server. */
class EditedFile {
    var path = ""
    var abs = ""
    var run = ""
    var n = 0
    var added = 0
    var removed = 0
    var created = false
    var deleted = false
    var undone = false
    var accepted = false
    var revertedBlocks = 0
}

/** What an agent proposes to write into AGENTS.md, or to remove from it. */
class MemoryNote {
    var text = ""
    var outdated = false
    var on = true
}

/** A file the agent has made for the user. */
class GeneratedFile {
    var name = ""
    var size = 0L
}

/** What an answer has taken. */
class TokenUsage {
    /** Lead's cumulative count for this answer. Null for older chats or team-only data. */
    var reported: Long? = null
    var partial = false
    var input = 0
    var output = 0
    var context = 0
    var window = 0
    /** Tokens of the other agents. */
    var team = 0
}
