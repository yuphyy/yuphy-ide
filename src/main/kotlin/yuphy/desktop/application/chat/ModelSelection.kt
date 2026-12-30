// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.bb.bbModelName
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.chat.AccessTarget
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.domain.settings.ModelRef
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.domain.settings.modelMenu
import yuphy.engine.api.TeamSetup
import yuphy.engine.llm.Efforts

/**
 * Who answers the next message and how: the choices of the open chat, or of a chat that does not
 * exist yet.
 */
class ModelSelection(
    private val scope: ProjectScope,
    private val conversations: Conversations,
    private val revokeMcp: (Chat) -> Unit,
) {
    private val app = scope.services
    private val settings: Settings
        get() = app.settings.value

    /** Id of a connection or of a server of bb. */
    private var provider = ""
    /** One of its models; empty for the main one. */
    var model = ""
        private set

    var effort = ""
        private set

    var access = ""
        private set

    /** A server working outside the open project has its own permission modes. */
    private var bbModes: Map<String, String> = emptyMap()

    val bbMode: String
        get() = bb?.chatMode(bbModes).orEmpty()

    private var grant: AccessTarget? = null

    val fullOnce: Boolean
        get() = grant != null

    private fun target(
        id: String,
        model: String,
        alone: Boolean,
        teamId: String = this.teamId,
    ): AccessTarget {
        val server = server(id)
        return AccessTarget(
            model,
            alone,
            server,
            if (server == null) settings.connection(id) else null,
            teamId,
            if (alone || scope.talk || server?.mirror == false) TeamSetup.NONE
            else settings.team(teamId),
        )
    }

    fun target(chat: Chat) = target(chat.connection, chat.model, chat.alone, chat.teamId)

    fun allowOnce(on: Boolean) {
        grant =
            if (on && configured && (!scope.talk || bb != null)) target(now.place, model, alone)
            else null
        scope.changed()
    }

    internal fun takeGrant(): AccessTarget? = grant.also { grant = null }

    /** This chat does without the team. */
    var alone = false
        private set

    var teamId = ""
        private set

    val teams
        get() = if (scope.talk || !settings.team) emptyList() else settings.teams()

    fun useTeam(id: String) {
        if (teams.none { it.id == id }) return
        teamId = id
        workAlone(false)
    }

    /** The user has chosen something else for the chat that does not exist yet. */
    private var touched = false

    // ------------------------------------------------------------ who answers --

    /** A server of bb that can be used, by its id. */
    fun server(id: String): BbServer? =
        if (scope.taskId != null) null else settings.bb.firstOrNull { it.id == id && it.ready }

    /** The server of bb that gets the next message, or null when a model answers. */
    val bb: BbServer?
        get() =
            server(provider)
                ?: if (scope.taskId == null && settings.connections().none { it.ready })
                    settings.bb.firstOrNull { it.ready }
                else null

    /** The provider of the next message. */
    val connection: Connection
        get() = settings.connection(provider)

    /**
     * The settings may not have the chosen model any more: then the main one of the connection
     * answers.
     */
    val modelId: String
        get() = connection.let { c -> if (c.retains(model)) model else c.model.trim() }

    /** The agent of bb that answers here, in the words of bb. */
    val bbAgent: String
        get() {
            val server = bb ?: return ""
            val id = server.with(model, "").agent
            return app.bbModels?.agents(server)?.firstOrNull { it.id == id }?.name
                ?: server.agentName
        }

    /** Somebody can answer. */
    val configured: Boolean
        get() = bb != null || connection.ready

    /** Checking this computer's bb machine id can read files. */
    fun workPlace(server: BbServer?, show: (WorkPlace) -> Unit) {
        if (scope.talk || server == null || !server.mirror) {
            show(WorkPlace.of(scope.talk, server))
        } else {
            scope.background {
                val here = app.bb.worksHere(server)
                scope.ui { show(WorkPlace.of(false, server, here)) }
            }
        }
    }

    /** Some model can help with things that are only on this computer. */
    val hasLocalModel: Boolean
        get() = settings.connections().any { it.ready }

    /** Somebody can write a message for a commit. */
    val canWriteCommits: Boolean
        get() = exists(settings.writer().place)

    /** What is chosen here, for the settings. */
    val now: ModelRef
        get() = ModelRef(bb?.id ?: connection.id, model, effort)

    /** Whether new chats begin with what is chosen here. */
    val isMain: Boolean
        get() {
            val main = settings.main()
            return if (bb != null) main == now
            else
                main.place == connection.id &&
                    main.effort == effort &&
                    main.model.ifBlank { connection.model.trim() } == modelId
        }

    /** Agents this chat may give tasks to: an ordinary conversation has none. */
    val team: List<String>
        get() = if (scope.talk) emptyList() else settings.team(teamId).roles().map { it.name() }

    private fun exists(id: String): Boolean =
        server(id) != null || settings.connections().any { it.id == id && it.ready }

    // ------------------------------------------------------------ the choices --

    fun efforts(): List<Efforts.Choice> =
        bb?.let { app.bbModels?.efforts(it, model.ifEmpty { it.pick }) ?: emptyList() }
            ?: connection.efforts(modelId)

    /** Everything that can answer here: all the models of all the connections and servers of bb. */
    fun models(): List<ModelChoice> =
        modelsOfProviders() +
            if (scope.taskId != null) emptyList()
            else settings.bb.filter { it.ready }.flatMap(::modelsOf)

    private fun modelsOfProviders(): List<ModelChoice> {
        val chosen = if (bb == null) connection.id else ""
        val selected = if (chosen.isNotEmpty()) modelId else ""
        val main = settings.main()
        return settings.modelMenu(chosen, selected).map { item ->
            val c = item.connection
            ModelChoice(
                c.id,
                item.id,
                item.label,
                item.hint,
                chosen = c.id == chosen && item.actual == selected,
                main = c.id == main.place && item.actual == main.model.ifEmpty { c.model.trim() },
            )
        }
    }

    /** Approved tasks use the exact stored identifier even when an alias is hidden in a menu. */
    internal fun assignedModel(key: String): ModelChoice? {
        val place = key.substringBefore('/')
        val id = key.substringAfter('/', "")
        if (
            settings.connections().none {
                it.id == place && it.models().any { option -> option.id() == id }
            }
        )
            return null
        return settings
            .modelMenu(place, id)
            .firstOrNull { it.connection.id == place && it.actual == id }
            ?.let { ModelChoice(place, it.id, it.label, it.hint, false) }
    }

    private fun modelsOf(server: BbServer): List<ModelChoice> {
        val here = server.id == bb?.id
        val main = settings.main()
        val offered = (app.bbModels?.options(server) ?: emptyList()).map { it.id }
        // the server may have stopped offering what the chat has chosen
        val gone =
            if (here && model.isNotEmpty() && model !in offered) listOf(model) else emptyList()
        val hint =
            listOf(
                    tr("agent on a server", "агент на сервере"),
                    server.agentName,
                    server.projectName,
                )
                .filter { it.isNotEmpty() }
                .joinToString(" · ")
        val itself =
            ModelChoice(
                server.id,
                "",
                server.title,
                hint,
                here && model.isEmpty(),
                server.title,
                main == ModelRef(server.id, "", main.effort),
            )
        return listOf(itself) +
            (gone + offered).map {
                ModelChoice(
                    server.id,
                    it,
                    app.bbModelName(server, it),
                    "",
                    here && it == model,
                    server.title,
                    main == ModelRef(server.id, it, main.effort),
                )
            }
    }

    fun use(choice: ModelChoice) {
        grant = null
        if (scope.taskId != null && (provider != choice.connection || model != choice.model))
            conversations.current?.let(revokeMcp)
        val changed = provider != choice.connection || model != choice.model
        provider = choice.connection
        model = choice.model
        choose(effort = if (changed && connection.codex && bb == null) "" else effort)
    }

    /** The first choice for work that is only possible on this computer. */
    fun useLocalModel() {
        if (bb == null) return
        val all = models().filter { it.group.isEmpty() }
        (all.firstOrNull { it.main } ?: all.firstOrNull())?.let(::use)
    }

    fun workAlone(on: Boolean) {
        grant = null
        alone = on
        rememberChoice()
    }

    fun choose(effort: String? = null, access: String = this.access) {
        if (effort == null || this.access != access) grant = null
        if (effort != null) {
            val possible = efforts()
            this.effort = if (possible.any { it.value() == effort }) effort else ""
        }
        if (this.access != access) conversations.current?.let(revokeMcp)
        this.access = access
        rememberChoice()
    }

    fun chooseBbMode(mode: String) {
        val server = bb ?: return
        if ((!scope.talk && server.mirror) || mode !in BbServer.MODES) return
        grant = null
        bbModes = if (mode.isEmpty()) bbModes - server.id else bbModes + (server.id to mode)
        rememberChoice()
    }

    private fun rememberChoice() {
        touched = true
        conversations.current?.let {
            writeTo(it)
            conversations.save()
        }
        scope.changed()
    }

    /** The chat remembers what is chosen. */
    fun writeTo(chat: Chat) {
        chat.connection = provider
        chat.model = model
        chat.effort = effort
        chat.access = access
        chat.bbModes = bbModes
        chat.alone = alone
        chat.teamId = teamId
    }

    // ----------------------------------------------------- chats and settings --

    /** A new chat begins with the main model. */
    fun beginWithMain() {
        grant = null
        access = ""
        bbModes = emptyMap()
        alone = false
        teamId = ""
        touched = false
        useMain()
    }

    private fun useMain() {
        val main = settings.main()
        if (scope.taskId != null && !exists(main.place)) {
            provider = settings.connections().firstOrNull { it.ready }?.id.orEmpty()
            model = ""
            effort = ""
            return
        }
        provider = main.place
        model = main.model
        effort = main.effort
    }

    /** Takes the choices of the open chat. */
    fun recall() {
        val chat = conversations.current ?: return
        settle(chat)
        provider = chat.connection
        model = chat.model
        effort = chat.effort
        access = chat.access
        bbModes = chat.bbModes
        alone = chat.alone
        teamId = chat.teamId
    }

    /** The main model takes the place of one that is not in the settings any more. */
    fun settle(chat: Chat) {
        if (chat.teamId.isNotEmpty() && settings.extraTeams.none { it.id == chat.teamId }) {
            chat.teamId = ""
            chat.alone = true
        }
        if (scope.taskId != null) {
            if (chat.connection.isEmpty() && chat.messages.isEmpty()) {
                chat.connection = settings.connections().firstOrNull { it.ready }?.id.orEmpty()
            }
            return
        }
        if (exists(chat.connection)) return
        val main = settings.main()
        if (main.place == chat.connection) return
        chat.connection = main.place
        chat.model = main.model
        chat.effort = main.effort
    }

    /** The settings are different now. */
    fun settingsChanged() {
        if (teamId.isNotEmpty() && settings.extraTeams.none { it.id == teamId }) {
            teamId = ""
            alone = true
        }
        if (conversations.current != null) recall()
        else if (!touched || !exists(provider)) useMain()
        if (grant != null && grant != target(now.place, model, alone)) grant = null
        scope.changed()
    }
}
