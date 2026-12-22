package yuphy.desktop.infrastructure.bb

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.application.port.BbConnector
import yuphy.desktop.domain.bb.BbServer

/** Reaches servers of bb over ssh or with the bb of this computer. */
class BbConnections(private val app: AppServices, private val credentials: BbCredentials) :
    BbConnector {
    override fun connect(server: BbServer): BbClient =
        if (server.ssh) SshBbClient(app, server) else LocalBbClient(app, server, credentials)

    override fun signedIn(server: BbServer): Boolean = credentials.of(server) != null

    override fun signIn(server: BbServer, code: String): String = credentials.redeem(server, code)

    override fun signOut(server: BbServer) = credentials.forget(server)

    override fun knownHosts(): List<String> =
        runCatching {
                BbServer.hosts(
                    Files.readAllLines(Path.of(System.getProperty("user.home"), ".ssh", "config"))
                )
            }
            .getOrDefault(emptyList())
}
