// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.team

import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.TokenUsage
import yuphy.desktop.testing.*

internal fun taskTokensTests() {
    test("task tokens: totals, team runs, nested bb helpers and missing reports") {
        val message =
            Message().apply {
                done = true
                usage =
                    TokenUsage().apply {
                        input = 120
                        output = 30
                        team = 100
                    }
            }
        fun run(name: String, role: String, tokens: Int, parent: String = "") =
            AnswerPart().also {
                it.id = message.parts.size.toString()
                it.type = "step"
                it.tool = "Agent"
                it.role = role
                it.label = name
                it.tokens = tokens
                it.parent = parent
                message.parts.add(it)
            }
        val developer = run("Dev", "work", 40)
        run("Dev", "work", 35)
        run("Rev", "review", 25)
        run("Nested", "helper", 15, developer.id)
        val task = TaskTokens.of(message)
        same(250L, task.total)
        same(150L, task.lead.amount)
        same(100L, task.team)
        same(listOf(75L, 25L), task.members.map { it.amount })
        same(2, task.members.first().runs)
        same(TokenSource.UNKNOWN, task.members.first().source)
        same(15L, task.helpers.single().amount)
        yes(!task.partial)
        message.usage!!.team = 0
        same(250L, TaskTokens.of(message).total)
        run("Dev", "work", 0)
        yes(TaskTokens.of(message).members.first().partial)
        message.usage = null
        val incomplete = TaskTokens.of(message)
        same(null, incomplete.lead.amount)
        same(100L, incomplete.total)
        yes(incomplete.partial)
    }

    test("task tokens: no bb report, reported zero and partial counters are distinct") {
        val message =
            Message().apply {
                done = true
                bbTask = BbTask()
            }
        val absent = TaskTokens.of(message)
        same(null, absent.total)
        yes(absent.partial)
        same(TokenSource.BB, absent.lead.source)
        message.usage = TokenUsage().apply { reported = 0 }
        val zero = TaskTokens.of(message)
        same(0L, zero.total)
        same(0, zero.input)
        yes(!zero.partial)
        message.usage = TokenUsage().apply { input = 42 }
        val part = TaskTokens.of(message)
        same(42L, part.total)
        same(null, part.output)
        yes(part.partial)
        message.usage =
            TokenUsage().apply {
                input = Int.MAX_VALUE
                output = 50
                team = 300
            }
        val large = TaskTokens.of(message)
        same(Int.MAX_VALUE.toLong() + 350, large.total)
        yes(large.partial)
    }
}
