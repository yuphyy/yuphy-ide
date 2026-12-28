// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.JsonParser
import java.nio.file.Files
import yuphy.desktop.application.chat.ChatJson
import yuphy.desktop.common.text
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.testing.FakeProvider

internal fun projectTests(b: Bench) {
    val ws = b.ws
    val p = b.provider

    test("memory of the project: the user chooses what is written") {
        val was = ws.chat
        val file = b.dir.resolve("AGENTS.md")
        Files.writeString(file, "# Shop\n\n## Project memory\n\n- Build: ant\n")
        onUi { ws.openChat(null) }
        val words =
            JsonParser.parseString("""["Build: ./gradlew build", "Prices are in cents"]""")
                .asJsonArray
        p.then(
            FakeProvider.calls(
                "Remember",
                FakeProvider.args("add", words, "outdated", "Build: ant"),
            ),
            FakeProvider.text("Done."),
        )
        b.ask("Learn")
        val m = b.last
        same(
            listOf("Build: ./gradlew build", "Prices are in cents", "Build: ant"),
            m.memory.map { it.text },
        )
        same(listOf(false, false, true), m.memory.map { it.outdated })
        same("AGENTS.md", m.memoryFile)
        yes(
            m.memory.all { it.on } && Files.readString(file).endsWith("- Build: ant\n"),
            "nothing is written yet",
        )
        onUi {
            ws.memory.toggle(m.memory[1])
            ws.memory.write(m)
        }
        waitFor("AGENTS.md") { m.memoryState == "saved" }
        same("# Shop\n\n## Project memory\n\n- Build: ./gradlew build\n", Files.readString(file))
        p.then(
            FakeProvider.calls("Remember", FakeProvider.args("add", "One more")),
            FakeProvider.text("Done."),
        )
        b.ask("Again")
        onUi { ws.memory.decline(b.last) }
        same("declined", b.last.memoryState)
        yes(!Files.readString(file).contains("One more"))
        b.settings.update { it.copy(memory = false) }
        p.then(FakeProvider.text("Done."))
        b.ask("And again")
        yes(
            !p.last().get("tools").toString().contains("\"Remember\""),
            "turned off in the settings",
        )
        b.settings.update { it.copy(memory = true) }
        Files.delete(file)
        onUi {
            ws.deleteChat(ws.chat!!)
            ws.openChat(was)
        }
    }

    test("errors of the provider are shown, the settings are offered") {
        p.then(FakeProvider.error(401, "bad key"))
        b.ask("hello")
        yes(b.last.error != null && b.last.settings, "" + b.last.error)
        yes(
            b.last.error!!.none { it in 'а'..'я' },
            "Russian text in the English interface: " + b.last.error,
        )
    }

    test("chats are kept, an interrupted answer is closed") {
        val n = onUi { ws.conversations.all.size }
        same(3, n)
        val file = b.home.resolve("chats").resolve(ws.project.key()).resolve("state.json")
        waitFor("saving") { Files.exists(file) && Files.readString(file).contains("bad key") }
        val s = ChatJson.read(Files.readString(file))
        s.chats[0].messages.last().also {
            it.done = false
            it.error = null
            it.parts.add(
                AnswerPart().also { q ->
                    q.type = "step"
                    q.state = "run"
                }
            )
        }
        val other = Files.createTempDirectory("agent-project-2")
        val info = b.services.projects.open(other)
        val f2 = b.home.resolve("chats").resolve(info.key()).resolve("state.json")
        Files.createDirectories(f2.parent)
        Files.writeString(f2, ChatJson.write(s))
        val w2 = b.workspace(info)
        onUi { w2.load() }
        val m = w2.conversations.all[0].messages.last()
        yes(m.stopped && m.done && m.parts.last().state == "denied")
        onUi { w2.deleteChat(w2.conversations.all[0]) }
        same(2, onUi { w2.conversations.all.size })
        onUi { w2.dispose() }
        same(2, ChatJson.read(Files.readString(f2)).chats.size)
    }

    test(
        "terminal: change the last interpretation twice without another process or history entry"
    ) {
        val c = ws.console
        val ansi = charset("windows-1251")
        val command = "echo text"
        onUi {
            c.clear()
            c.nextEncoding = ansi
            c.run(" ")
            same(ansi, c.nextEncoding)
            c.run(command)
            same(ansi, c.runningEncoding)
            same(null, c.nextEncoding)
        }
        waitFor("retained output") { !c.busy && c.canReadAgain }
        val history = onUi { c.history.toList() }
        val original = onUi { c.lines.toList() }
        onUi {
            c.nextEncoding = ansi
            c.readAgain(Charsets.UTF_16BE)
        }
        waitFor("alternate view") { c.lines != original }
        onUi { c.readAgain(null) }
        waitFor("original view") { c.lines == original }
        onUi {
            same(history, c.history)
            same(ansi, c.nextEncoding)
            same(null, c.runningEncoding)
            c.clear()
            yes(!c.canReadAgain)
            c.nextEncoding = null
        }
    }

    test("the console: output line by line, folders, stopping") {
        onUi {
            ws.console.clear()
            ws.console.run("echo привет && mkdir -p sub/deep")
        }
        waitFor("echo") { !ws.console.busy }
        same(
            listOf("$ echo привет && mkdir -p sub/deep", "привет"),
            onUi { ws.console.lines.toList() },
        )
        onUi { ws.console.run("cd sub/deep") }
        same(b.dir.resolve("sub/deep"), onUi { ws.console.dir })
        onUi { ws.console.run("cd nowhere") }
        same("No such folder: nowhere", onUi { ws.console.lines.last() })
        onUi {
            ws.console.run("cd ../..")
            ws.console.run("exit 3")
        }
        waitFor("exit") { !ws.console.busy }
        same("[exit code 3]", onUi { ws.console.lines.last() })
        onUi { ws.console.run("echo first; sleep 30; echo never") }
        waitFor("live output") { ws.console.lines.last() == "first" }
        onUi { ws.console.stop() }
        waitFor("stopping", 8) { !ws.console.busy }
        same("[stopped]", onUi { ws.console.lines.last() })
    }
}
