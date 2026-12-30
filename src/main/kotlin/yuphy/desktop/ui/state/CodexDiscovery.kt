// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Connection
import yuphy.engine.api.CodexModel
import yuphy.engine.common.Cancel
import yuphy.engine.llm.CodexCatalog
import yuphy.engine.llm.LlmException

/** One user-initiated listing. No prompt, conversation, key or project directory. */
internal class CodexDiscovery(private val app: App) {
    private var request by mutableStateOf<Cancel?>(null)
    val busy
        get() = request != null

    fun load(current: () -> Boolean, done: (Result<List<CodexModel>>) -> Unit) {
        if (busy) return
        val token = Cancel()
        request = token
        app.background {
            var signedIn = false
            val result = runCatching {
                CodexCatalog.load(app.services, token) {
                    signedIn = true
                    app.ui { if (token === request && current()) app.codexChecks.signedIn(true) }
                }
            }
            app.ui {
                if (token !== request) return@ui
                request = null
                if (current()) {
                    if (signedIn) app.codexChecks.listed(result.isSuccess)
                    else if (
                        (result.exceptionOrNull() as? LlmException)?.kind() ==
                            LlmException.Kind.AUTH
                    )
                        app.codexChecks.signedIn(false)
                }
                done(result)
            }
        }
    }

    fun stop() {
        val token = request ?: return
        request = null
        app.codexChecks.listed(null)
        app.background { token.cancel() }
    }

    fun refresh(connection: Connection) {
        if (busy || !connection.codex) return
        fun current() = app.settingsPage == null && connection in app.settings.connections()
        if (!current()) return
        app.flash(tr("Loading Codex models…", "Загружаю модели Codex…"))
        load(::current) { result ->
            if (!current()) return@load
            result.fold(
                { models ->
                    val next = connection.withCodexModels(models)
                    app.update { settings ->
                        settings.withConnections(
                            settings.connections().map { if (it == connection) next else it }
                        )
                    }
                    app.flash(
                        if (next.effort != connection.effort) resetLevel
                        else
                            tr("Codex models updated", "Список моделей Codex обновлён") +
                                " · " +
                                models.size
                    )
                },
                { app.flash(problem(it)) },
            )
        }
    }

    companion object {
        val resetLevel
            get() =
                tr(
                    "The previous level is no longer listed. This connection now uses Auto.",
                    "Прежний уровень больше не указан. Подключение перешло на «Авто».",
                )

        fun problem(error: Throwable) =
            (error as? LlmException)?.message
                ?: tr(
                    "Could not load Codex models. Try again or enter a model ID.",
                    "Не удалось загрузить модели Codex. Повторите попытку или введите ID модели.",
                )
    }
}
