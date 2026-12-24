// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import yuphy.desktop.common.MAC
import yuphy.desktop.common.WINDOWS

/**
 * Java knows only the public certificate authorities. A server of a company often has a certificate
 * of the company's own authority, which the administrator has added to the system: such servers are
 * trusted here as well, as in a browser.
 */
object SystemTrust {
    private val LINUX =
        listOf(
            "/etc/ssl/certs/ca-certificates.crt",
            "/etc/pki/tls/certs/ca-bundle.crt",
            "/etc/ssl/ca-bundle.pem",
            "/etc/ssl/cert.pem",
        )

    fun context(system: List<KeyStore> = system()): SSLContext {
        val all =
            (listOf<KeyStore?>(null) + system).mapNotNull {
                runCatching { manager(it) }.getOrNull()
            }
        return SSLContext.getInstance("TLS").apply { init(null, arrayOf(AnyOf(all)), null) }
    }

    private fun manager(store: KeyStore?): X509ExtendedTrustManager {
        val f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        f.init(store)
        return f.trustManagers.filterIsInstance<X509ExtendedTrustManager>().first()
    }

    private fun system(): List<KeyStore> {
        val names =
            if (WINDOWS) listOf("Windows-ROOT")
            else if (MAC) listOf("KeychainStore", "KeychainStore-ROOT") else emptyList()
        val stores =
            names.mapNotNull { n ->
                runCatching { KeyStore.getInstance(n).apply { load(null, null) } }.getOrNull()
            }
        return stores +
            if (WINDOWS || MAC) emptyList()
            else
                listOfNotNull(
                    LINUX.map { Path.of(it) }
                        .firstOrNull { Files.isReadable(it) }
                        ?.let { runCatching { pem(it) }.getOrNull() }
                )
    }

    fun pem(file: Path): KeyStore {
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        Files.newInputStream(file)
            .use { CertificateFactory.getInstance("X.509").generateCertificates(it) }
            .forEachIndexed { i, cert -> store.setCertificateEntry("c$i", cert) }
        return store
    }

    /**
     * A certificate is good when one of the managers accepts it. Each of them checks everything,
     * the name of the host too.
     */
    private class AnyOf(private val all: List<X509ExtendedTrustManager>) :
        X509ExtendedTrustManager() {
        private fun one(check: (X509ExtendedTrustManager) -> Unit) {
            var first: CertificateException? = null
            for (m in all) try {
                return check(m)
            } catch (e: CertificateException) {
                if (first == null) first = e
            }
            throw first ?: CertificateException("no trusted certificates")
        }

        override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) = one {
            it.checkServerTrusted(chain, type)
        }

        override fun checkServerTrusted(
            chain: Array<X509Certificate>,
            type: String,
            socket: Socket,
        ) = one { it.checkServerTrusted(chain, type, socket) }

        override fun checkServerTrusted(
            chain: Array<X509Certificate>,
            type: String,
            engine: SSLEngine,
        ) = one { it.checkServerTrusted(chain, type, engine) }

        override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = one {
            it.checkClientTrusted(chain, type)
        }

        override fun checkClientTrusted(
            chain: Array<X509Certificate>,
            type: String,
            socket: Socket,
        ) = one { it.checkClientTrusted(chain, type, socket) }

        override fun checkClientTrusted(
            chain: Array<X509Certificate>,
            type: String,
            engine: SSLEngine,
        ) = one { it.checkClientTrusted(chain, type, engine) }

        override fun getAcceptedIssuers(): Array<X509Certificate> =
            all.flatMap { it.acceptedIssuers.asList() }.toTypedArray()
    }
}
