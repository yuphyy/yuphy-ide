// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.api.CapabilityPolicy
import yuphy.engine.common.Cancel
import yuphy.engine.mcp.McpServers
import yuphy.engine.testing.FakeProvider

internal fun accessTests(b: Bench) {
    test("MCP checks use the current project and never enable servers in a task") {
        val project = b.services.projects.describe(b.services.taskRoot.resolve("sample"))
        val provider = TaskProvider(b.services)
        yes(!CapabilityPolicy.current(provider, b.ws.project).manualServers())
        yes(CapabilityPolicy.current(b.services, b.ws.project).manualServers())
        val sample = """{"files":{"command":"unused"},"off":{"command":"unused","disabled":true}}"""
        val states = McpServers.check(b.services, sample, project, Cancel())
        same(CapabilityPolicy.TASK.reason(), states.first().error())
        yes(!states.last().enabled() && states.last().error() == null)
    }

    test("access stays with its chat after a restart and never passes to a new chat") {
        val folder = Files.createTempDirectory("chat-access")
        val first = b.workspace(folder)
        b.provider.then(FakeProvider.text("ok"))
        onUi {
            first.load()
            first.selection.choose(access = "read")
            first.answers.submit("Read")
        }
        waitFor("read only") { !first.answers.busy }
        same("read", first.chat!!.access)
        yes("\"name\":\"Write\"" !in b.provider.last().toString())
        onUi {
            first.selection.choose(access = "full")
            first.dispose()
        }
        val reopened = b.workspace(folder)
        try {
            onUi {
                reopened.load()
                val chat = reopened.chat!!
                same("full", reopened.selection.access)
                reopened.openChat(null)
                same("", reopened.selection.access)
                same("ask", b.settings.value.access)
                reopened.openChat(chat)
                same("full", reopened.selection.access)
                reopened.selection.choose(access = "")
                same("", chat.access)
            }
        } finally {
            onUi { reopened.dispose() }
        }
    }

    test("an ordinary chat can turn file creation off and never gets commands") {
        val talk = b.talk()
        onUi {
            talk.load()
            talk.selection.allowOnce(true)
            yes(!talk.selection.fullOnce)
        }
        try {
            for (level in listOf("read", "edit", "full")) {
                b.provider.then(FakeProvider.text("ok"))
                onUi {
                    talk.selection.choose(access = level)
                    talk.answers.submit("Answer")
                }
                waitFor("chat with $level") { !talk.answers.busy }
                val tools = b.provider.last().getAsJsonArray("tools").toString()
                same(level != "read", "\"name\":\"Write\"" in tools)
                yes("\"name\":\"Bash\"" !in tools)
            }
        } finally {
            onUi { talk.dispose() }
        }
    }
}
