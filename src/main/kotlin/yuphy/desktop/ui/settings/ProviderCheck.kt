// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.runtime.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.ui.state.App
import yuphy.engine.api.AgentConfig
import yuphy.engine.common.Cancel
import yuphy.engine.llm.CodexCatalog
import yuphy.engine.llm.ConnectionCheck
import yuphy.engine.llm.LlmException

/** What is asked from a provider: the settings as they are at this moment and the key. */
internal class ConnectionCheckInput(
    val config: AgentConfig,
    val key: String,
    val connection: Connection,
)

/** Asks a provider whether the settings are right and which models it has. */
@Stable
internal class ProviderCheck(
    private val app: App,
    private val now: () -> ConnectionCheckInput,
    private val change: (Connection) -> Unit,
) {
    var verdict by mutableStateOf<Verdict?>(null)
        private set

    var busy by mutableStateOf(false)
        private set

    /** Null until the user asks for them. */
    var models by mutableStateOf<List<String>?>(null)
        private set

    private var discovery by mutableStateOf<Cancel?>(null)
    private var probe by mutableStateOf<Cancel?>(null)
    private var probing: Connection? = null
    val checkingCodex
        get() = probe != null

    private fun current(before: Connection): Boolean {
        val c = now().connection
        return c.id == before.id &&
            c.baseUrl == before.baseUrl &&
            c.model == before.model &&
            c.effort == before.effort
    }

    val loadingCodex
        get() = discovery != null

    var pickingCodex by mutableStateOf(false)

    fun loadCodex() {
        val before = now().connection
        if (busy || !before.codex) return
        val request = Cancel()
        discovery = request
        busy = true
        verdict =
            Verdict(tr("Loading models from Codex CLI…", "Загружаю модели из Codex CLI…"), null)
        app.background {
            var signedIn = false
            val result = runCatching {
                CodexCatalog.load(app.services, request) {
                    signedIn = true
                    app.ui {
                        if (request === discovery && current(before)) app.codexChecks.signedIn(true)
                    }
                }
            }
            app.ui {
                if (request !== discovery) return@ui
                discovery = null
                busy = false
                verdict = null
                val current = now().connection
                if (!current.codex || !current(before)) return@ui
                val authFailed =
                    (result.exceptionOrNull() as? LlmException)?.kind() == LlmException.Kind.AUTH
                if (signedIn) app.codexChecks.listed(result.isSuccess)
                else if (authFailed) app.codexChecks.signedIn(false)
                result.fold(
                    { catalog ->
                        change(current.withCodexModels(catalog))
                        pickingCodex = true
                    },
                    { error ->
                        // Only the fixed CLI diagnostics are safe for the window or log.
                        val message =
                            (error as? LlmException)?.message
                                ?: tr(
                                    "Could not load Codex models. Try again or enter a model ID.",
                                    "Не удалось загрузить модели Codex. Повторите попытку или введите ID модели.",
                                )
                        verdict = Verdict(message, false)
                    },
                )
            }
        }
    }

    fun cancelCodex() {
        val request = discovery ?: probe ?: return
        if (discovery != null) app.codexChecks.listed(null)
        probing?.let { app.codexChecks.checked(it, null) }
        probing = null
        probe = null
        discovery = null
        busy = false
        verdict = null
        app.background { request.cancel() }
    }

    private fun checkCodex(input: ConnectionCheckInput) {
        val request = Cancel()
        probe = request
        probing = input.connection
        busy = true
        verdict = Verdict(tr("Waiting for check/ok…", "Ожидание check/ok…"), null)
        app.background {
            val answer =
                runCatching {
                        ConnectionCheck.run(
                            app.services.httpClient(),
                            input.config,
                            "",
                            app.services,
                            request,
                        )
                    }
                    .getOrNull()
            app.ui {
                if (request !== probe) return@ui
                busy = false
                probe = null
                probing = null
                verdict = null
                if (!current(input.connection)) return@ui
                val ok = answer?.ok() == true
                app.codexChecks.checked(input.connection, ok)
                verdict =
                    Verdict(
                        answer?.text()
                            ?: tr("Could not check Codex CLI.", "Не удалось проверить Codex CLI."),
                        ok,
                    )
            }
        }
    }

    private fun ask(work: (AgentConfig, String) -> Unit) {
        if (busy) return
        busy = true
        verdict = Verdict(tr("Asking the provider…", "Спрашиваю провайдера…"), null)
        val input = now()
        app.background {
            try {
                work(input.config, input.key)
            } catch (e: LlmException) {
                app.ui { verdict = Verdict(e.message ?: "", false) }
            } finally {
                app.ui { busy = false }
            }
        }
    }

    fun loadModels() = ask { config, key ->
        val list = ConnectionCheck.models(app.services.httpClient(), config, key)
        app.ui {
            models = list
            verdict =
                if (list.isEmpty())
                    Verdict(
                        tr(
                            "The provider gave an empty list. Enter the name by hand.",
                            "Провайдер вернул пустой список. Введите имя вручную.",
                        ),
                        null,
                    )
                else null
        }
    }

    fun closeModels() {
        models = null
    }

    /**
     * Sends a small question. The provider may answer at a slightly different address: then it is
     * corrected.
     */
    fun run() {
        if (busy) return
        val input = now()
        if (input.connection.codex) return checkCodex(input)
        ask { config, key ->
            val outcome = ConnectionCheck.run(app.services.httpClient(), config, key, app.services)
            app.ui {
                val connection = now().connection
                if (connection.baseUrl != config.baseUrl() || connection.model != config.model())
                    return@ui
                verdict = Verdict(outcome.text(), outcome.ok())
                if (
                    outcome.ok() &&
                        outcome.baseUrl() != null &&
                        outcome.baseUrl() != connection.baseUrl
                )
                    change(connection.copy(baseUrl = outcome.baseUrl()))
            }
        }
    }
}
