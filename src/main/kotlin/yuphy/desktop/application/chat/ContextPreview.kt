// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.time.Instant
import java.util.UUID
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.common.writeAtomically
import yuphy.desktop.domain.chat.Chat

/** A new opt-in never revives a previous preview. Only the project preference is stored. */
internal class ContextPreference(app: AppServices, task: WorkTask) {
    private val file =
        app.dataDir().resolve(app.projects.describe(task.origin).key()).resolve("shared-context")

    fun read(): String? {
        if (Files.notExists(file, NOFOLLOW_LINKS)) return null
        check(Files.isRegularFile(file, NOFOLLOW_LINKS))
        val value = Files.readString(file)
        return value.takeIf {
            it != "off" && runCatching { UUID.fromString(it).toString() == it }.getOrDefault(false)
        }
    }

    fun set(enabled: Boolean): String? {
        val id = if (enabled) UUID.randomUUID().toString() else null
        writeAtomically(file, id ?: "off")
        return id
    }
}

internal class SharedSnapshot
internal constructor(
    val task: WorkTask,
    val preference: String,
    val json: String,
    val overview: List<Pair<String, String>>,
    val created: Instant,
) {
    val count
        get() = overview.size

    fun fresh(now: Instant = Instant.now()) =
        !now.isBefore(created) && now.isBefore(created.plusSeconds(300))
}

/** One preview belongs to one draft and its recipient. It cannot enter the queue or a retry. */
internal class ContextPreview(
    val snapshot: SharedSnapshot,
    private val owner: ProjectScope,
    chat: Chat,
    selection: ModelSelection,
    message: MessageDraft,
) {
    private val draft = message.text
    private val target = selection.target(chat)
    private val access = selection.access
    private val once = selection.fullOnce
    private val defaultAccess = owner.services.settings.value.access
    private var used = false

    fun matches(
        scope: ProjectScope,
        chat: Chat,
        selection: ModelSelection,
        message: MessageDraft,
    ): Boolean =
        !used &&
            snapshot.count > 0 &&
            snapshot.fresh() &&
            scope === owner &&
            !scope.disposed &&
            scope.taskId == snapshot.task.id &&
            scope.base == snapshot.task.dir &&
            chat.id == scope.taskId &&
            target == selection.target(chat) &&
            target.server == null &&
            selection.configured &&
            selection.fullOnce == once &&
            selection.access == access &&
            defaultAccess == scope.services.settings.value.access &&
            message.text == draft &&
            draft.isNotBlank() &&
            message.files.isEmpty()

    fun claim(
        scope: ProjectScope,
        chat: Chat,
        selection: ModelSelection,
        message: MessageDraft,
    ): Boolean {
        if (!matches(scope, chat, selection, message)) return false
        used = true
        return true
    }
}
