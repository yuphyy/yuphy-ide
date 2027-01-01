// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.chat

import com.google.gson.annotations.SerializedName
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbTask

/** Display data only. Never save the connection, instructions or permissions with an answer. */
data class RosterMember(
    val name: String = "",
    val role: String = "",
    val model: String = "",
    val id: String = "",
    val avatar: Int? = null,
)

class Message {
    var role = ""
    var text = ""
    var pre = ""
    var files: MutableList<String> = ArrayList()
    // Keep the chosen paths only for the lifetime of this project. Saved names are display text.
    @Transient internal var attachments: List<Attachment> = emptyList()
    var parts: MutableList<AnswerPart> = ArrayList()
    var model = ""
    /** Name of the connection, when there are several. */
    var by = ""
    /** Null for solo and legacy replies, empty for the original team. */
    var teamId: String? = null
    var roster: List<RosterMember> = emptyList()
    var effort = ""
    var status: String? = null
    var since = 0L
    var started = 0L
    var took = 0L
    var todo: MutableList<TodoItem> = ArrayList()
    var notes: MutableList<String> = ArrayList()
    var usage: TokenUsage? = null
    var edited: MutableList<EditedFile> = ArrayList()
    var made: MutableList<GeneratedFile> = ArrayList()
    var memory: MutableList<MemoryNote> = ArrayList()
    var memoryFile = ""
    /** What the user has decided about [memory]: "saved", "declined" or nothing yet. */
    var memoryState = ""
    var error: String? = null
    var settings = false
    var stopped = false
    var done = false
    /** A preview cannot be replayed through the agent or the ordinary retry queue. */
    var analysis = false
    /** The work of bb, when it has answered. */
    @SerializedName("bb") var bbTask: BbTask? = null

    val byAgent: Boolean
        get() = role == ASSISTANT

    val workReply
        get() = byAgent && !analysis

    val worked
        get() = parts.any { it.type == "step" || it.type == "guidance" }

    val plain
        get() =
            parts
                .filter { it.type == "text" && it.text.isNotBlank() }
                .joinToString("\n\n") { it.text.trim() }

    /** Nothing more will come: what was still going on has been interrupted. */
    fun finish() {
        status = null
        done = true
        for (p in parts) if (p.state == "run" || p.state == "wait") {
            p.state = "denied"
            p.note = tr("interrupted", "прервано")
        }
    }

    companion object {
        const val USER = "user"
        const val ASSISTANT = "assistant"
    }
}

class Chat {
    var id = ""
    var title = ""
    var pinned = false
    var folder = ""
    var archived = false
    /** Id of the connection; empty in a chat of an older version. */
    var connection = ""
    /** One of the models of the connection; empty for its main one. */
    var model = ""
    var effort = ""
    var access = ""
    /** Per-server overrides for conversations outside the open project. */
    var bbModes: Map<String, String> = emptyMap()
    /** Works without the team from the settings. */
    var alone = false
    var teamId = ""
    /** What servers of bb know about this chat, by their ids. */
    @SerializedName("far") var bbTasks: MutableMap<String, BbTask> = HashMap()
    /**
     * So many messages the models know: the rest was said by agents of bb. Negative in a chat of an
     * older version.
     */
    var seen = -1
    /** The branch of the project its last question was asked on. */
    var branch = ""
    var updated = 0L
    var messages: MutableList<Message> = ArrayList()

    /** Changes of files the user has not looked at yet. */
    val pendingChanges: List<EditedFile>
        get() =
            messages
                .flatMap { it.edited }
                .filter { it.run.isNotEmpty() && !it.undone && !it.accepted }
}

class ChatState {
    var chats: MutableList<Chat> = ArrayList()
    var current: String? = null
}
