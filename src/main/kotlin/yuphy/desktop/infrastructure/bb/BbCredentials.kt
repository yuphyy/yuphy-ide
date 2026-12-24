// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import com.google.gson.JsonObject
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import yuphy.desktop.application.port.KeyStore
import yuphy.desktop.common.OS_NAME
import yuphy.desktop.common.parseObject
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbServer
import yuphy.engine.common.Product

/**
 * The sign-in of this program at getbb.app. The owner of the account makes a one-time code for a
 * device in the settings of bb, the program exchanges it for a credential of its own. It stands
 * among the devices of the account and can be revoked there.
 */
class BbCredentials(private val keys: KeyStore, private val http: () -> HttpClient) {
    /** The credential, only for the address it was given for. Slow the first time. */
    fun of(server: BbServer): String? =
        keys.get(server.secret).split('\n').let {
            if (it.size == 2 && it[0] == server.web) it[1] else null
        }

    fun forget(server: BbServer) {
        keys.set(server.secret, "")
    }

    /** Exchanges a one-time code. Returns the address the code belongs to. */
    fun redeem(server: BbServer, code: String): String {
        val gate = server.gate ?: throw BbException("no gate")
        val name = gate.substringAfter("://")
        val answer = send(gate, code)
        if (answer.statusCode() == 429)
            throw BbException(
                tr(
                    "Too many attempts. Wait a few minutes.",
                    "Слишком много попыток. Подождите несколько минут.",
                )
            )
        if (answer.statusCode() !in 200..299)
            throw BbException(
                tr(
                    "The code did not fit (HTTP ${answer.statusCode()}). It works once and for ten minutes. Take it in bb itself: Settings → Mobile → Add mobile device. The code from the page of getbb.app is for the server and does not fit here.",
                    "Код не подошёл (HTTP ${answer.statusCode()}). Он одноразовый и живёт десять минут. Возьмите его в самом bb: Settings → Mobile → Add mobile device. Код со страницы getbb.app предназначен для сервера и сюда не подходит.",
                )
            )
        val given = parseObject(answer.body())
        val credential = given?.text("credential") ?: ""
        val web = given?.let { BbServer(address = it.text("serverUrl")).web }
        if (credential.isEmpty() || web == null || BbServer(address = web).gate != gate)
            throw BbException(
                tr(
                    "$name gave an answer the program does not understand.",
                    "$name прислал непонятный ответ.",
                )
            )
        keys.set(server.secret, web + "\n" + credential)
        return web
    }

    private fun send(gate: String, code: String): HttpResponse<String> {
        val body =
            JsonObject().apply {
                addProperty("code", code.trim().uppercase())
                addProperty(
                    "deviceName",
                    Product.NAME +
                        " · " +
                        (runCatching { InetAddress.getLocalHost().hostName }.getOrNull() ?: OS_NAME)
                            .take(60),
                )
                addProperty("kind", "host")
            }
        val request =
            HttpRequest.newBuilder(URI.create("$gate/api/connect/redeem-machine"))
                .timeout(Duration.ofSeconds(30))
                .header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build()
        return try {
            http().send(request, HttpResponse.BodyHandlers.ofString())
        } catch (e: InterruptedException) {
            throw BbException("interrupted")
        } catch (e: IOException) {
            val name = gate.substringAfter("://")
            throw BbException(
                tr("$name does not answer: ", "$name не отвечает: ") +
                    (e.message ?: e.javaClass.simpleName)
            )
        }
    }

    companion object {
        const val HEADER = "x-bb-connect-machine"
    }
}
