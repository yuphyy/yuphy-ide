// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.port

import yuphy.desktop.domain.bb.BbAgent
import yuphy.desktop.domain.bb.BbModelOption
import yuphy.desktop.domain.bb.BbServer
import yuphy.engine.llm.Efforts

/**
 * Agents and models of the servers of bb, as far as they are known: nothing here waits for a
 * server.
 */
interface BbModels {
    /** Agents that have at least one model; the others are not installed there. */
    fun agents(b: BbServer): List<BbAgent>

    /** Everything that can answer on this server, agent by agent. */
    fun options(b: BbServer): List<BbModelOption>

    /** How a choice is called, also when the server does not offer it any more. */
    fun name(b: BbServer, pick: String): String

    /** Levels of thinking. The first one leaves the choice to bb. */
    fun efforts(b: BbServer, pick: String): List<Efforts.Choice>

    /**
     * The least thinking this choice has: enough for a line of text. Empty when it is not known.
     */
    fun quick(b: BbServer, pick: String): String
}
