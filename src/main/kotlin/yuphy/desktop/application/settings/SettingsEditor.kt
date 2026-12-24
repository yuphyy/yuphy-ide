// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.settings

import yuphy.desktop.application.port.BbConnector
import yuphy.desktop.application.port.KeyStore
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Settings
import yuphy.engine.llm.Provider
import yuphy.engine.mcp.McpConfig

/** Checks changed settings and saves them together with the keys. */
class SettingsEditor(
    private val keys: KeyStore,
    private val providerKeys: ProviderKeys,
    private val bb: BbConnector,
) {
    enum class Part {
        COMMITS,
        MCP,
        MODEL,
        BB,
        TEAM,
    }

    /** @param connection id of the provider the mistake is in, or an empty string */
    class Problem(val part: Part, val text: String, val connection: String = "")

    /** The first mistake, or null when everything can be saved. */
    fun problem(edited: Settings, mcp: String?): Problem? =
        edited.gitStyle().problem()?.let { Problem(Part.COMMITS, it) }
            ?: runCatching { McpConfig.parse(mcp, emptyMap()) }
                .exceptionOrNull()
                ?.let { Problem(Part.MCP, it.message ?: it.toString()) }
            ?: wrongAddress(edited)
            ?: wrongServer(edited)
            ?: edited.teamProblem()?.let { Problem(Part.TEAM, it) }

    private fun wrongAddress(edited: Settings): Problem? {
        val wrong =
            edited.connections().firstOrNull {
                it.baseUrl.isNotBlank() && Provider.normalize(it.baseUrl) == null
            } ?: return null
        return Problem(
            Part.MODEL,
            tr(
                "The address must look like https://host/v1",
                "Адрес должен выглядеть так: https://host/v1",
            ),
            wrong.id,
        )
    }

    private fun wrongServer(edited: Settings): Problem? {
        val wrong = edited.bb.firstOrNull { !it.empty && !it.ready } ?: return null
        val why =
            if (wrong.ssh)
                tr(
                    "the server must look like user@host or be a name from ~/.ssh/config",
                    "сервер должен выглядеть как user@host или быть именем из ~/.ssh/config",
                )
            else
                tr(
                    "the address must look like https://host",
                    "адрес должен выглядеть так: https://host",
                )
        return Problem(Part.BB, wrong.title + ": " + why)
    }

    /**
     * What will be saved: without empty providers and servers, and with everything that is changed
     * outside the settings as it is [now].
     */
    fun merge(edited: Settings, now: Settings): Settings =
        edited
            .withConnections(edited.connections().filterNot { it.empty })
            .copy(
                bb = edited.bb.filterNot { it.empty && it.ssh },
                language = now.language,
                theme = now.theme,
                animations = now.animations,
                recent = now.recent,
                width = now.width,
                height = now.height,
                sideWidth = now.sideWidth,
                codeWidth = now.codeWidth,
                consoleHeight = now.consoleHeight,
            )

    /**
     * Puts keys and sign-ins in order after the settings have become others. Slow.
     *
     * @param typed keys that were read or changed, by the id of the connection
     * @param mcp settings of MCP servers, or null when they were not opened
     * @return false when the protected storage did not work and a key is in a plain file
     */
    fun saveKeys(
        before: Settings,
        after: Settings,
        typed: Map<String, String>,
        mcp: String?,
    ): Boolean {
        val removed =
            before.connections().filter { old -> after.connections().none { it.id == old.id } }
        var safe = true
        for (c in after.connections().filterNot { it.empty }) {
            val key = typed[c.id]?.trim()
            if (key != null) safe = providerKeys.setKey(c, key) && safe
            // it may have used the key of a connection that is removed now
            val inherited = if (key.isNullOrEmpty()) providerKeys.keyFor(c, removed) else ""
            if (inherited.isNotEmpty()) safe = providerKeys.setKey(c, inherited) && safe
        }
        removed.forEach { providerKeys.setKey(it, "") }
        before.bb.filter { old -> after.bb.none { it.id == old.id } }.forEach(bb::signOut)
        if (mcp != null && mcp != keys.get(MCP)) safe = keys.set(MCP, mcp) && safe
        return safe
    }

    companion object {
        /** The name of the MCP settings in the protected storage. */
        const val MCP = "mcp"
    }
}
