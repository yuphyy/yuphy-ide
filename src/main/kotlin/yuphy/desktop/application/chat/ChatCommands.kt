// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.ChatCommand
import yuphy.engine.agent.Commands
import yuphy.engine.skill.Skill
import yuphy.engine.skill.Skills

/** Commands and skills that can begin a message: "/review the last commit". */
class ChatCommands(private val scope: ProjectScope, private val selection: ModelSelection) {
    private val app = scope.services

    /** A message without its command. An empty [command] means an ordinary question. */
    class Request(val command: String, val words: String)

    fun all(): List<ChatCommand> {
        val skills = skills()
        val commands =
            Commands.ALL.filter { c ->
                canAnswerHere(c.name()) &&
                    skills.none { it.name() == c.name() } &&
                    (!scope.talk || c.name() in FOR_TALK)
            }
        return commands.map { ChatCommand(it.name(), it.hint(), false) } +
            skills.map { ChatCommand(it.name(), it.description(), true) }
    }

    private fun skills(): List<Skill> =
        Skills.enabled(app.skillsDir(), app.settings.value.disabledSkills)

    /** Some commands need the history of git, which stays on this computer. */
    private fun canAnswerHere(command: String): Boolean {
        if (!scope.gitEnabled && command in setOf("why", "conflicts", "branch", "commit", "pr"))
            return false
        val server = selection.bb ?: return true
        return command in if (server.mirror) FOR_COPY_IN_BB else FOR_PROJECT_IN_BB
    }

    fun read(message: String): Request {
        val parts = COMMAND.matchEntire(message)?.groupValues
        val command =
            parts?.get(1)?.takeIf { name -> all().any { it.name == name } }
                ?: return Request(
                    "",
                    message.ifBlank {
                        tr("Look at the attached files.", "Посмотри прикреплённые файлы.")
                    },
                )
        return Request(command, parts[2].ifBlank { tr("No details.", "Без уточнений.") })
    }

    /** A command or a skill in words any agent understands. Reads the file of the skill. */
    fun instructions(command: String): String {
        val skill =
            skills().firstOrNull { it.name() == command } ?: return Commands.find(command).prompt()
        return tr("Follow these instructions:", "Следуйте этим указаниям:") +
            "\n\n" +
            Files.readString(skill.dir().resolve(Skills.FILE)).take(MAX_SKILL)
    }

    private companion object {
        val COMMAND = Regex("""^/(\S+)\s*([\s\S]*)$""")
        val FOR_TALK = setOf("compact", "mcp")
        val FOR_COPY_IN_BB = setOf("plan", "review", "fix", "test", "init")
        val FOR_PROJECT_IN_BB = setOf("plan", "test", "init")
        const val MAX_SKILL = 60_000
    }
}
