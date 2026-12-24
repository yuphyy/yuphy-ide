// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.engine.testing.FakeProvider

internal fun bbConnectionsTests() {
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
