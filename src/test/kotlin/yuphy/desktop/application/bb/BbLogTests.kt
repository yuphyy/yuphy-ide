// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonParser
import yuphy.desktop.application.chat.AnswerBuilder
import yuphy.desktop.common.parseObject
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.EditedFile
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.missedMessages
import yuphy.desktop.domain.team.TeamActivity
import yuphy.desktop.testing.bbRecord
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes

internal fun bbLogTests() {
    test("bb: the log becomes an answer") {
        val m = Message()
        val a = AnswerBuilder(m)
        val log =
            BbEventTranslator({
                parseObject(
                    """{"payload":{"kind":"plugin","data":{"questions":[{"id":"q0","prompt":"Which database?","multiSelect":false,"options":[{"value":"q0o0","label":"H2"}],"allowFreeText":true}]}}}"""
                )
            }) {
                a.take(it)
            }
        log.root = "/w/shop"
        var n = 0
        fun put(type: String, data: String) = log.take(parseObject(bbRecord(++n, type, data))!!)
        put(
            "system/thread-provisioning",
            """{"status":"active","entries":[{"type":"step","key":"k","text":"Creating worktree","status":"started"},{"type":"output","key":"o","text":"HEAD"}]}""",
        )
        same("bb prepares the code: Creating worktree", m.status)
        put("turn/started", "{}")
        put("item/reasoning/summaryTextDelta", """{"itemId":"r1","delta":"Hm"}""")
        put("item/agentMessage/delta", """{"itemId":"m1","delta":"I look "}""")
        put(
            "item/completed",
            """{"item":{"type":"agentMessage","id":"m1","text":"I look at it."}}""",
        )
        put(
            "item/started",
            """{"item":{"type":"commandExecution","id":"c1","command":"/bin/bash -lc 'cat /w/shop/a.txt'","cwd":"/w/shop","status":"pending","approvalStatus":null}}""",
        )
        same("run", m.parts.last().state)
        put("item/commandExecution/outputDelta", """{"itemId":"c1","delta":"one"}""")
        same("one", m.parts.last().detail)
        put(
            "item/completed",
            """{"item":{"type":"commandExecution","id":"c1","command":"/bin/bash -lc 'cat /w/shop/a.txt'","cwd":"/w/shop","status":"failed","approvalStatus":null,"aggregatedOutput":"one two","exitCode":1}}""",
        )
        put(
            "item/completed",
            """{"item":{"type":"fileChange","id":"f1","status":"completed","approvalStatus":null,"changes":[{"path":"/w/shop/A.java","kind":"add","diff":"+x"}]}}""",
        )
        put(
            "item/started",
            """{"item":{"type":"delegation","id":"d1","childRef":"x","label":"Scout","status":"pending","background":false}}""",
        )
        put(
            "item/completed",
            """{"item":{"type":"fileRead","id":"r2","path":"/w/shop/B.java","status":"completed","parentToolCallId":"d1"}}""",
        )
        put(
            "turn/plan/updated",
            """{"plan":[{"step":"One","status":"completed"},{"step":"Two","status":"active"},{"step":"Three"}]}""",
        )
        put(
            "system/interaction/lifecycle",
            """{"interaction":{"id":"p1","status":"pending","payload":{"kind":"approval","subject":{"kind":"command","itemId":"c2","command":"rm -rf build","cwd":null},"reason":null},"resolution":null}}""",
        )
        same("wait", m.parts.last().state)
        same("bb-run", m.parts.last().kind)
        same("rm -rf build", m.parts.last().target)
        put(
            "system/interaction/lifecycle",
            """{"interaction":{"id":"p1","status":"resolved","payload":{"kind":"approval","subject":{"kind":"command"}},"resolution":{"decision":"deny"}}}""",
        )
        same("denied", m.parts.last().state)
        yes(log.waits.isEmpty())
        put("item/completed", """{"item":{"type":"agentMessage","id":"m2","text":"Done."}}""")
        put(
            "system/interaction/lifecycle",
            """{"interaction":{"id":"p2","status":"pending","origin":{"kind":"plugin","pluginId":"ask-user-question"},"payload":{"kind":"plugin","title":"1 question"},"resolution":null}}""",
        )
        same("bb-answer", m.parts.last().kind)
        same("Which database?", m.parts.last().target)
        put("turn/completed", """{"status":"completed"}""")
        same("completed", log.outcome)
        same(listOf("p2"), log.waits.toList())
        put(
            "system/interaction/lifecycle",
            """{"interaction":{"id":"p2","status":"resolved","payload":{"kind":"plugin","title":"1 question"},"resolution":{}}}""",
        )
        same(null, log.outcome) // the answer begins a new turn
        same(
            listOf(
                "think:Hm",
                "text:I look at it.",
                "Command:cat a.txt:err:exit code 1:one two",
                "New file:A.java:ok::+x",
                "Scout::ok::",
                "Read:B.java:ok::Scout",
            ),
            m.parts.take(6).map { p ->
                if (p.type != "step") p.type + ":" + p.text
                else
                    p.label +
                        ":" +
                        p.target +
                        ":" +
                        p.state +
                        ":" +
                        p.note +
                        ":" +
                        p.detail.ifEmpty { p.by }
            },
        )
        same(listOf("completed", "in_progress", "pending"), m.todo.map { it.status })
        same(listOf("A.java"), log.files.toList())
        put("turn/started", "{}")
        put("provider/error", """{"message":"Provider error","detail":"out of credits"}""")
        put("turn/completed", """{"status":"failed"}""")
        same("failed" to "out of credits", log.outcome to log.problem)
        same(n.toLong(), log.seq)
    }

    test(
        "bb: an exit code overrides a completed command but never turns a cancellation into success"
    ) {
        val message = Message()
        val builder = AnswerBuilder(message)
        val log = BbEventTranslator { builder.take(it) }
        fun command(id: Int, status: String, code: String) {
            val data =
                """{"item":{"type":"commandExecution","id":"c$id","command":"echo ok","status":"$status","exitCode":$code}}"""
            log.take(parseObject(bbRecord(id, "item/completed", data))!!)
        }
        command(1, "completed", "1")
        command(2, "completed", "0")
        command(3, "interrupted", "null")
        command(4, "failed", "null")
        command(5, "cancelled", "0")
        same(listOf("err", "ok", "denied", "err", "denied"), message.parts.map { it.state })
        same(listOf(1, 0, null, null, 0), message.parts.map { it.exitCode })
    }

    test("bb: helpers of its agents in the picture") {
        val m = Message().also { it.role = "assistant" }
        val a = AnswerBuilder(m)
        val log = BbEventTranslator { a.take(it) }
        fun rec(at: Long, type: String, data: String) =
            log.take(
                JsonParser.parseString("""{"seq":1,"createdAt":$at,"type":"$type","data":$data}""")
                    .asJsonObject
            )
        rec(1000, "turn/started", "{}")
        rec(
            2000,
            "item/started",
            """{"item":{"type":"delegation","id":"d1","childRef":"x","label":"Explore the cart","status":"pending","background":false}}""",
        )
        rec(
            3000,
            "item/started",
            """{"item":{"type":"fileRead","id":"r1","path":"Cart.java","status":"pending","parentToolCallId":"d1"}}""",
        )
        var c = TeamActivity.of(m, "bb", emptyList())
        same(
            "Explore the cart helper run Read: Cart.java",
            c.members.single().let { "${it.name} ${it.role} ${it.state} ${it.now}" },
        )
        same("1", c.links.joinToString { it.flow.toString() })
        rec(
            4000,
            "item/completed",
            """{"item":{"type":"fileRead","id":"r1","path":"Cart.java","status":"completed","parentToolCallId":"d1"}}""",
        )
        rec(
            9000,
            "item/completed",
            """{"item":{"type":"delegation","id":"d1","childRef":"x","label":"Explore the cart","status":"completed","background":false,"summary":"Seen."}}""",
        )
        rec(
            9500,
            "item/backgroundTask/progress",
            """{"item":{"type":"backgroundTask","id":"b1","taskType":"local_workflow","description":"flow","status":"pending","workflow":{"phases":[],"agents":[{"index":1,"label":"Tests","state":"running","model":"m1","startedAt":9100,"lastToolSummary":"mvn test"},{"index":2,"label":"Docs","state":"queued","model":"m1"}]}}}""",
        )
        c = TeamActivity.of(m, "bb", emptyList())
        same(
            "Explore the cart ok 7000, Tests run 0",
            c.members.joinToString { h -> "${h.name} ${h.state} ${h.runs.sumOf { it.ms }}" },
        )
        same("mvn test" to "m1", c.members[1].let { it.now to it.model })
        rec(
            12000,
            "item/backgroundTask/completed",
            """{"item":{"type":"backgroundTask","id":"b1","taskType":"local_workflow","description":"flow","status":"completed","workflow":{"phases":[],"agents":[{"index":1,"label":"Tests","state":"done","model":"m1","startedAt":9100,"durationMs":2500,"tokens":1200,"resultPreview":"green"}]}}}""",
        )
        c = TeamActivity.of(m, "bb", emptyList())
        same(
            "ok 2500 1200 green",
            c.members[1].let { "${it.state} ${it.runs[0].ms} ${it.tokens} ${it.runs[0].detail}" },
        )
    }

    test("one chat, several assistants: what the others have said is told once") {
        fun say(who: String, text: String) =
            Message().also {
                it.role = who
                it.text = text
                if (who == "assistant")
                    it.parts.add(
                        AnswerPart().also { p ->
                            p.type = "text"
                            p.text = text
                        }
                    )
            }
        val far =
            say("assistant", "by bb").also {
                it.by = "bb"
                it.bbTask = BbTask()
                it.edited.add(EditedFile().also { e -> e.path = "a.txt" })
                it.edited.add(
                    EditedFile().also { e ->
                        e.path = "b.txt"
                        e.undone = true
                    }
                )
            }
        val all =
            listOf(say("user", "one"), say("assistant", "by the model"), say("user", "two"), far)
        same("", missedMessages(all.take(2), 0) { it.bbTask == null })
        val told = missedMessages(all, 2) { it.bbTask == null }
        yes(
            "User: two" in told &&
                "Assistant (bb): by bb" in told &&
                "a.txt" in told &&
                "b.txt" !in told &&
                "one" !in told,
            told,
        )
        yes("Meanwhile" in told && told.endsWith("Now the user writes to you:\n\n"))
        val first = missedMessages(all, 0) { it.bbTask != null }
        yes(
            "The conversation before you" in first && "by the model" in first && "two" !in first,
            first,
        )
        same("", missedMessages(all, 4) { it.bbTask == null })
        same(
            "",
            missedMessages(
                listOf(
                    say("user", "x"),
                    Message().also {
                        it.role = "assistant"
                        it.error = "no"
                    },
                ),
                0,
            ) {
                false
            },
        ) // a failed question
        val long =
            (1..40).flatMap { listOf(say("user", "q$it"), say("assistant", "w".repeat(5000))) }
        yes(
            missedMessages(long, 0) { false }
                .let { it.length < 50_000 && "q40" in it && "q1\n" !in it && "left out" in it }
        )
    }
}
