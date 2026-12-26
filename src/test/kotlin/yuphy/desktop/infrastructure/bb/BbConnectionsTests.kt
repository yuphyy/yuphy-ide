// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.bb.BbTaskRun
import yuphy.desktop.application.bb.GitAuthor
import yuphy.desktop.application.bb.ProjectMirror
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.LocalProjectState
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.FakeBb
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes
import yuphy.engine.testing.FakeProvider

internal fun bbConnectionsTests() {
    test("bb: SSH can recover from network trouble but not a rejected key") {
        yes(SshProblems.temporary("Connection timed out"))
        yes(SshProblems.temporary("Connection reset by peer"))
        yes(!SshProblems.temporary("Permission denied (publickey)"))
        yes(!SshProblems.temporary("Host key verification failed"))
    }

    test("bb: Codex works directly in the selected machine folder without copying the project") {
        val bb = FakeBb()
        val user = Files.createTempDirectory("user")
        known(user.resolve(".bb-machines/pc"), "host_pc")
        val services = DesktopServices(user, bb)
        val app =
            object : AppServices by services {
                override val bb =
                    BbConnections(services, BbCredentials(services.keys) { error("no net") }, user)
            }
        val server =
            BbServer(
                id = "local",
                ssh = false,
                address = "https://bb.test",
                program = "fake-bb mirror",
                machine = "host_pc",
                agent = "codex",
            )
        val folder = Files.createDirectory(bb.root.resolve("мой проект"))
        val project = app.projects.open(folder)
        val mirror = ProjectMirror(app, project, server)
        val task = BbTask().apply { filesOnly = true }
        val events = mutableListOf<String>()
        val run = BbTaskRun(app, server, task, mirror, "local-chat")
        run.run(
            "do: PLAN",
            LocalProjectState.unknown(false),
            "Plan",
            GitAuthor.PROGRAM,
            {},
            {
                if (it["kind"]?.asString == "bb-copy") error("unexpected copy request")
                events.add(it["type"].asString)
            },
        )
        same("begun\n", Files.readString(folder.resolve("plan.txt")))
        same(folder.toString(), task.path)
        yes(!mirror.agreed && !task.open && "edited" in events && "done" in events)
        val calls = Files.readAllLines(bb.root.resolve("calls"))
        val spawn = calls.single { it.startsWith("thread spawn") }
        yes(
            "--machine host_pc" in spawn &&
                "--environment $folder" in spawn &&
                "--provider codex" in spawn,
            spawn,
        )
        yes(!Files.exists(bb.root.resolve("home/.yuphy")))
    }

    test("bb: this computer is known when it was added to a server as a machine") {
        val user = Files.createTempDirectory("user")
        known(user.resolve(".bb"), "host_own")
        known(user.resolve(".bb-machines/me.getbb.app"), "host_pc")
        same(setOf("host_own", "host_pc"), BbHostIds.read(user))
        same(emptySet<String>(), BbHostIds.read(user.resolve("nobody")))

        FakeProvider(0).use { provider ->
            val b = Bench(provider)
            val connections =
                BbConnections(b.services, BbCredentials(b.services.keys) { error("no net") }, user)
            val far = BbServer(id = "s", host = "dev@example.com")
            val gate = BbServer(id = "g", ssh = false, address = "https://me.getbb.app")
            fun places(server: BbServer) =
                listOf("", "host_pc", "host_vps").map {
                    connections.worksHere(server.copy(machine = it))
                }
            same(listOf(false, true, false), places(far))
            same(listOf(false, true, false), places(gate))
            same(listOf(true, true, false), places(gate.copy(address = "")))
            b.close()
        }
    }
}

private fun known(folder: Path, id: String) {
    Files.writeString(Files.createDirectories(folder).resolve("host-id"), "$id\n")
}
