// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import yuphy.desktop.application.ProjectScope
import yuphy.desktop.domain.chat.MemoryNote
import yuphy.desktop.domain.chat.Message
import yuphy.engine.agent.Memory

/** Notes that agents propose to keep in AGENTS.md: only the user decides about them. */
class ProjectMemory(
    private val scope: ProjectScope,
    private val chats: Conversations,
    private val filesChanged: () -> Unit,
) {
    fun toggle(note: MemoryNote) {
        note.on = !note.on
        chats.save()
        scope.changed()
    }

    fun decline(answer: Message) {
        answer.memoryState = "declined"
        chats.save()
        scope.changed()
    }

    /** Writes the chosen notes into AGENTS.md. */
    fun write(answer: Message) {
        val notes = answer.memory.filter { it.on }.map { Memory.Note(it.text, it.outdated) }
        if (notes.isEmpty()) return decline(answer)
        scope.background {
            val file = Memory.apply(scope.base, notes)
            scope.ui {
                answer.memoryState = "saved"
                answer.memoryFile = file.fileName.toString()
                chats.save()
                filesChanged()
                scope.changed()
            }
        }
    }
}
