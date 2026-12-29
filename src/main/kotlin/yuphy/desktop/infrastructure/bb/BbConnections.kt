// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.application.port.BbConnector
import yuphy.desktop.domain.bb.BbServer
import yuphy.engine.common.Cancel

/** Reaches servers of bb over ssh or with the bb of this computer. */
class BbConnections(
    private val app: AppServices,
    private val credentials: BbCredentials,
    private val home: Path = Path.of(System.getProperty("user.home")),
) : BbConnector {
    override fun localWorkspace(
        host: String,
        folder: String,
        common: String,
        branch: String,
        head: String,
        distro: String,
        cancel: Cancel,
    ): String? {
        cancel.check()
        if (distro.isNotEmpty())
            return WslWorkspace.resolve(
                app,
                home,
                host,
                folder,
                common,
                branch,
                head,
                distro,
                cancel,
            )
        return folder.takeIf { BbHostIds.registered(home, host) }
    }

    override fun connect(server: BbServer): BbClient {
        val ids = BbHostIds.read(home)
        return if (server.ssh) SshBbClient(app, server, ids)
        else LocalBbClient(app, server, credentials, ids)
    }

    override fun signedIn(server: BbServer): Boolean = credentials.of(server) != null

    override fun signIn(server: BbServer, code: String): String = credentials.redeem(server, code)

    override fun signOut(server: BbServer) = credentials.forget(server)

    override fun knownHosts(): List<String> =
        runCatching { BbServer.hosts(Files.readAllLines(home.resolve(".ssh").resolve("config"))) }
            .getOrDefault(emptyList())
}
