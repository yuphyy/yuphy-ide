// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.concurrent.ScheduledFuture
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.chat.Conversations
import yuphy.desktop.application.chat.MessageDraft
import yuphy.desktop.application.chat.configuredSecrets
import yuphy.desktop.application.editor.EditorTabs
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.engine.common.Secrecy

/** No attachment paths, access modes, queue, file contents or executable requests. */
internal class WorkspaceSession(
    private val scope: ProjectScope,
    private val chats: Conversations,
    private val draft: MessageDraft,
    private val editor: EditorTabs,
) {
    private data class Place(
        val name: String,
        val row: Int,
        val offset: Int,
        val caret: Int,
        val scroll: Int,
    )

    private data class Snapshot(
        val project: String,
        val words: Map<String, String>,
        val tabs: List<Place>,
        val current: String?,
        val visible: Boolean,
    )

    private val file = scope.dataDir.resolve("session.json")
    private var pending: ScheduledFuture<*>? = null
    @Volatile private var revision = 0L
    private var last: Snapshot? = null
    private var loading: Snapshot? = null

    fun load() {
        if (Files.isRegularFile(file, NOFOLLOW_LINKS)) {
            runCatching {
                    val session = gson.fromJson(Files.readString(file), Snapshot::class.java)
                    require(session.project == scope.project.key())
                    val words =
                        session.words.filter { (id, text) ->
                            (id.isEmpty() && scope.taskId == null ||
                                chats.all.any { it.id == id }) &&
                                (scope.taskId == null || scope.taskId == id) &&
                                (text.isNotEmpty() || scope.taskId != null)
                        }
                    draft.restore(words, chats.current?.id)
                    if (!scope.talk && session.tabs.isNotEmpty()) restore(session)
                }
                .onFailure {
                    scope.flash(
                        tr(
                            "Could not restore the previous session.",
                            "Не удалось восстановить предыдущий сеанс.",
                        )
                    )
                }
        }
        draft.onTextChange = ::schedule
    }

    private fun restore(session: Snapshot) {
        loading = session
        scope.background {
            val base = scope.base
            val tabs =
                session.tabs
                    .mapNotNull { saved ->
                        runCatching {
                                val name = saved.name
                                val relative = Path.of(name)
                                val path = base.resolve(relative)
                                if (
                                    relative.isAbsolute ||
                                        path.normalize() != path ||
                                        !path.startsWith(base) ||
                                        relative.any { it.toString().equals(".git", true) } ||
                                        Secrecy.isSecretFile(name) ||
                                        !Files.isRegularFile(path, NOFOLLOW_LINKS) ||
                                        path.toRealPath() != base.toRealPath().resolve(relative)
                                )
                                    return@runCatching null
                                Tab.OpenFile(path, name).apply {
                                    firstRow = saved.row.coerceIn(0, 1_000_000)
                                    rowOffset = saved.offset.coerceIn(0, 10000)
                                    caret = saved.caret.coerceAtLeast(0)
                                    editScroll = saved.scroll.coerceAtLeast(0)
                                }
                            }
                            .getOrNull()
                    }
                    .distinctBy { it.file }
            scope.ui {
                loading = null
                editor.restore(tabs, session.current, session.visible)
            }
        }
    }

    private fun snapshot(): Snapshot {
        val drafts = draft.words(chats.current?.id)
        loading?.let { if (editor.tabs.isEmpty()) return it.copy(words = drafts) }
        val visible =
            editor.tabs.filterIsInstance<Tab.OpenFile>().filter {
                it.file.startsWith(scope.base) && !Secrecy.isSecretFile(it.name)
            }
        val tabs =
            visible.map { Place(it.name, it.firstRow, it.rowOffset, it.caret, it.editScroll) }
        return Snapshot(
            scope.project.key(),
            drafts,
            tabs,
            visible.firstOrNull { it === editor.current }?.name,
            editor.visible,
        )
    }

    private fun schedule() {
        last = null
        val id = ++revision
        pending?.cancel(false)
        pending =
            scope.later(650) {
                if (id != revision) return@later
                val state = snapshot()
                scope.execute { if (!write(state, id)) scope.ui { if (id == revision) warn() } }
            }
    }

    fun save(): Boolean {
        pending?.cancel(false)
        val id = ++revision
        val state = snapshot()
        if (last == state) return true
        if (write(state, id)) {
            last = state
            return true
        }
        warn()
        return false
    }

    private fun warn() =
        scope.flash(
            tr(
                "Could not save drafts and tabs. Check folder permissions and free space, then try again.",
                "Не удалось сохранить черновики и вкладки. Проверьте права и свободное место, затем повторите попытку.",
            )
        )

    private fun write(state: Snapshot, id: Long): Boolean =
        synchronized(file) {
            if (id != revision) return@synchronized true
            runCatching {
                    if (state.words.isEmpty() && state.tabs.isEmpty()) Files.deleteIfExists(file)
                    else {
                        val keys =
                            if (state.words.isEmpty()) emptySet()
                            else scope.services.configuredSecrets(scope.services.settings.value)
                        val safe =
                            state.words.mapValues { (_, text) ->
                                keys.fold(Secrecy.mask(text)) { result, key ->
                                    Secrecy.mask(result, key)
                                }
                            }
                        writeAtomically(file, gson.toJson(state.copy(words = safe)))
                    }
                }
                .isSuccess
        }

    private companion object {
        val gson = Gson()
    }
}
