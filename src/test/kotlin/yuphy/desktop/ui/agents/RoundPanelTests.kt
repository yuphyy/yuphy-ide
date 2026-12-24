// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import yuphy.desktop.application.chat.AnswerBuilder
import yuphy.desktop.application.chat.ChatJson
import yuphy.desktop.common.parseObject
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.ChatState
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.team.CommandState
import yuphy.desktop.domain.team.TeamActivity
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App
import yuphy.engine.testing.FakeProvider

private fun Message.record(fields: String) {
    AnswerBuilder(this).take(parseObject("""{"type":"step",$fields}""")!!)
}

private fun Message.worker(id: String, task: String, round: Int) {
    record(
        """"id":"$id","label":"Dee","tool":"Agent","role":"work","taskId":"$task","round":$round,"state":"ok","detail":"All tests passed.""""
    )
}

private fun Message.crew() = TeamActivity.of(this, "Lead", emptyList())

private fun SemanticsNode.nodes(): List<SemanticsNode> =
    listOf(this) + children.flatMap { it.nodes() }

@OptIn(ExperimentalComposeUiApi::class)
internal fun roundPanelTests() {
    test("studio: commands and verdicts belong to one assignment, even when round numbers repeat") {
        val m = Message()
        m.worker("a", "first", 1)
        m.record(""""id":"a.1","parent":"a","tool":"Bash","state":"err","exitCode":1""")
        m.record(
            """"id":"v","tool":"Agent","role":"review","label":"Rev","taskId":"first","round":1,"state":"ok","outcome":"return""""
        )
        m.worker("b", "first", 2)
        val second = m.crew()
        val round = second.members.first().currentRound
        same(2, round.number)
        yes(round.commands.isEmpty() && round.reviews(second).isEmpty())
        m.record(
            """"id":"b.1","parent":"b","tool":"Bash","state":"ok","target":"git status","exitCode":0"""
        )
        val status = m.crew().members.first().currentRound.highlighted!!
        same("Command finished · exit 0", commandLabel(status))
        m.worker("c", "next", 1)
        val next = m.crew()
        val other = next.members.first().currentRound
        yes(other.highlighted == null && other.reviews(next).isEmpty())
        m.record(
            """"id":"r1","tool":"Agent","role":"review","label":"Rev","taskId":"next","round":1,"state":"ok""""
        )
        m.record(""""id":"r1.1","parent":"r1","tool":"Bash","state":"err","exitCode":3""")
        m.record(
            """"id":"r2","tool":"Agent","role":"review","label":"Rev","taskId":"next","round":1,"state":"ok","outcome":"accept""""
        )
        val checked = m.crew()
        same("accept", checked.members.first().currentRound.reviews(checked).single().outcome)
        same(3, checked.members.last().currentRound.highlighted!!.step.exitCode)
        yes(checked.members.first().currentRound.commands.isEmpty())
    }

    test("studio: permission, cancellation, timeout and missing exit codes are not success") {
        val m = Message()
        m.record(""""id":"old","tool":"Agent","role":"work","label":"Dee","state":"ok"""")
        m.record(""""id":"old.1","parent":"old","tool":"Bash","state":"ok","exitCode":0""")
        m.record(""""id":"new","tool":"Agent","role":"work","label":"Dee","state":"run"""")
        fun result() = m.crew().members.single().currentRound.highlighted
        same(null, result())
        m.record(""""id":"new.1","parent":"new","tool":"PowerShell","state":"wait"""")
        same(CommandState.WAITING, result()!!.state)
        m.record(""""id":"new.1","state":"run"""")
        same(CommandState.RUNNING, result()!!.state)
        m.finish()
        same(CommandState.STOPPED, result()!!.state)
        same(null, result()!!.step.exitCode)
        m.record(""""id":"new.2","parent":"new","tool":"Bash","state":"err","timedOut":true""")
        same(CommandState.TIMED_OUT, result()!!.state)
        same("Timed out", commandLabel(result()!!))
    }

    test("studio: open the exact failed step beyond the last 40 without asking the model") {
        val m = Message().apply { done = true }
        m.worker("a", "checkout", 3)
        m.record(
            """"id":"a.1","parent":"a","target":"check","label":"Command","tool":"PowerShell","state":"err","exitCode":1,"detail":"Expected 2, found 3""""
        )
        repeat(41) {
            m.record(""""id":"a.read$it","parent":"a","label":"Read","tool":"Read","state":"ok"""")
        }
        m.record(
            """"id":"a.2","parent":"a","target":"check","label":"Command","tool":"PowerShell","state":"ok","exitCode":0,"detail":"Different output""""
        )
        m.record(
            """"id":"v","tool":"Agent","role":"review","label":"Rev","taskId":"checkout","round":3,"state":"ok","outcome":"accept""""
        )
        val saved =
            ChatJson.write(ChatState().apply { chats.add(Chat().apply { messages.add(m) }) })
        val restored = ChatJson.read(saved)
        val crew = restored.chats.single().messages.single().crew()
        val agent = crew.members.first()
        same("a.1", agent.currentRound.highlighted!!.step.id)
        same("Command failed · exit 1", stateName(agent))
        yes(studioScene(crew).exchanges.any { it.text == "Command failed · exit 1" })
        same(Pose.ERROR, studioScene(crew).agents[1].pose)
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        try {
            onUi {
                val scene =
                    ImageComposeScene(340, 280) {
                        AgentDetails(app, bench.ws, crew, agent, Modifier) {}
                    }
                try {
                    fun nodes(): List<SemanticsNode> {
                        Snapshot.sendApplyNotifications()
                        scene.render().close()
                        return scene.semanticsOwners.flatMap { it.rootSemanticsNode.nodes() }
                    }
                    fun SemanticsNode.text() =
                        config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
                    fun click(label: String) {
                        val node = nodes().single { it.text() == label }
                        yes(node.config[SemanticsActions.OnClick].action!!.invoke())
                    }
                    val shown = nodes().mapNotNull { it.text() }
                    yes("Round 3" in shown && "Command failed · exit 1" in shown, shown.toString())
                    yes("Review · Rev · accepted" in shown)
                    click("Open step")
                    val focused = nodes().mapNotNull { it.text() }
                    yes(
                        "Expected 2, found 3" in focused && "Different output" !in focused,
                        focused.toString(),
                    )
                    click("All steps")
                    click("All commands (2)")
                    yes(nodes().any { it.text() == "Command finished · exit 0" })
                    yes(bench.provider.requests.isEmpty() && !bench.ws.answers.busy)
                    same(saved, ChatJson.write(restored))
                } finally {
                    scene.close()
                }
            }
        } finally {
            bench.close()
            bench.provider.close()
        }
    }
}
