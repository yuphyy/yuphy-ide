// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import java.nio.file.Files
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.RosterMember
import yuphy.desktop.domain.settings.*
import yuphy.desktop.domain.team.TeamHistory
import yuphy.desktop.infrastructure.settings.SettingsFile
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes
import yuphy.desktop.ui.theme.Appearance
import yuphy.desktop.ui.theme.StudioColors
import yuphy.engine.api.Role

internal fun avatarTests() {
    test("avatars: every combination gives a distinct portrait at the smallest scale") {
        val colors = StudioColors(Appearance.entries.first().palette)
        val seen = hashSetOf<List<Int>>()
        val bitmap = ImageBitmap(32, 32)
        val canvas = Canvas(bitmap)
        for (code in 0 until 768) {
            val look = AgentAvatar.of("any", code)
            same(code, look.code)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, canvas, Size(32f, 32f)) {
                drawRect(colors.sky)
                PixelAgent(this, colors, look, Pose.REST, 0).draw()
            }
            val pixels = IntArray(32 * 32)
            bitmap.readPixels(pixels)
            yes(seen.add(pixels.toList()), "duplicate portrait $look")
        }
        same(768, seen.size)
    }
    test("avatars: editing a member keeps its look, a copied agent has its own") {
        val old = SettingsFile.fromJson("""{"team":true,"members":[{"id":"a","name":"Ada"}]}""")
        val member = old.members.single()
        val first = member.appearance
        same(first, member.copy(name = "Bob", model = "other", kind = Role.HELP).appearance)
        same(first, member.copy(avatar = -1).appearance)
        same(first, member.copy(avatar = 768).appearance)
        val next = first.shuffle(listOf(AgentAvatar.pilot))
        yes(first.helmet != next.helmet && first.color != next.color)
        val dir = Files.createTempDirectory("team-avatars")
        val custom = member.copy(avatar = next.code)
        val edited = old.copy(members = listOf(custom))
        val copy = edited.teams().first().duplicate("New team")
        SettingsFile(dir).update { edited.withTeam(copy) }
        val saved = SettingsFile(dir).value
        same(next, saved.members.single().appearance)
        same(first, saved.members.single().copy(avatar = null).appearance)
        same(
            copy.members.single().appearance,
            saved.extraTeams.single().members.single().appearance,
        )
        yes(next != copy.members.single().appearance)
        same(old.team(), saved.team())
    }
    test("avatars: the same portrait follows a member from idle to active and back into history") {
        val actor = RosterMember("Scout", Role.HELP, "", "s", 47)
        val reply =
            Message().apply {
                roster = listOf(actor)
                parts.add(
                    AnswerPart().apply {
                        type = "step"
                        tool = "Agent"
                        id = "step"
                        label = actor.name
                        role = actor.role
                        state = "run"
                    }
                )
            }
        fun scene(history: TeamHistory, previous: Boolean = false) =
            studioScene(history.activity(previous)).agents.last()
        val idle = scene(TeamHistory(null, listOf(actor)) { "Lead" })
        val active = scene(TeamHistory(reply, emptyList()) { "Lead" })
        same(47, idle.avatar.code)
        same(idle.avatar, active.avatar)
        same(Pose.WORK, active.pose)
        reply.finish()
        val updated = TeamHistory(reply, listOf(actor.copy(avatar = 88))) { "Lead" }
        yes(!updated.changed)
        same(88, scene(updated).avatar.code)
        val history = TeamHistory(reply, listOf(actor.copy(id = "other", avatar = 2))) { "Lead" }
        yes(history.changed)
        same(2, scene(history).avatar.code)
        same(idle.avatar, scene(history, true).avatar)
    }
}
