// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import yuphy.desktop.common.parseObject
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.team.TaskTokens
import yuphy.desktop.domain.team.TokenSource
import yuphy.desktop.testing.*

internal fun tokenHistoryTests(bench: Bench) {
    test("task tokens: spent, repeated step snapshots and sources survive reopening a project") {
        val folder = Files.createTempDirectory("история токенов ").toRealPath()
        val workspace = onUi { bench.workspace(folder) }
        val reply =
            Message().apply {
                role = Message.ASSISTANT
                bbTask = BbTask()
                by = "Lead"
            }
        val builder = AnswerBuilder(reply)
        fun event(json: String) = builder.take(parseObject(json)!!)
        event("""{"type":"usage","input":80,"output":20,"reported":100}""")
        event(
            """{"type":"step","id":"1","label":"Developer","tool":"Agent","role":"work","outside":false}"""
        )
        repeat(2) {
            event("""{"type":"step","id":"1","state":"ok","tokens":60,"tokensPartial":false}""")
        }
        event("""{"type":"spent","tokens":60}""")
        event(
            """{"type":"step","id":"2","label":"Reviewer","tool":"Agent","role":"review","outside":true,"tokens":40,"tokensPartial":true}"""
        )
        event("""{"type":"spent","tokens":40}""")
        event("""{"type":"usage","input":160,"output":40,"reported":200}""")
        reply.finish()
        val expected = TaskTokens.of(reply)
        same(300L, expected.total)
        same(100L, expected.team)
        same(listOf(TokenSource.PROVIDER, TokenSource.BB), expected.members.map { it.source })
        yes(expected.partial && expected.members.last().partial)
        onUi {
            val chat = Chat().apply { id = "history" }
            workspace.conversations.add(chat, Message().apply { text = "task" }, reply)
            workspace.conversations.open(chat)
            workspace.dispose()
        }
        val reopened = onUi { bench.workspace(folder) }
        try {
            onUi {
                reopened.conversations.load()
                same(expected, TaskTokens.of(reopened.teamAnswer!!))
            }
        } finally {
            onUi { reopened.dispose() }
        }
    }

    test("task tokens: old chats retain their saved aggregate without inferring a provider") {
        val old =
            ChatJson.read(
                """{"chats":[{"messages":[{"role":"assistant","done":true,"usage":{"input":90,"output":10,"team":30},"parts":[{"k":"step","tool":"Agent","role":"help","label":"Scout","tokens":30}]}]}]}"""
            )
        val report = TaskTokens.of(old.chats.single().messages.single())
        same(130L, report.total)
        same(TokenSource.UNKNOWN, report.members.single().source)
        yes(!report.partial)
    }
}
