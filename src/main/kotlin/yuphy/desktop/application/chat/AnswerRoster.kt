// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import yuphy.desktop.application.AppServices
import yuphy.desktop.application.bb.bbModelName
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.RosterMember
import yuphy.engine.api.TeamSetup
import yuphy.engine.llm.Models

internal fun AppServices.rememberTeam(answer: Message, id: String, team: TeamSetup) {
    if (team.roles().isEmpty()) return
    answer.teamId = id
    answer.roster = roster(team, id)
}

internal fun AppServices.roster(team: TeamSetup, id: String): List<RosterMember> {
    val current = settings.value
    val members =
        current.teams().firstOrNull { it.id == id }?.members.orEmpty().associateBy { it.id }
    return team.roles().map { role ->
        val server = current.bb.firstOrNull { it.id == role.connection() }
        val own =
            role.model().ifEmpty {
                current
                    .connections()
                    .firstOrNull { it.id == role.connection() }
                    ?.model
                    ?.trim()
                    .orEmpty()
            }
        RosterMember(
            role.name(),
            role.kind(),
            if (server != null) bbModelName(server, role.model()) else Models.label(own),
            role.id(),
            members[role.id()]?.avatar,
        )
    }
}
