// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import yuphy.desktop.application.port.KeyStore
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.testing.same
import yuphy.desktop.testing.sh
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes

internal fun systemTests() {
    test(
        "a server of a company: trusted when the system trusts its authority, never by a wrong name"
    ) {
        val d = Files.createTempDirectory("tls")
        val keytool =
            Path.of(
                    System.getProperty("java.home"),
                    "bin",
                    if (WINDOWS) "keytool.exe" else "keytool",
                )
                .toString()
        val pass = "changeit"
        sh(
            d,
            keytool,
            "-genkeypair",
            "-alias",
            "s",
            "-keyalg",
            "RSA",
            "-dname",
            "CN=localhost",
            "-ext",
            "SAN=dns:localhost",
            "-keystore",
            "s.p12",
            "-storepass",
            pass,
            "-storetype",
            "PKCS12",
        )
        sh(
            d,
            keytool,
            "-exportcert",
            "-rfc",
            "-alias",
            "s",
            "-keystore",
            "s.p12",
            "-storepass",
            pass,
            "-file",
            "s.pem",
        )
        val keys =
            java.security.KeyStore.getInstance("PKCS12").apply {
                Files.newInputStream(d.resolve("s.p12")).use { load(it, pass.toCharArray()) }
            }
        val kmf =
            KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(keys, pass.toCharArray())
            }
        val ctx = SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, null, null) }
        val server =
            com.sun.net.httpserver.HttpsServer.create(
                InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
                0,
            )
        server.httpsConfigurator = com.sun.net.httpserver.HttpsConfigurator(ctx)
        server.createContext("/") { ex ->
            ex.sendResponseHeaders(204, -1)
            ex.close()
        }
        server.start()
        fun ask(host: String, trust: SSLContext) = runCatching {
            HttpClient.newBuilder()
                .sslContext(trust)
                .build()
                .send(
                    HttpRequest.newBuilder(URI("https://$host:${server.address.port}/")).build(),
                    HttpResponse.BodyHandlers.discarding(),
                )
                .statusCode()
        }
        val known = SystemTrust.context(listOf(SystemTrust.pem(d.resolve("s.pem"))))
        same(204, ask("localhost", known).getOrThrow())
        yes(ask("127.0.0.1", known).exceptionOrNull() is SSLException, "another name was accepted")
        yes(
            ask("localhost", SystemTrust.context(emptyList())).exceptionOrNull() is SSLException,
            "an unknown certificate was accepted",
        )
        SystemTrust.context()
        server.stop(0)
    }

    test("a second start hands its folder over") {
        val r = StartRequests(Files.createTempDirectory("requests"))
        same(null, r.take())
        r.send("/tmp/мой проект")
        same("/tmp/мой проект", r.take())
        same(null, r.take())
        r.send("")
        same("", r.take())
    }
}
