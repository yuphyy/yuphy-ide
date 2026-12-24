// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.port

/** The protected storage of the system: API keys, sign-ins, settings of MCP servers. */
interface KeyStore {
    /**
     * An empty string when there is no such key. May be slow the first time: call it in the
     * background.
     */
    fun get(name: String): String

    /** Returns false when the protected storage did not work and the value is in a plain file. */
    fun set(name: String, value: String): Boolean
}
