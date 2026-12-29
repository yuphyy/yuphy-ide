// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ScheduledFuture
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.ChatState
import yuphy.desktop.domain.chat.Message

/** Chats of a project, the newest first, and which of them is open. */
class Conversations
internal constructor(private val scope: ProjectScope, private val submit: (() -> Unit) -> Unit) {
    constructor(scope: ProjectScope) : this(scope, scope::execute)

    private val file: Path = scope.dataDir.resolve("state.json")
    private var state = ChatState()
    @Volatile private var revision = 0L
    @Volatile private var persisted = 0L
    private var needsBackup = false
    private var saving: ScheduledFuture<*>? = null

    val all: List<Chat>
        get() = state.chats

    /** Null while the user writes the first message of a new chat. */
    val current: Chat?
        get() = state.chats.firstOrNull { it.id == state.current }

    @JvmOverloads
    fun load(restored: ChatState? = null) {
        if (restored != null) {
            state = restored
            return
        }
        state =
            try {
                if (Files.notExists(file)) ChatState() else ChatJson.read(Files.readString(file))
            } catch (e: Exception) {
                scope.services.log("Chats were not read", e)
                needsBackup = !backup()
                scope.flash(
                    if (needsBackup)
                        tr(
                            "Could not read or back up chat history. Check folder permissions.",
                            "Не удалось прочитать историю чатов и сделать копию. Проверьте права на папку.",
                        )
                    else
                        tr(
                            "Could not read chat history. A backup is in the chat folder.",
                            "Не удалось прочитать историю. Копия сохранена в папке чатов.",
                        )
                )
                ChatState()
            }
    }

    private fun backup(): Boolean =
        runCatching {
                val standard = file.resolveSibling("state.broken.json")
                val target =
                    if (Files.notExists(standard)) standard
                    else file.resolveSibling("state.broken-${java.util.UUID.randomUUID()}.json")
                Files.copy(file, target)
            }
            .onFailure { scope.services.log("Unreadable chats were not copied", it) }
            .isSuccess

    private val saveError: String
        get() =
            tr(
                "Could not save chats. Check free space and permissions, then try again.",
                "Не удалось сохранить чаты. Проверьте свободное место и права на запись, затем повторите попытку.",
            )

    /** Writes the chats a moment later, so that a stream of changes becomes one write. */
    fun save(now: Boolean = false) {
        val snapshot = ++revision
        saving?.cancel(false)
        saving =
            scope.later(if (now) 0 else SAVE_DELAY) {
                if (revision != snapshot) return@later
                val text = ChatJson.write(state)
                submit {
                    if (!scope.disposed && !write(text, snapshot))
                        scope.ui { if (revision == snapshot) scope.flash(saveError) }
                }
            }
    }

    /** Check unsaved work before discarding editor drafts or shutting down a project. */
    fun readyToClose() = persisted == revision || saveAtOnce()

    /** Snapshot on the interface thread, then wait for durable storage on the sender thread. */
    internal fun checkpoint(): () -> Boolean {
        saving?.cancel(false)
        val snapshot = ++revision
        val text = ChatJson.write(state)
        return { write(text, snapshot) && persisted >= snapshot }
    }

    fun saveAtOnce(): Boolean {
        saving?.cancel(false)
        val snapshot = ++revision
        val saved = write(ChatJson.write(state), snapshot)
        if (!saved) scope.flash(saveError)
        return saved
    }

    private fun write(text: String, snapshot: Long): Boolean =
        synchronized(file) {
            // A cancelled timer may already have queued a writer behind the final save.
            if (snapshot != revision) return@synchronized true
            if (needsBackup) {
                if (!backup()) return@synchronized false
                needsBackup = false
            }
            runCatching {
                    writeAtomically(file, text)
                    persisted = snapshot
                }
                .onFailure { scope.services.log("Chats were not saved", it) }
                .isSuccess
        }

    fun open(chat: Chat?) {
        state.current = chat?.id
    }

    internal fun bind(chat: Chat) {
        if (chat !in state.chats) state.chats.add(0, chat)
        open(chat)
        save(true)
    }

    fun remove(chat: Chat) {
        state.chats.remove(chat)
        if (state.current == chat.id) state.current = null
    }

    fun rename(chat: Chat, title: String) {
        if (title.isBlank()) return
        chat.title = title.trim().clipLabel(120)
        changed()
    }

    /** Folder names are labels, never paths. An empty folder needs no saved record. */
    val folders: List<String>
        get() =
            all.map { it.folder }
                .filter { it.isNotEmpty() }
                .distinct()
                .sortedWith(String.CASE_INSENSITIVE_ORDER)

    /** Keep recency within each group without changing the order of the stored history. */
    fun groups(archived: Boolean): Map<String, List<Chat>> =
        all.filter { it.archived == archived }
            .sortedByDescending { it.pinned }
            .groupBy { it.folder }
            .toSortedMap(
                compareBy<String> { it.isEmpty() }.then(String.CASE_INSENSITIVE_ORDER).thenBy { it }
            )

    fun pin(chat: Chat, pinned: Boolean) {
        chat.pinned = pinned
        changed()
    }

    fun archive(chat: Chat, archived: Boolean) {
        chat.archived = archived
        changed()
    }

    fun move(chat: Chat, name: String) {
        val label = folderName(name)
        if (label.isEmpty() && name.isNotEmpty()) return
        chat.folder = folders.firstOrNull { it.equals(label, ignoreCase = true) } ?: label
        changed()
    }

    fun renameFolder(folder: String, name: String) {
        val label = folderName(name)
        if (folder.isEmpty() || label.isEmpty()) return
        if (folders.any { it != folder && it.equals(label, ignoreCase = true) }) {
            scope.flash(
                tr("A folder with this name already exists.", "Папка с таким именем уже есть.")
            )
            return
        }
        all.filter { it.folder == folder }.forEach { it.folder = label }
        changed()
    }

    private fun folderName(name: String) =
        name.trim().replace(Regex("\\s+"), " ").clipLabel(60).trimEnd()

    private fun changed() {
        save()
        scope.changed()
    }

    /** Adds a question with the beginning of its answer; the chat becomes the first one. */
    fun add(chat: Chat, question: Message, answer: Message) {
        chat.archived = false
        chat.messages.add(question)
        chat.messages.add(answer)
        if (chat.title.isEmpty())
            chat.title =
                titleOf(question.text).ifEmpty {
                    question.files.firstOrNull() ?: tr("New chat", "Новый чат")
                }
        chat.updated = answer.started
        state.chats.remove(chat)
        state.chats.add(0, chat)
    }

    companion object {
        private const val SAVE_DELAY = 800L
        private val CODE_BLOCK = Regex("```[\\s\\S]*?```")

        fun newId(): String =
            System.currentTimeMillis().toString(36) +
                "-" +
                (1..8).map { "abcdefghijklmnopqrstuvwxyz0123456789".random() }.joinToString("")

        /** A name for a chat from its first message. */
        fun titleOf(text: String): String =
            text
                .replace(CODE_BLOCK, " ")
                .replace(Regex("[`~]"), "")
                .trim()
                .replace(Regex("\\s+"), " ")
                .clipLabel(60)
    }
}

/** Keep the existing UTF-16 length limit without leaving half a character in state.json. */
internal fun String.clipLabel(limit: Int): String =
    take(limit).dropLastWhile { it.isHighSurrogate() }
