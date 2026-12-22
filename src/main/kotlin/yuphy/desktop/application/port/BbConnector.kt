package yuphy.desktop.application.port

import yuphy.desktop.domain.bb.BbServer

/** Reaches servers of bb. */
interface BbConnector {
    /** The connection is made with the first command. */
    fun connect(server: BbServer): BbClient

    /** This program is among the devices of the account at the gate of the server. */
    fun signedIn(server: BbServer): Boolean

    /**
     * Exchanges a one-time code for a sign-in of this program. Returns the address the code belongs
     * to.
     */
    fun signIn(server: BbServer, code: String): String

    fun signOut(server: BbServer)

    /** Servers from the configuration of ssh of this user. */
    fun knownHosts(): List<String>
}
