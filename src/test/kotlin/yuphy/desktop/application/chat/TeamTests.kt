// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import com.google.gson.Gson
import java.nio.file.Files
import yuphy.desktop.common.text
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.domain.settings.TeamMember
import yuphy.desktop.domain.team.IdleAgent
import yuphy.desktop.domain.team.TaskTokens
import yuphy.desktop.domain.team.TeamActivity
import yuphy.desktop.domain.team.TokenSource
import yuphy.desktop.infrastructure.settings.SettingsFile
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.sh
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.testing.FakeProvider

internal fun teamTests(b: Bench) {
    val ws = b.ws
    val p = b.provider

    test("team: settings, a task in a project, no team in an ordinary chat") {
        val dir = Files.createTempDirectory("team")
        val saved = SettingsFile(dir)
        same(0, saved.value.team().roles().size)
        val dev = TeamMember("m1", "Developer", "work", "Writes code", "Be brief", "main", "gone")
        val check =
            TeamMember(
                "m2",
                "Reviewer",
                "review",
                instructions = "Look at money",
                connection = "removed",
            )
        saved.update {
            it.copy(
                baseUrl = "https://a/v1",
                model = "m",
                team = true,
                members = listOf(dev, check, TeamMember("m3", "Sleeps", on = false)),
                returns = 1,
            )
        }
        val team = SettingsFile(dir).value.team()
        same(listOf("Developer", "Reviewer"), team.roles().map { it.name() })
        same(
            "main" to "",
            team.roles()[0].let { it.connection() to it.model() },
        ) // the model is not in the list any more
        same("", team.roles()[1].connection()) // neither is the connection: the model of the chat
        same(1, team.returns())
        same(null, saved.value.teamProblem())
        yes(
            saved.value
                .copy(members = listOf(dev, dev.copy("x", " developer ")))
                .teamProblem()!!
                .contains("same name")
        )
        same(0, saved.value.copy(team = false).team().roles().size)
        for (k in listOf("work", "review", "help")) TeamMember.preset(k).let {
            yes(it.kind == k && it.name.isNotEmpty() && it.instructions.isNotEmpty())
        }

        val other = FakeProvider(0)
        val was = ws.chat
        val conn = Connection("two", "Cheap", other.url(), "cheap-model")
        b.settings.update {
            it.withConnections(it.connections() + conn)
                .copy(
                    access = "full",
                    team = true,
                    members =
                        listOf(
                            dev.copy(connection = "two", model = ""),
                            check.copy(connection = ""),
                        ),
                )
        }
        try {
            onUi { ws.openChat(null) }
            same(listOf("Developer", "Reviewer"), onUi { ws.selection.team })
            p.then(
                FakeProvider.calls(
                    "Delegate",
                    FakeProvider.args(
                        "agent",
                        "Developer",
                        "title",
                        "Notes",
                        "task",
                        "Write notes.txt",
                    ),
                ),
                FakeProvider.text("- notes.txt:1 is too short\nVERDICT: RETURN"),
                FakeProvider.text("VERDICT: ACCEPT"),
                FakeProvider.text("All done."),
            )
            other.then(
                FakeProvider.calls(
                    "Write",
                    FakeProvider.args("file_path", "notes.txt", "content", "one\n"),
                ),
                FakeProvider.text("Wrote the notes."),
                FakeProvider.calls(
                    "Edit",
                    FakeProvider.args(
                        "file_path",
                        "notes.txt",
                        "old_string",
                        "one",
                        "new_string",
                        "one\ntwo",
                    ),
                ),
                FakeProvider.text("GeneratedFile them longer."),
            )
            b.ask("Write notes")
            val m = b.last
            same(null, m.error)
            same("All done.", m.plain)
            same("cheap-model", other.last().get("model").asString)
            same(
                listOf("", "", "Developer", "", "", "Developer", ""),
                m.parts.filter { it.type == "step" }.map { it.by },
            )
            same(
                listOf("Task", "Developer", "Write", "Reviewer", "Developer", "Edit", "Reviewer"),
                m.parts.filter { it.type == "step" }.map { it.label },
            )
            yes(m.parts.filter { it.type == "step" }.all { it.state == "ok" })
            val given = m.parts.first { it.tool == "Delegate" }
            same("accepted, rounds: 2", given.note)
            // the picture of the team
            val crew = onUi { ws.teamActivity() }
            same(listOf(1, 1, 2, 2), crew.spans.map { it.part.round })
            yes(crew.spans.map { it.part.taskId }.distinct().single().isNotEmpty())
            val current = crew.members.first().currentRound
            same(2, current.number)
            same("accept", current.reviews(crew).single().outcome)
            yes(current.commands.isEmpty())
            same(
                listOf("Developer work ok 2 2 null", "Reviewer review ok 2 0 accept"),
                crew.members.map { h ->
                    "${h.name} ${h.role} ${h.state} ${h.runs.size} ${h.steps.size} ${h.outcome.ifEmpty { null }}"
                },
            )
            same(
                listOf("lead>work:Developer 0 true", "work:Developer>review:Reviewer 0 true"),
                crew.links.map { "${it.from}>${it.to} ${it.flow} ${it.used}" },
            )
            same(listOf(1, 2), crew.members.map { crew.depth(it) })
            same(
                listOf("Developer", "Reviewer", "Developer", "Reviewer"),
                crew.spans.map { it.node.name },
            )
            yes(
                crew.spans.all { it.part.at > 0 && it.part.ms > 0 } &&
                    crew.spans.zipWithNext().all { (x, y) -> x.part.at <= y.part.at },
                crew.spans.map { it.part.at to it.part.ms }.toString(),
            )
            same("cheap-model", crew.members[0].model)
            yes(crew.members[0].tokens > 0 && !crew.busy && crew.lead.state == "ok")
            // the same work in its middle
            val half =
                Message().also { h ->
                    h.role = "assistant"
                    h.parts.addAll(m.parts.filter { it.type == "step" }.take(5))
                }
            val back = TeamActivity.of(half, "glm", emptyList())
            same(
                "work:Developer:0 review:Reviewer:0",
                back.links.joinToString(" ") { "${it.to}:${it.flow}" },
            )
            fun copyOf(x: AnswerPart, st: String) =
                Gson()
                    .let { g -> g.fromJson(g.toJson(x), AnswerPart::class.java) }
                    .also {
                        it.state = st
                        it.ms = if (st == "run") 0 else it.ms
                    }
            half.parts[4] = copyOf(half.parts[4], "run")
            val again =
                TeamActivity.of(
                    half,
                    "glm",
                    listOf(IdleAgent("Developer", "work", ""), IdleAgent("Scout", "help", "")),
                )
            same(
                "work:Developer:1 review:Reviewer:-1 help:Scout:0",
                again.links.joinToString(" ") { "${it.to}:${it.flow}" },
            )
            same(
                "run idle",
                again.members.first { it.name == "Developer" }.state +
                    " " +
                    again.members.first { it.name == "Scout" }.state,
            )
            same("waits for Developer", again.lead.now)
            yes(
                given.file.startsWith(".digital-agent/") &&
                    given.file.endsWith("-notes/CONTEXT.md") &&
                    Files.isRegularFile(b.dir.resolve(given.file)),
                given.file,
            )
            yes(
                given.detail.contains("State: accepted") &&
                    given.detail.contains("Wrote the notes."),
                given.detail,
            )
            yes(m.usage!!.team > 0)
            val tokens = TaskTokens.of(m)
            same(TokenSource.PROVIDER, tokens.lead.source)
            yes(tokens.members.all { it.source == TokenSource.PROVIDER })
            same(m.usage!!.team.toLong(), tokens.team)
            same(m.usage!!.input.toLong() + m.usage!!.output + m.usage!!.team, tokens.total)
            same(listOf("notes.txt"), m.edited.map { it.path })
            // the files of the agents do not get into commits
            val copy = Files.createTempDirectory("ignored")
            sh(b.dir, "cp", "-r", ".digital-agent", "notes.txt", copy.toString())
            sh(copy, "git", "init", "-q")
            same("?? notes.txt", sh(copy, "git", "status", "--porcelain", "-uall").trim())

            // this chat may do without the team; so does an ordinary one
            onUi { ws.selection.workAlone(true) }
            p.then(FakeProvider.text("Alone."))
            b.ask("Small thing")
            yes(!p.last().get("tools").toString().contains("Delegate"), "alone")
            onUi { ws.openChat(null) }
            yes(onUi { !ws.selection.alone }, "a new chat has the team again")
            val t = b.talk()
            onUi {
                t.load()
                t.openChat(null)
            }
            same(0, onUi { t.selection.team.size })
            p.then(FakeProvider.text("Hi"))
            onUi { t.answers.submit("Hello") }
            waitFor("the ordinary chat") { !t.answers.busy }
            yes(!p.last().get("tools").toString().contains("Delegate"), "an ordinary chat")
            onUi { t.dispose() }
        } finally {
            Files.deleteIfExists(b.dir.resolve("notes.txt"))
            b.settings.update { s ->
                s.withConnections(s.connections().filter { it.id == "main" })
                    .copy(access = "ask", team = false, members = emptyList())
            }
            onUi {
                ws.conversations.all
                    .filter { it.title == "Write notes" }
                    .forEach { ws.deleteChat(it) }
                ws.openChat(was)
            }
            other.close()
        }
    }
}
