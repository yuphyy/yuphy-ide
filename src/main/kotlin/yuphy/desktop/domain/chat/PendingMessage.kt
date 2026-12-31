// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.chat

import java.nio.file.Path
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.settings.Connection
import yuphy.engine.api.TeamSetup

/** A file for the next message. Lines are 1-based, 0 when the whole file is meant. */
data class Attachment(
    val path: Path,
    val name: String,
    val folder: Boolean,
    val from: Int = 0,
    val to: Int = 0,
    val stamp: yuphy.engine.material.SourceRef.Stamp? = null,
) {
    /** "Shop.java:10–20" */
    val shown: String
        get() = name + if (from <= 0) "" else if (to == from) ":$from" else ":$from–$to"
}

/**
 * A message the user has sent, on its way to an agent.
 *
 * @param again the message that is already in the chat, when its answer is asked for once more
 */
class PendingMessage(
    val text: String,
    val files: List<Attachment>,
    val again: Message? = null,
    val fullOnce: AccessTarget? = null,
) {
    fun withoutGrant() = if (fullOnce == null) this else PendingMessage(text, files, again)

    fun toMessage(): Message =
        again
            ?: Message().also {
                it.role = Message.USER
                it.text = text
                it.files = files.mapTo(ArrayList()) { f -> f.shown }
                it.attachments = files
            }
}

/** An in-memory grant must not follow a queued message to a different agent. */
data class AccessTarget(
    val model: String,
    val alone: Boolean,
    val server: BbServer?,
    val connection: Connection?,
    val teamId: String = "",
    val roster: TeamSetup = TeamSetup.NONE,
)

/** What stands in the "/" menu. */
data class ChatCommand(val name: String, val hint: String, val skill: Boolean)
