// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.settings

import java.net.URI
import java.security.SecureRandom
import java.util.HexFormat
import yuphy.desktop.common.tr
import yuphy.engine.api.CodexModel
import yuphy.engine.llm.Efforts
import yuphy.engine.llm.Models
import yuphy.engine.llm.Provider

/**
 * An address with a key, a model and what this model can do. The key is not here: see
 * [yuphy.desktop.application.settings.ProviderKeys].
 */
data class Connection(
    val id: String = "",
    val name: String = "",
    val baseUrl: String = "",
    val model: String = "",
    val extraModels: String = "",
    val effort: String = "",
    val vision: Boolean = false,
    val contextTokens: Int = 128_000,
    val maxTokens: Int = 0,
    val extraHeaders: String = "",
    val extraParams: String = "",
    val codexModels: List<CodexModel> = emptyList(),
) {
    val codex: Boolean
        get() = baseUrl == Provider.CODEX

    val ready: Boolean
        get() = Provider.endpoint(baseUrl) != null && Models.valid(model.trim())

    val empty: Boolean
        get() = baseUrl.isBlank() && model.isBlank()

    /** "api.z.ai" */
    val host: String
        get() =
            if (codex) "Codex CLI"
            else
                Provider.normalize(baseUrl)?.let {
                    runCatching { URI.create(it).authority }.getOrNull()
                } ?: baseUrl.trim()

    val title: String
        get() =
            name.trim().ifEmpty {
                models().firstOrNull()?.label() ?: host.ifEmpty { tr("New model", "Новая модель") }
            }

    fun models(): List<Models.Option> {
        val options = Models.all(model, extraModels)
        if (!codex) return options
        val named = codexModels.associate { it.id() to it.label() }
        val all = linkedMapOf<String, String>()
        for (option in options) {
            val id = option.id()
            all[id] = if (option.label() == id) named[id] ?: id else option.label()
        }
        all[Provider.CODEX_DEFAULT] = "Codex CLI"
        for ((id, label) in named) all.putIfAbsent(id, label)
        return all.map { (id, label) -> Models.Option(id, label) }
    }

    fun efforts(id: String = model.trim(), fromSettings: String = effort) =
        Efforts.choices(id, fromSettings, if (codex) codexModels else emptyList())

    /** Only an explicit pick changes the connection's model. Keep a custom ID in the chat menu. */
    fun pickCodex(id: String): Connection {
        val old = model.trim()
        val keep =
            old != id &&
                old != Provider.CODEX_DEFAULT &&
                Models.valid(old) &&
                codexModels.none { it.id() == old } &&
                Models.all("", extraModels).none { it.id() == old }
        val extra =
            if (keep) listOf(extraModels, old).filter { it.isNotBlank() }.joinToString("\n")
            else extraModels
        return copy(model = id, extraModels = extra, effort = if (id == old) effort else "")
    }

    fun withCodexModels(models: List<CodexModel>): Connection {
        val selected = models.firstOrNull { it.id() == model.trim() }
        return copy(
            codexModels = models,
            effort = if (selected != null && effort !in selected.efforts()) "" else effort,
        )
    }

    companion object {
        /** The connection that older versions had as the only one. */
        const val FIRST = "main"

        fun newId(): String =
            HexFormat.of().formatHex(ByteArray(4).also { SecureRandom().nextBytes(it) })
    }
}
