// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.settings

import java.net.URI
import yuphy.desktop.application.port.KeyStore
import yuphy.desktop.domain.settings.Connection
import yuphy.engine.llm.Provider

/**
 * Keys of the providers. Every connection has its own key, and it is bound to the address, so it
 * never goes to another provider by mistake. A connection without a key takes the one of another
 * connection to the same address.
 */
class ProviderKeys(private val keys: KeyStore) {
    private val changes = java.util.concurrent.atomic.AtomicLong()
    internal val revision
        get() = changes.get()

    /** @param all connections of the settings */
    fun keyFor(connection: Connection, all: List<Connection>): String {
        val address = address(connection) ?: return ""
        val same = all.filter { it.id != connection.id && address(it) == address }
        return (listOf(connection) + same).firstNotNullOfOrNull {
            keys.get(name(address, it.id)).ifEmpty { null }
        } ?: ""
    }

    /** False when the protected storage did not work. */
    fun setKey(connection: Connection, key: String): Boolean {
        val name = name(address(connection) ?: return true, connection.id)
        if (keys.get(name) == key) return true
        changes.incrementAndGet()
        return try {
            keys.set(name, key)
        } finally {
            changes.incrementAndGet()
        }
    }

    private fun address(connection: Connection): String? {
        val uri = URI.create(Provider.normalize(connection.baseUrl) ?: return null)
        return uri.host.lowercase() + if (uri.port > 0) "-" + uri.port else ""
    }

    private fun name(address: String, id: String) =
        "key-$address" + if (id == Connection.FIRST) "" else ".$id"
}
