// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import java.nio.file.Files
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.*
import yuphy.engine.AgentEngine

internal fun bbGuidanceTests() {
    test("bb: steer the active thread once via standard input and keep one answer") {
        val bb = FakeBb()
        val services = DesktopServices(Files.createTempDirectory("bb-steer"), bb)
        services.settings.update {
            it.copy(
                bb =
                    listOf(
                        BbServer(
                            id = "first",
                            program = "fake-bb steer",
                            ssh = false,
                            mirror = false,
                        )
                    )
            )
        }
        val engine = AgentEngine(services)
        val w = Workspace(services, engine, services.projects.talk(), ::runOnUi, {})
        val words = "Добавь проверку\nвместо выкладки"
        try {
            onUi {
                w.load()
                w.answers.submit("plan")
                w.draft.replace(words)
                yes(w.answers.steer())
            }
            waitFor("clarification in bb") { !w.answers.busy }
            same(null, w.chat!!.messages.last().error)
            same(words, Files.readString(bb.root.resolve("sent")).trim())
            val calls = Files.readAllLines(bb.root.resolve("calls"))
            val sent = calls.single { it.startsWith("thread tell") }
            yes("--mode steer-if-supported --message-file -" in sent && "Добавь" !in sent)
            same(2, w.chat!!.messages.size)
            same(words, w.chat!!.messages.last().parts.single { it.type == "guidance" }.text)
            yes(w.answers.queue.isEmpty())
        } finally {
            onUi { w.dispose() }
            engine.close()
        }
    }
}
