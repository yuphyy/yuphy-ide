// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.settings.AgentTeam
import yuphy.desktop.domain.settings.TeamMember
import yuphy.desktop.infrastructure.settings.SettingsFile
import yuphy.desktop.testing.*
import yuphy.engine.testing.FakeProvider

private val developer = TeamMember("dev", "Builder", "work", "Implements changes")
private val research =
    AgentTeam(
        "research",
        "Analysis",
        listOf(TeamMember("s", "Scout", "help", "Checks the data")),
        0,
    )

private fun sample(block: Bench.() -> Unit) {
    val b = Bench(FakeProvider(0))
    try {
        b.settings.update {
            it.copy(team = true, members = listOf(developer), extraTeams = listOf(research))
        }
        b.block()
    } finally {
        b.close()
        b.provider.close()
    }
}

internal fun teamSelectionTests() {
    test("teams: an older roster stays the default, copies have independent ids and limits") {
        val old =
            SettingsFile.fromJson(
                """{"team":true,"members":[{"id":"dev","name":"Builder","kind":"work"}],"returns":1}"""
            )
        same("Builder", old.team().roles().single().name())
        same("", ChatJson.read("""{"chats":[{"id":"old"}]}""").chats.single().teamId)
        val first = old.teams().single()
        val fresh = first.duplicate("Backend").copy(returns = 3)
        yes(fresh.id != first.id && fresh.members.first().id != first.members.first().id)
        val dir = Files.createTempDirectory("team-list")
        SettingsFile(dir).update { old.withTeam(fresh).withTeam(research) }
        val saved = SettingsFile(dir).value
        same(1, saved.team().returns())
        same(3, saved.team(fresh.id).returns())
        same(0, saved.team(research.id).returns())
        same(null, saved.teamProblem())
        yes(saved.withTeam(research.copy(name = " BACKEND ")).teamProblem() != null)
        yes(saved.withTeam(research.copy(name = " ")).teamProblem() != null)
        yes(
            saved
                .withTeam(research.copy(members = listOf(developer, developer.copy(id = "two"))))
                .teamProblem() != null
        )
        same(0, saved.team("gone").roles().size)
        same(0, saved.copy(team = false).team(research.id).roles().size)
        same(
            "Builder",
            saved.withTeam(fresh.copy(members = emptyList())).team().roles().single().name(),
        )
    }

    test("teams: the model gets only its chosen roster, each chat remembers its team") {
        sample {
            onUi {
                ws.selection.useTeam(research.id)
                same(listOf("Scout"), ws.teamActivity().members.map { it.name })
            }
            provider.then(
                FakeProvider.calls(
                    "Delegate",
                    FakeProvider.args("agent", "Scout", "task", "Inspect the data", "title", "Data"),
                ),
                FakeProvider.text("Found it"),
                FakeProvider.text("Reported"),
            )
            ask("Research")
            same(null, last.error)
            same(research.id, last.teamId)
            same("Reported", last.plain)
            val first = ws.chat!!
            val schema = provider.last().get("tools").toString()
            yes("Scout" in schema && "Builder" !in schema)
            onUi {
                ws.selection.useTeam("")
                same(listOf("Builder"), ws.teamActivity().members.map { it.name })
                ws.selection.useTeam(research.id)
                same(listOf("Scout"), ws.teamActivity().members.map { it.name })
            }
            onUi {
                ws.openChat(null)
                same(listOf("Builder"), ws.selection.team)
            }
            provider.then(FakeProvider.text("Built"))
            ask("Develop")
            val second = ws.chat!!
            yes("Builder" in provider.last().get("tools").toString())
            settings.update { it.withTeam(research.copy(name = "Data")) }
            onUi {
                ws.openChat(first)
                same("Data", ws.selection.teams.single { it.id == ws.selection.teamId }.title)
                same(listOf("Scout"), ws.selection.team)
                ws.conversations.saveAtOnce()
            }
            val next = workspace(dir)
            try {
                onUi {
                    next.load()
                    same(research.id, next.selection.teamId)
                    same(research.members.single().id, next.teamAnswer!!.roster.single().id)
                    next.openChat(next.conversations.all.first { it.id == second.id })
                    same("", next.selection.teamId)
                    next.openChat(next.conversations.all.first { it.id == first.id })
                    settings.update { it.copy(extraTeams = emptyList()) }
                    next.selection.settingsChanged()
                    yes(next.selection.alone && next.chat!!.alone)
                }
            } finally {
                onUi { next.dispose() }
            }
        }
    }

    test("teams: changing the team affects only the next answer and invalidates a queued grant") {
        sample {
            provider.then(FakeProvider.text("One"), FakeProvider.text("Two"))
            onUi {
                ws.selection.choose(access = "read")
                ws.selection.useTeam(research.id)
                ws.answers.submit("one")
                ws.selection.allowOnce(true)
                ws.answers.submit("two")
                ws.selection.useTeam("")
            }
            waitFor("second message") { !ws.answers.busy }
            val answers = ws.chat!!.messages.filter { it.byAgent }
            same(listOf(research.id, ""), answers.map { it.teamId })
            yes("Bash" !in provider.last().get("tools").toString())
            onUi {
                ws.selection.useTeam(research.id)
                ws.selection.allowOnce(true)
                settings.update { it.withTeam(research.copy(members = listOf(developer))) }
                ws.selection.settingsChanged()
                yes(!ws.selection.fullOnce)
            }
        }
    }

    test("teams: a finished task cannot put a removed member back into the current team") {
        sample {
            val reviewer = TeamMember("review", "Reviewer", "review")
            val scout = research.members.single()
            onUi {
                settings.update { it.copy(members = listOf(developer, reviewer, scout)) }
                val answer =
                    Message().apply {
                        role = Message.ASSISTANT
                        parts.add(
                            AnswerPart().apply {
                                type = "step"
                                tool = "Agent"
                                id = "worker"
                                label = developer.name
                                role = developer.kind
                                state = "ok"
                            }
                        )
                    }
                services.rememberTeam(answer, "", settings.value.team())
                fun names() = ws.teamActivity(answer).members.map { it.name }
                same(listOf("Builder", "Reviewer", "Scout"), names())
                settings.update { it.copy(members = listOf(reviewer, scout)) }
                ws.selection.settingsChanged()
                same(listOf("Builder", "Reviewer", "Scout"), names())
                answer.finish()
                same(listOf("Reviewer", "Scout"), names())
                yes(ws.teamActivity(answer).spans.isEmpty())
                val history = ws.teamHistory(answer)
                yes(history.changed)
                same("Builder", history.activity(previous = true).spans.single().node.name)
                same(3, history.activity(previous = true).members.size)
                settings.update {
                    it.copy(members = listOf(scout.copy(name = "QA"), reviewer.copy(on = false)))
                }
                same(listOf("QA"), names())
                answer.roster = emptyList()
                answer.teamId = null
                same(listOf("QA"), names())
                same(
                    "Builder",
                    ws.teamHistory(answer).activity(previous = true).members.single().name,
                )
                settings.update { it.copy(team = false) }
                same(emptyList<String>(), names())
                answer.parts.single().role = "bb-helper"
                same(listOf("Builder"), names())
            }
        }
    }

    test("teams: a bb lead names and calls only the selected team") {
        val bb = FakeBb()
        val provider = FakeProvider(0)
        val b = Bench(provider, bb)
        try {
            val place =
                BbServer(
                    id = "b1",
                    name = "Remote",
                    ssh = false,
                    address = "http://bb.test",
                    program = "fake-bb team",
                )
            val scout =
                research.members.single().copy(connection = b.settings.value.connection(null).id)
            b.settings.update {
                it.copy(
                    team = true,
                    bb = listOf(place),
                    members = listOf(developer),
                    extraTeams = listOf(research.copy(members = listOf(scout))),
                )
            }
            sh(b.dir, "git", "init", "-q", "-b", "main")
            sh(b.dir, "git", "config", "user.name", "Me")
            sh(b.dir, "git", "config", "user.email", "me@here")
            Files.writeString(b.dir.resolve("example.txt"), "test")
            sh(b.dir, "git", "add", ".")
            sh(b.dir, "git", "commit", "-qm", "base")
            val play = Files.createDirectories(bb.root.resolve("play"))
            Files.writeString(
                play.resolve("1"),
                "${BbPlay.REPLY}\n```delegate\n{\"agent\":\"Scout\",\"title\":\"Check\",\"task\":\"Find the file\"}\n```",
            )
            Files.writeString(play.resolve("2"), "${BbPlay.REPLY}\nDone.")
            provider.then(FakeProvider.text("Found example.txt"))
            onUi {
                val selection = b.ws.selection
                selection.use(selection.models().first { it.label == place.title })
                selection.useTeam(research.id)
            }
            onUi { b.ws.answers.submit("Inspect the data") }
            waitFor("permission to copy the test project") { b.ws.answers.needsUser(b.ws.chat) }
            onUi {
                val request = b.last.parts.last { it.state == "wait" }
                same("bb-copy", request.kind)
                b.ws.answers.approve(request, "yes")
            }
            waitFor("the bb lead and the scout", 60) { !b.ws.answers.busy }
            same(null, b.last.error)
            same(research.id, b.last.teamId)
            same(scout.id, b.last.roster.single().id)
            val prompt = Files.readString(bb.root.resolve("words.1"))
            yes("Scout" in prompt && "Builder" !in prompt)
            yes("Found example.txt" in Files.readString(bb.root.resolve("words.2")))
        } finally {
            b.close()
            provider.close()
        }
    }
}
