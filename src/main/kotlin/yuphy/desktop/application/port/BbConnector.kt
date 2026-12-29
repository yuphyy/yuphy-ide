// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.port

import yuphy.desktop.domain.bb.BbServer
import yuphy.engine.common.Cancel

/** Reaches servers of bb. */
interface BbConnector {
    /**
     * Resolve only a registered local machine. A missing mapping never implies the default host.
     */
    fun localWorkspace(
        host: String,
        folder: String,
        common: String,
        branch: String,
        head: String,
        distro: String,
        cancel: Cancel,
    ): String? = null

    /** The connection is made with the first command. */
    fun connect(server: BbServer): BbClient

    /** The agent works right in the folders of this computer. Quick: nothing is asked. */
    fun worksHere(server: BbServer): Boolean = connect(server).use { it.here }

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
