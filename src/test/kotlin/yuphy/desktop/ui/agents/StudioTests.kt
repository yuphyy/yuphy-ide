// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.team.IdleAgent
import yuphy.desktop.domain.team.TeamActivity
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes
import yuphy.desktop.ui.theme.Appearance
import yuphy.desktop.ui.theme.StudioColors
import yuphy.engine.api.Role

internal fun studioTests() {
    test("studio uses the team's assignments, permission waits and returned reviews") {
        val message = Message()
        val task =
            AnswerPart().apply {
                type = "step"
                tool = "Agent"
                role = Role.WORK
                id = "1"
                label = "Dee"
                target = "Find the regression"
                state = "run"
                at = 100
                detail = "Private details"
            }
        val edit =
            AnswerPart().apply {
                type = "step"
                tool = "Edit"
                id = "2"
                parent = "1"
                state = "wait"
            }
        message.parts.addAll(listOf(task, edit))
        fun scene() =
            studioScene(TeamActivity.of(message, "Ari", listOf(IdleAgent("Sam", Role.HELP, ""))))
        same(listOf(Pose.WATCH, Pose.ASK, Pose.REST), scene().agents.map { it.pose })
        same(listOf(Exchange("Ari", "Dee", "Find the regression")), scene().exchanges)
        same(TeamActivity.LEAD to scene().agents[1].id, scene().route())
        val repeated = scene().agents + scene().agents[1].copy(id = "other")
        yes(scene().copy(agents = repeated).route() == null)
        edit.state = "ok"
        same(Pose.WORK, scene().agents[1].pose)
        task.state = "ok"
        task.ms = 50
        val review =
            AnswerPart().apply {
                type = "step"
                tool = "Agent"
                role = Role.REVIEW
                label = "Rev"
                id = "3"
                at = 200
                state = "ok"
                outcome = "return"
            }
        message.parts.add(review)
        same(Pose.RETURN, scene().agents[2].pose)
        same(Exchange("Rev", "Dee", "Changes requested"), scene().exchanges.first())
        review.outcome = "accept"
        same(Pose.DONE, scene().agents[2].pose)
        review.state = "err"
        same(Pose.ERROR, scene().agents[2].pose)
        review.state = "denied"
        same(Pose.STOP, scene().agents[2].pose)
        yes(scene().exchanges.none { it.text.contains("Private") })
    }
    test("the demo can be stepped without autoplay, finished, and replayed separately") {
        val demo = Playback(false)
        yes(!demo.playing)
        same(0, demo.index)
        val real = TeamActivity.of(null, "Agent", emptyList())
        val before = studioScene(real)
        val turns =
            (0..demo.example.last).map { index ->
                same(index, demo.index)
                val scene = demo.example.scene(index)
                same(index + 1, scene.exchanges.size)
                yes(scene.route() != null)
                same(Suit.entries.toSet(), scene.agents.map { it.suit }.toSet())
                demo.next()
                scene
            }
        yes(turns.any { it.agents.any { agent -> agent.pose == Pose.RETURN } })
        yes(turns.last().agents.all { it.pose == Pose.DONE })
        yes(demo.ended && !demo.playing)
        demo.toggle()
        yes(demo.playing && demo.index == 0)
        repeat(demo.example.last) { demo.next() }
        yes(demo.ended && !demo.playing)
        same(before, studioScene(real))
    }
    test("each pixel character has its own silhouette and moves at the keyboard") {
        for (appearance in Appearance.entries) {
            val colors = StudioColors(appearance.palette)
            fun draw(suit: Suit, frame: Int): IntArray {
                val bitmap = ImageBitmap(96, 96)
                CanvasDrawScope().draw(
                    Density(1f),
                    LayoutDirection.Ltr,
                    Canvas(bitmap),
                    Size(96f, 96f),
                ) {
                    PixelAgent(this, colors, suit, Pose.WORK, frame).draw()
                }
                return IntArray(96 * 96).also { bitmap.readPixels(it) }
            }
            val shapes =
                Suit.entries.map { suit ->
                    val first = draw(suit, 0)
                    yes(!first.contentEquals(draw(suit, 3)))
                    first.map { it ushr 24 }
                }
            same(Suit.entries.size, shapes.distinct().size)
        }
    }
}
