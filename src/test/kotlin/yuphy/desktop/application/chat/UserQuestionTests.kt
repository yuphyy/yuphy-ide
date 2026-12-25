// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import yuphy.desktop.domain.bb.BbReply
import yuphy.desktop.domain.settings.TeamMember
import yuphy.desktop.testing.*
import yuphy.engine.testing.FakeProvider

private fun question(vararg options: String) =
    FakeProvider.calls(
        "AskUser",
        FakeProvider.args(
            "question",
            "Which data?",
            "options",
            JsonArray().apply { options.forEach { add(it) } },
        ),
    )

private fun withAgent(body: Bench.() -> Unit) {
    val bench = Bench(FakeProvider(0))
    try {
        bench.body()
    } finally {
        bench.close()
        bench.provider.close()
    }
}

internal fun userQuestionTests() {
    test("the user's choice continues this answer and cannot grant command access") {
        withAgent {
            provider.then(
                question("DB", "Kafka", "Both"),
                FakeProvider.calls("Bash", FakeProvider.args("command", "echo ok")),
                FakeProvider.text("Finished"),
            )
            onUi { ws.answers.submit("Compare sources") }
            waitFor("the question") { ws.answers.needsUser(ws.chat) }
            val chat = ws.chat!!
            val step = last.parts.single { it.state == "wait" }
            same("question", step.kind)
            yes("AskUser" in provider.last().get("tools").toString())
            val q = JsonParser.parseString(step.args).asJsonArray.single().asJsonObject
            same(3, q.getAsJsonArray("options").size())
            yes(q.get("allowFreeText").asBoolean)
            onUi {
                ws.answers.approve(step, "always")
                ws.answers.reply(step, listOf(BbReply(step.id, emptyList(), "  ")))
                same("wait", step.state)
                ws.answers.reply(step, listOf(BbReply(step.id, listOf("Kafka"), "")))
                ws.answers.reply(step, listOf(BbReply(step.id, listOf("DB"), "")))
            }
            waitFor("separate command permission") {
                last.parts.any { it.tool == "Bash" && it.state == "wait" }
            }
            same("Kafka", step.detail)
            yes("The user answered: Kafka" in provider.last().toString())
            onUi { ws.answers.approve(last.parts.single { it.state == "wait" }, "no") }
            waitFor("continuation") { !ws.answers.busy }
            same(null, last.error)
            same("Finished", last.plain)
            same(chat, ws.chat)
            same(2, chat.messages.size)
            yes(ws.answers.queue.isEmpty())
        }
    }

    test("a team member receives a written alternative and the lead resumes") {
        withAgent {
            settings.update {
                it.copy(
                    team = true,
                    members = listOf(TeamMember("s", "Scout", "help", "Reads data")),
                )
            }
            provider.then(
                FakeProvider.calls(
                    "Delegate",
                    FakeProvider.args("agent", "Scout", "task", "Read data", "title", "Data"),
                ),
                question("DB", "Kafka"),
                FakeProvider.text("Read fixture"),
                FakeProvider.text("Reported"),
            )
            onUi { ws.answers.submit("Inspect the data") }
            waitFor("member") { ws.answers.needsUser(ws.chat) }
            val step = last.parts.single { it.state == "wait" }
            same("Scout", step.by)
            yes(step.parent.isNotEmpty())
            onUi { ws.answers.reply(step, listOf(BbReply(step.id, emptyList(), "Use a fixture"))) }
            waitFor("lead resumes") { !ws.answers.busy }
            same(null, last.error)
            yes(provider.requests.any { "The user answered: Use a fixture" in it.toString() })
            same("Reported", last.plain)
            same("ok", step.state)
        }
    }

    test("invalid choices do not block the chat and Stop cancels a pending decision") {
        withAgent {
            provider.then(question("DB", "DB"), FakeProvider.text("No choice"))
            ask("invalid")
            same("No choice", last.plain)
            provider.then(question("DB", "Kafka"))
            onUi { ws.answers.submit("stop") }
            waitFor("a decision") { ws.answers.needsUser(ws.chat) }
            onUi { ws.answers.stop() }
            waitFor("stop") { !ws.answers.busy }
            yes(!ws.answers.needsUser(ws.chat) && last.parts.none { it.state == "wait" })
        }
    }
}
