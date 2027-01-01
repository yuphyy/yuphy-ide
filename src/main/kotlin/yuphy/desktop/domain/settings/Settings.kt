// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.settings

import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.engine.api.Access
import yuphy.engine.api.AgentConfig
import yuphy.engine.api.CodexModel
import yuphy.engine.api.Role
import yuphy.engine.api.TeamSetup
import yuphy.engine.git.GitStyle

/**
 * Settings of the program, kept as readable JSON. Keys and MCP servers are not here: see
 * [yuphy.desktop.application.port.KeyStore].
 */
data class Settings(
    val language: String = "en",
    val theme: String = "dark",
    val animations: Boolean = true,
    val customThemes: Set<String> = emptySet(),
    val themeColors: Map<String, String> = emptyMap(),
    /** "code": work with a project, "chat": ordinary conversations. */
    val mode: String = "code",
    val baseUrl: String = "",
    val model: String = "",
    val extraModels: String = "",
    val effort: String = "",
    /**
     * The fields above and the limits below belong to the main connection; [more] holds the others.
     */
    val connectionId: String = Connection.FIRST,
    /**
     * Who answers first, see [main]: id of a connection or of a server of bb, one of its models and
     * how much it thinks.
     */
    val mainId: String = "",
    val mainModel: String = "",
    val mainEffort: String = "",
    val connectionName: String = "",
    val more: List<Connection> = emptyList(),
    /** Servers of bb: they stand among the models of a chat. */
    val bb: List<BbServer> = emptyList(),
    val team: Boolean = false,
    val teamName: String = "",
    val extraTeams: List<AgentTeam> = emptyList(),
    val members: List<TeamMember> = emptyList(),
    /** Agents may propose notes for AGENTS.md. */
    val memory: Boolean = true,
    /** How many times a reviewer may return the work. */
    val returns: Int = 2,
    val access: String = "ask",
    val web: Boolean = false,
    val vision: Boolean = false,
    val contextTokens: Int = 128_000,
    val maxTokens: Int = 0,
    val maxSteps: Int = 100,
    val extraHeaders: String = "",
    val extraParams: String = "",
    val extraPrompt: String = "",
    val disabledSkills: Set<String> = emptySet(),
    val autoSkills: Boolean = true,
    /** Who writes messages for commits; empty: the main one. */
    val commitId: String = "",
    val commitModel: String = "",
    val commitTemplate: String = "",
    val branchTemplate: String = "",
    val taskPattern: String = "",
    val commitLanguage: String = "",
    val commitBody: Boolean = false,
    val commitRules: String = "",
    val gitProjects: Set<String> = emptySet(),
    val recent: List<String> = emptyList(),
    val width: Int = 1440,
    val height: Int = 900,
    val sideWidth: Int = 252,
    val codeWidth: Int = 580,
    val consoleHeight: Int = 208,
    val codexModels: List<CodexModel> = emptyList(),
    val responses: Boolean = false,
    val pdfModel: String = "",
    val pdfGraphics: Boolean = false,
) {
    fun gitStyle() =
        GitStyle(
            commitTemplate.trim(),
            branchTemplate.trim(),
            taskPattern.trim().ifEmpty { GitStyle.TASK },
            commitLanguage,
            commitBody,
            commitRules.trim(),
        )

    /** Providers with their models; servers of bb stand apart. */
    fun connections(): List<Connection> =
        listOf(
            Connection(
                connectionId,
                connectionName,
                baseUrl,
                model,
                extraModels,
                effort,
                vision,
                contextTokens,
                maxTokens,
                extraHeaders,
                extraParams,
                codexModels,
                responses,
                pdfModel,
                pdfGraphics,
            )
        ) + more

    fun withConnections(list: List<Connection>): Settings =
        (list.firstOrNull() ?: Connection(Connection.FIRST)).let { m ->
            copy(
                connectionId = m.id,
                connectionName = m.name,
                baseUrl = m.baseUrl,
                model = m.model,
                extraModels = m.extraModels,
                effort = m.effort,
                vision = m.vision,
                contextTokens = m.contextTokens,
                maxTokens = m.maxTokens,
                extraHeaders = m.extraHeaders,
                extraParams = m.extraParams,
                codexModels = m.codexModels,
                responses = m.responses,
                pdfModel = m.pdfModel,
                pdfGraphics = m.pdfGraphics,
                more = list.drop(1),
            )
        }

    /** The main one when there is no such id: a chat may remember a connection that is removed. */
    fun connection(id: String?): Connection =
        connections().let { all ->
            all.firstOrNull { it.id == id } ?: all.firstOrNull { it.id == mainId } ?: all[0]
        }

    /** Null when it is not in the settings any more or is not filled in. */
    private fun who(id: String, model: String, effort: String): ModelRef? =
        if (bb.any { it.id == id && it.ready }) ModelRef(id, model, effort)
        else
            connections()
                .firstOrNull { it.id == id && it.ready }
                ?.let { c ->
                    if (model.isEmpty() || c.retains(model)) ModelRef(id, model, effort)
                    else ModelRef(id, "", "")
                }

    /**
     * The one new chats begin with: a model of any provider or an agent of bb. When it is gone, the
     * first one that can answer.
     */
    fun main(): ModelRef =
        who(mainId, mainModel, mainEffort)
            ?: ModelRef(
                (connections().firstOrNull { it.ready }?.id ?: bb.firstOrNull { it.ready }?.id)
                    ?: connectionId,
                "",
                "",
            )

    fun withMain(w: ModelRef): Settings =
        copy(mainId = w.place, mainModel = w.model, mainEffort = w.effort)

    /** The one that writes messages for commits. */
    fun writer(): ModelRef = who(commitId, commitModel, "") ?: main()

    fun teams() = listOf(AgentTeam("", teamName, members, returns)) + extraTeams

    fun withTeam(value: AgentTeam): Settings =
        when {
            value.id.isEmpty() ->
                copy(teamName = value.name, members = value.members, returns = value.returns)
            extraTeams.none { it.id == value.id } -> copy(extraTeams = extraTeams + value)
            else -> copy(extraTeams = extraTeams.map { if (it.id == value.id) value else it })
        }

    fun teamProblem(): String? {
        val names = mutableSetOf<String>()
        for (group in teams()) {
            if (!names.add(group.title.lowercase()))
                return tr(
                    "Choose a different name for team “${group.title}”.",
                    "Выберите другое название для команды «${group.title}».",
                )
            group.problem()?.let {
                return group.title + " · " + it
            }
        }
        return null
    }

    /** Agents without a connection that still exists work with the model of the chat. */
    fun team(id: String = ""): TeamSetup {
        if (!team) return TeamSetup.NONE
        val group = teams().firstOrNull { it.id == id } ?: return TeamSetup.NONE
        val all = connections().associateBy { it.id }
        return TeamSetup(
            group.members
                .filter { it.on && it.name.isNotBlank() }
                .map { m ->
                    val c = all[m.connection]
                    // a server of bb with one of its agents and models
                    bb.firstOrNull { c == null && it.id == m.connection && it.ready }
                        ?.let {
                            return@map Role(
                                m.id,
                                m.name.trim(),
                                m.kind,
                                m.purpose,
                                m.instructions,
                                it.id,
                                m.model,
                                m.effort,
                            )
                        }
                    Role(
                        m.id,
                        m.name.trim(),
                        m.kind,
                        m.purpose,
                        m.instructions,
                        c?.id ?: "",
                        m.model.takeIf { x -> c != null && c.retains(x) } ?: "",
                        m.effort,
                    )
                },
            group.returns.coerceIn(0, 5),
        )
    }

    fun config(of: Connection = connection(null)) =
        AgentConfig(
            of.baseUrl,
            of.model,
            of.effort,
            Access.of(access) ?: Access.ASK,
            web,
            of.vision,
            if (of.contextTokens < 4000) 128_000 else of.contextTokens,
            maxOf(0, of.maxTokens),
            if (maxSteps < 1) 100 else maxSteps,
            of.extraHeaders,
            of.extraParams,
            extraPrompt,
            disabledSkills,
            autoSkills,
            if (of.codex) of.codexModels else emptyList(),
            of.id,
            yuphy.engine.api.Responses(of.responses && !of.codex, of.pdfModel, of.pdfGraphics),
        )
}
