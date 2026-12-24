// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.settings

import java.net.URI
import java.security.SecureRandom
import java.util.HexFormat
import yuphy.desktop.common.tr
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
) {
    val ready: Boolean
        get() = Provider.normalize(baseUrl) != null && Models.valid(model.trim())

    val empty: Boolean
        get() = baseUrl.isBlank() && model.isBlank()

    /** "api.z.ai" */
    val host: String
        get() =
            Provider.normalize(baseUrl)?.let {
                runCatching { URI.create(it).authority }.getOrNull()
            } ?: baseUrl.trim()

    val title: String
        get() =
            name.trim().ifEmpty {
                models().firstOrNull()?.label() ?: host.ifEmpty { tr("New model", "Новая модель") }
            }

    fun models(): List<Models.Option> = Models.all(model, extraModels)

    companion object {
        /** The connection that older versions had as the only one. */
        const val FIRST = "main"

        fun newId(): String =
            HexFormat.of().formatHex(ByteArray(4).also { SecureRandom().nextBytes(it) })
    }
}
