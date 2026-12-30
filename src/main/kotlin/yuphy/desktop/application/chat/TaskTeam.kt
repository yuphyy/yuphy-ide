// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Settings
import yuphy.engine.api.TeamSetup
import yuphy.engine.common.Secrecy

// The specification has its own optional reviewer. Validate exactly the roster sent to the engine.
internal fun TeamSetup.forRequest(approved: Boolean) =
    if (approved) TeamSetup(roles().filterNot { it.reviews() }, 0) else this

internal data class TeamIssue(val teamId: String, val memberId: String, val message: String)

internal fun Settings.teamIssue(id: String, approved: Boolean): TeamIssue? {
    val group = teams().firstOrNull { it.id == id }
    if (!team || group == null)
        return TeamIssue(
            id,
            "",
            tr(
                "Team unavailable. Enable it in Settings or choose Solo in Skills.",
                "Команда недоступна. Включите её в настройках или выберите «Без команды» в навыках.",
            ),
        )
    val local = connections().associateBy { it.id }
    for (role in team(id).forRequest(approved).roles()) {
        val member =
            group.members.singleOrNull {
                it.on && it.id == role.id() && it.name.trim() == role.name()
            }
                ?: return TeamIssue(
                    id,
                    "",
                    tr(
                        "Check duplicate team assignments.",
                        "Проверьте дубликаты назначений в команде.",
                    ),
                )
        val connection = local[member.connection]
        val reason =
            when {
                member.connection.isEmpty() && role.connection().isEmpty() -> continue
                connection == null && bb.any { it.id == member.connection } ->
                    tr(
                        "uses bb. Choose the chat model or a local connection for this task.",
                        "использует bb. Для этой задачи выберите модель чата или локальное подключение.",
                    )
                connection?.ready != true ->
                    tr(
                        "has no usable connection. Choose another model.",
                        "нет доступного подключения. Выберите другую модель.",
                    )
                role.model() != member.model ||
                    member.model.isNotBlank() &&
                        connection.models().none { it.id() == member.model } ->
                    tr(
                        "has an unavailable model. Choose another model.",
                        "выбранная модель недоступна. Выберите другую модель.",
                    )
                else -> continue
            }
        val name = Secrecy.mask(group.title + " · " + role.name())
        return TeamIssue(id, member.id, "$name — $reason")
    }
    return null
}
