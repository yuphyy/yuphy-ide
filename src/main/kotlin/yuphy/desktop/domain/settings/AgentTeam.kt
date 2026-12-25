// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.settings

import yuphy.desktop.common.tr
import yuphy.engine.api.Role

/** The original roster keeps its empty id and the storage fields used by older versions. */
data class AgentTeam(
    val id: String = "",
    val name: String = "",
    val members: List<TeamMember> = emptyList(),
    val returns: Int = 2,
) {
    val title: String
        get() =
            name.trim().ifEmpty {
                if (id.isEmpty()) tr("Main team", "Основная команда")
                else tr("Unnamed team", "Команда без имени")
            }

    fun withMember(member: TeamMember) =
        copy(members = members.map { if (it.id == member.id) member else it })

    fun duplicate(name: String) =
        copy(
            id = Connection.newId(),
            name = name,
            members =
                buildList {
                    for (member in this@AgentTeam.members) add(
                        member.copy(id = Connection.newId()).forNewSlot(this + member)
                    )
                },
        )

    fun problem(): String? {
        if (id.isNotEmpty() && name.isBlank())
            return tr("Give the team a name.", "Укажите название команды.")
        if (members.any { it.name.isBlank() })
            return tr(
                "Every agent of the team needs a name.",
                "У каждого агента команды должно быть имя.",
            )
        val twice =
            members.groupBy { it.name.trim().lowercase() }.values.firstOrNull { it.size > 1 }
                ?: return null
        return tr(
            "Two agents of the team have the same name: ",
            "Два агента команды с одним именем: ",
        ) + twice[0].name.trim()
    }

    companion object {
        fun starter() =
            buildList<TeamMember> {
                for (role in listOf(Role.WORK, Role.REVIEW)) add(
                    TeamMember.preset(role).forNewSlot(this)
                )
            }
    }
}
