// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import yuphy.desktop.application.chat.AnswerBuilder
import yuphy.desktop.common.parseObject
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.team.TaskTokens
import yuphy.desktop.testing.*

internal fun bbTokenUsageTests() {
    test("bb tokens: thread history and helper counters never inflate this reply") {
        val message = Message().apply { bbTask = BbTask() }
        val builder = AnswerBuilder(message)
        val log = BbEventTranslator { builder.take(it) }.apply { continued = true }
        fun record(type: String, data: String) {
            log.take(parseObject("""{"type":"$type","data":$data}""")!!)
        }
        fun report(input: Int, output: Int, parent: String = "") {
            record(
                "thread/tokenUsage/updated",
                """{"parentToolCallId":"$parent","tokenUsage":{"total":{"inputTokens":$input,"outputTokens":$output},"last":{"inputTokens":60,"outputTokens":10,"totalTokens":70},"modelContextWindow":10000}}""",
            )
        }
        report(1060, 210)
        report(1060, 210)
        same(70L, TaskTokens.of(message).total)
        record("item/started", """{"item":{"type":"delegation","id":"helper","label":"Review"}}""")
        report(60, 10, "helper")
        record(
            "item/completed",
            """{"item":{"type":"delegation","id":"helper","label":"Review","status":"completed"}}""",
        )
        report(1120, 220)
        record(
            "item/completed",
            """{"item":{"type":"backgroundTask","id":"job","workflow":{"agents":[{"index":0,"label":"Docs","state":"done","tokens":30}]}}}""",
        )
        message.finish()
        val task = TaskTokens.of(message)
        same(140L, task.total)
        same(120, task.input)
        same(20, task.output)
        same(70, message.usage!!.context)
        same(10000, message.usage!!.window)
        same(listOf(70L, 30L), task.helpers.map { it.amount })
        yes(!task.partial)
    }

    test("bb tokens: a total without a split, an unavailable baseline and malformed counters") {
        val counter = BbTokenUsage()
        fun report(text: String) = counter.read(parseObject(text)!!, continued = true)
        same(null, report("""{"total":{"totalTokens":800}}"""))
        same(null, report("""{"total":{"inputTokens":null,"outputTokens":"invalid"}}"""))
        val first = report("""{"total":{"totalTokens":880},"last":{"totalTokens":80}}""")!!
        same(80L, first.get("reported").asLong)
        yes(first.get("partial").asBoolean)
        same(100L, report("""{"total":{"totalTokens":900}}""")!!.get("reported").asLong)
    }
}
