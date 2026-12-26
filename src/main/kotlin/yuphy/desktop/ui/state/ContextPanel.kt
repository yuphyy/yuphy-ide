// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import yuphy.desktop.application.chat.ContextPreference
import yuphy.desktop.application.chat.ContextPreview
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel

/** A project preference allows previews. Only the explicit send button consumes one. */
internal class ContextPanel(private val app: App) {
    var owner by mutableStateOf<Workspace?>(null)
        private set

    var enabled by mutableStateOf<Boolean?>(null)
        private set

    var preview by mutableStateOf<ContextPreview?>(null)
        private set

    var problem by mutableStateOf<String?>(null)
        private set

    private var operation by mutableStateOf<Cancel?>(null)
    val busy
        get() = operation != null

    private var nextRefresh = 0L

    fun show(w: Workspace) {
        if (w.scope.taskId == null || w !== app.workspace || busy) return
        owner = w
        enabled = null
        loadPreference(null)
    }

    fun close() {
        operation?.cancel()
        operation = null
        owner = null
        preview = null
        problem = null
        enabled = null
    }

    fun preference(change: Boolean) = loadPreference(change)

    private fun loadPreference(change: Boolean?) {
        val w = owner ?: return
        load({ token ->
            val current = SharedContext(app.services, token).task(w.base)
            val preference = ContextPreference(app.services, current)
            token.check()
            if (change == null) preference.read() != null else preference.set(change) != null
        }) {
            enabled = it
        }
    }

    fun refresh() {
        val w = owner ?: return
        if (busy || enabled != true || w !== app.workspace) return
        val now = System.nanoTime()
        if (nextRefresh != 0L && now - nextRefresh < 0) {
            problem =
                tr(
                    "Wait a few seconds before refreshing.",
                    "Перед обновлением подождите несколько секунд.",
                )
            return
        }
        nextRefresh = now + 5_000_000_000L
        val live =
            app.projects
                .mapNotNull { workspace ->
                    val id = workspace.scope.taskId ?: return@mapNotNull null
                    val chat = workspace.chat ?: return@mapNotNull null
                    if (chat.id != id) return@mapNotNull null
                    id to
                        taskFacts(
                            chat,
                            workspace.answers.anyBusy,
                            workspace.answers.needsUser(chat),
                        )
                }
                .toMap()
        load({ SharedContext(app.services, it).preview(w.base, live) }) { data ->
            if (w.chat != null) preview = w.contextPreview(data)
        }
    }

    fun send() {
        val w = owner ?: return
        val current = preview ?: return
        if (busy || enabled != true || w !== app.workspace) return
        if (w.answers.submitShared(current)) {
            close()
            app.focusComposer()
        } else {
            preview = null
            problem =
                tr(
                    "The request or preview changed. Refresh before sending.",
                    "Запрос или снимок изменился. Обновите перед отправкой.",
                )
        }
    }

    private fun <T> load(work: (Cancel) -> T, done: (T) -> Unit) {
        if (busy) return
        val token = Cancel()
        operation = token
        problem = null
        preview = null
        app.background {
            val result = runCatching { work(token) }
            app.ui {
                if (operation !== token) return@ui
                operation = null
                if (owner !== app.workspace) {
                    close()
                    return@ui
                }
                result.fold(done) {
                    // Exceptions from Git, storage and JSON may contain private text.
                    problem =
                        tr(
                            "Cannot verify the project or read local data. Check Git and reopen this panel. Nothing was sent.",
                            "Не удалось проверить проект или прочитать локальные данные. Проверьте Git и откройте панель заново. Ничего не отправлено.",
                        )
                }
            }
        }
    }
}
