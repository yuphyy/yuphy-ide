// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.bb

import yuphy.engine.api.Access

/**
 * A bb server: an IDE for agents that usually stands on another computer,
 * https://github.com/get-bb/bb. The program talks to it only through its own command "bb", so
 * everything bb allows or forbids stays in force.
 */
data class BbServer(
    val id: String = "",
    val name: String = "",
    /** The command runs on the server over SSH; otherwise "bb" of this computer is asked. */
    val ssh: Boolean = true,
    /** What stands after "ssh": user@host, user@host:port or a name from ~/.ssh/config. */
    val host: String = "",
    /** The address that opens in a browser. "bb" of this computer is sent there too. */
    val address: String = "",
    /** How bb is started there, "bb" when empty. */
    val program: String = "",
    /**
     * Id of a project of bb; empty: the one with the same git address as the project that is open
     * here.
     */
    val project: String = "",
    val projectName: String = "",
    val agent: String = "",
    val agentName: String = "",
    val model: String = "",
    /** What the agent may do without questions: "accept-edits", "auto", "full" or as bb decides. */
    val mode: String = "",
    /** Every task gets its own copy of the code and its own branch. */
    val separate: Boolean = true,
    /**
     * The agent works with what is open here, like any other model; otherwise with a project that
     * bb has itself.
     */
    val mirror: Boolean = true,
    /** Id of the computer of bb where agents work; empty: the one the server stands on. */
    val machine: String = "",
    val machineName: String = "",
    /** How much the model thinks; empty: as bb decides. */
    val effort: String = "",
) {
    /**
     * This server with the agent and the model of a chat or of a member of the team.
     *
     * @param pick "agent/model", only "agent", or empty for what the settings say
     */
    fun with(pick: String, effort: String): BbServer =
        if (pick.isEmpty()) copy(effort = effort)
        else
            copy(
                agent = pick.substringBefore('/'),
                agentName = "",
                model = pick.substringAfter('/', ""),
                effort = effort,
            )

    /** The agent and the model as one word, see [with]. */
    val pick: String
        get() =
            if (agent.isEmpty()) "" else if (model.isBlank()) agent else "$agent/${model.trim()}"

    val ready: Boolean
        get() = if (ssh) HOST.matches(host.trim()) else address.isBlank() || web != null

    fun chatMode(overrides: Map<String, String>): String =
        overrides[id]?.takeIf { it in MODES }.orEmpty()

    /** Only a task in bb's own workspace can use the server's native modes. */
    fun permissionMode(access: String, withProject: Boolean): String =
        when {
            access == Access.FULL.id() -> "full"
            withProject -> "accept-edits"
            access.isNotEmpty() && access in MODES -> access
            else -> mode
        }

    val empty: Boolean
        get() = host.isBlank() && address.isBlank() && name.isBlank()

    val title: String
        get() =
            name.trim().ifEmpty {
                if (ssh && host.isNotBlank()) "bb · " + host.trim().substringAfter('@') else "bb"
            }

    /** "https://bb.example.com" without the slash at the end, or null. */
    val web: String?
        get() =
            address
                .trim()
                .trimEnd('/')
                .takeIf { WEB.matches(it) }
                ?.let { w ->
                    // a copied address of a page: behind getbb.app a server always stands at the
                    // root
                    val host = w.substringAfter("://").substringBefore('/').lowercase()
                    if (GATES.any { host.endsWith(".$it") }) "https://$host" else w
                }

    /**
     * Lets only devices of its account through to the bb behind it: "https://getbb.app" for
     * "https://me.getbb.app".
     */
    val gate: String?
        get() =
            web?.let { w ->
                GATES.firstOrNull { w.substringAfter("://").substringBefore('/').endsWith(".$it") }
                    ?.let { "https://$it" } ?: testGate?.takeIf { it == w }
            }

    /** The name of its sign-in in the protected storage. */
    val secret: String
        get() = "bb-$id"

    fun page(project: String, thread: String): String? =
        web?.let { "$it/projects/$project/threads/$thread" }

    companion object {
        val MODES = listOf("", "accept-edits", "auto", "full")
        const val PERSONAL = "proj_personal"

        private val GATES = listOf("getbb.app", "vibecodethis.site")
        /** Tests put a gate of their own here. */
        @Volatile var testGate: String? = null

        /** Nothing here can be taken for an option of ssh. */
        private val HOST =
            Regex("[A-Za-z0-9_][A-Za-z0-9_.+-]*(@[A-Za-z0-9_][A-Za-z0-9_.-]*)?(:\\d{1,5})?")
        private val WEB = Regex("https?://[^\\s/?#]+(/[^\\s?#]*)?")

        /** Names from the configuration of ssh: they are easier to choose than to type. */
        fun hosts(sshConfig: List<String>): List<String> =
            sshConfig
                .mapNotNull { HOSTS.matchEntire(it)?.groupValues?.get(1) }
                .flatMap { it.split(Regex("\\s+")) }
                .filter { HOST.matches(it) }
                .distinct()

        private val HOSTS = Regex("\\s*Host(?:\\s+|\\s*=\\s*)(.+?)\\s*", RegexOption.IGNORE_CASE)
    }
}
