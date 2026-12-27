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
            val result = runCatching { CodexCatalog.load(app.services, request) }
            app.ui {
                if (request !== discovery) return@ui
                discovery = null
                busy = false
                verdict = null
                val current = now().connection
                if (!current.codex || current.id != before.id || current.model != before.model)
                    return@ui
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
        val request = discovery ?: return
        discovery = null
        busy = false
        verdict = null
        app.background { request.cancel() }
    }

    private fun ask(work: (AgentConfig, String) -> Unit) {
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
    fun run() = ask { config, key ->
        val outcome = ConnectionCheck.run(app.services.httpClient(), config, key, app.services)
        app.ui {
            val connection = now().connection
            if (connection.baseUrl != config.baseUrl() || connection.model != config.model())
                return@ui
            verdict = Verdict(outcome.text(), outcome.ok())
            if (
                outcome.ok() && outcome.baseUrl() != null && outcome.baseUrl() != connection.baseUrl
            )
                change(connection.copy(baseUrl = outcome.baseUrl()))
        }
    }
}
