// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import yuphy.desktop.application.settings.SettingsEditor
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Page

/** Language and motion work at once. Themes and colors are previewed until "Save". */
@Stable
internal class SettingsDraft(private val app: App) {
    private val editor = app.services.run { SettingsEditor(keys, providerKeys, bb) }

    var settings by mutableStateOf(app.settings)
    private val original = app.settings
    private var initialMcp: String? = null
    private var keyEdited = false
    var discarding by mutableStateOf(false)
        private set

    fun cancel() {
        when {
            discarding -> discarding = false
            keyEdited || settings != original || initialMcp != mcp -> discarding = true
            else -> app.settingsPage = null
        }
    }

    /** Null until it was read. */
    var mcp by mutableStateOf<String?>(null)

    /** Why the settings cannot be saved. */
    var problem by mutableStateOf<String?>(null)
        private set

    // ----------------------------------------------------- the open provider --

    private var shown by
        mutableStateOf(app.workspace?.selection?.connection?.id ?: settings.connectionId)
    val connection: Connection
        get() = settings.connection(shown)

    fun show(id: String) {
        shown = id
    }

    fun change(connection: Connection) {
        settings =
            settings.withConnections(
                settings.connections().map { if (it.id == connection.id) connection else it }
            )
    }

    // ---------------------------------------------------------------- keys --

    /** Keys that were read or changed here, by the id of the connection. */
    private val keys = mutableStateMapOf<String, String>()
    private val asked = HashMap<String, Int>()

    /** Null while it is being read. */
    fun keyOf(connection: Connection): String? = keys[connection.id]

    fun setKey(connection: Connection, key: String) {
        if (keys[connection.id] != key) keyEdited = true
        keys[connection.id] = key
    }

    fun copyKey(from: String, to: String) {
        keys[from]?.let { keys[to] = it }
    }

    /** Reads the key for the address as it is now; a key that is being typed stays. */
    fun loadKey(connection: Connection) {
        if (connection.id in keys) return
        val turn = (asked[connection.id] ?: 0) + 1
        asked[connection.id] = turn
        val all = settings.connections().map { if (it.id == connection.id) connection else it }
        app.background {
            val key = app.services.providerKeys.keyFor(connection, all)
            // a late answer about the previous address does not count
            app.ui {
                if (asked[connection.id] == turn && connection.id !in keys)
                    keys[connection.id] = key
            }
        }
    }

    /** The provider is another one: its key is another one too. */
    fun reloadKey(connection: Connection) {
        keys.remove(connection.id)
        loadKey(connection)
    }

    fun loadMcp() =
        app.background {
            val saved = app.services.keys.get(SettingsEditor.MCP)
            app.ui {
                if (mcp == null) {
                    initialMcp = saved
                    mcp = saved
                }
            }
        }

    // ---------------------------------------------------------------- saving --

    /** Closes the settings, or shows the page with a mistake. */
    fun save() {
        val wrong = editor.problem(settings, mcp)
        problem = wrong?.text
        if (wrong != null) return showMistake(wrong)
        val before = app.settings
        val after = editor.merge(settings, before).copy(theme = settings.theme)
        app.update { after }
        app.settingsPage = null
        val typed = keys.toMap()
        val servers = mcp
        app.background {
            val safe = editor.saveKeys(before, after, typed, servers)
            app.ui {
                if (servers != null && servers != initialMcp) app.mcpServersChanged()
                for (server in after.bb) app.bbModels.refresh(server, server !in before.bb)
                if (!safe)
                    app.flash(
                        tr(
                            "The protected storage of the system did not answer: the key is in a file only you can read.",
                            "Защищённое хранилище системы не ответило: ключ лежит в файле, доступном только вам.",
                        )
                    )
            }
        }
    }

    private fun showMistake(wrong: SettingsEditor.Problem) {
        if (wrong.connection.isNotEmpty()) shown = wrong.connection
        when (wrong.part) {
            SettingsEditor.Part.MODEL -> app.settingsPage = Page.MODEL
            SettingsEditor.Part.BB -> app.settingsPage = Page.BB
            SettingsEditor.Part.TEAM -> app.settingsPage = Page.TEAM
            // the message tells enough: the user has just been there
            SettingsEditor.Part.COMMITS,
            SettingsEditor.Part.MCP -> {}
        }
    }
}
