// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.runtime.*
import java.io.IOException
import yuphy.desktop.application.bb.BbDiagnostics
import yuphy.desktop.application.bb.ServerOptions
import yuphy.desktop.application.bb.bbProblem
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.ui.state.App
import yuphy.engine.common.Product

/**
 * What the program knows about a server while its settings are open.
 *
 * @param now the settings of the server as they are at this moment
 */
@Stable
internal class BbServerCheck(
    private val app: App,
    private val now: () -> BbServer,
    private val change: (BbServer) -> Unit,
) {
    var verdict by mutableStateOf<Verdict?>(null)
        private set

    var busy by mutableStateOf(false)
        private set

    var options by mutableStateOf<ServerOptions?>(null)
        private set

    var diagnostics by mutableStateOf<BbDiagnostics?>(null)
        private set

    /** Models of the chosen agent, when the user has asked for them. */
    var models by mutableStateOf<List<Pair<String, String>>?>(null)
        private set

    /**
     * Whether there is a sign-in for this very address; null while the protected storage is being
     * read.
     */
    var signedIn by mutableStateOf<Boolean?>(null)
        private set

    private fun ask(what: String, diagnostics: BbDiagnostics? = null, work: (BbClient) -> Unit) {
        busy = true
        verdict = Verdict(what, null)
        val server = now()
        app.background {
            try {
                app.services.bb.connect(server).use(work)
            } catch (e: IOException) {
                app.ui { verdict = Verdict(bbProblem(e.message ?: e.toString()), false) }
            } finally {
                app.ui {
                    if (diagnostics != null) this.diagnostics = diagnostics
                    busy = false
                }
            }
        }
    }

    fun connect() {
        forget()
        val diagnostics = BbDiagnostics(now())
        ask(tr("Connecting…", "Подключаюсь…"), diagnostics) { client ->
            val got = diagnostics.check(client)
            app.ui {
                options = got
                verdict =
                    Verdict(
                        tr("Connected. ", "Подключено. ") +
                            count(
                                got.projects.size,
                                "project",
                                "projects",
                                "проект",
                                "проекта",
                                "проектов",
                            ) +
                            tr(", agents: ", ", агенты: ") +
                            got.agents.joinToString { it.second }.ifEmpty { tr("none", "нет") },
                        true,
                    )
            }
        }
    }

    /** The server is reached another way now: what it has said does not count. */
    fun forget() {
        verdict = null
        options = null
        diagnostics = null
        models = null
    }

    fun loadModels() {
        val agent = now().agent
        ask(tr("Asking bb…", "Спрашиваю bb…")) { client ->
            val list = client.models(agent)
            app.ui {
                models = list
                verdict =
                    if (list.isEmpty())
                        Verdict(tr("bb gave an empty list.", "bb вернул пустой список."), null)
                    else null
            }
        }
    }

    fun closeModels() {
        models = null
    }

    // ------------------------------------------------------------- the sign-in --

    fun lookForSignIn() {
        val server = now()
        signedIn = null
        if (server.gate == null) return
        app.background {
            val has = app.services.bb.signedIn(server)
            app.ui { if (now().address == server.address) signedIn = has }
        }
    }

    /** @param done is called when the code has fitted */
    fun signIn(code: String, done: () -> Unit) {
        forget()
        val server = now()
        ask(tr("Signing in…", "Вхожу…")) { client ->
            val web = if (server.gate != null) app.services.bb.signIn(server, code) else null
            if (web == null) client.ask("access", "login", "--code", code, "--label", Product.NAME)
            app.ui {
                done()
                signedIn = web != null
                // the code says itself which server it is for
                if (web != null && web != now().web) change(now().copy(address = web))
                verdict =
                    Verdict(
                        tr(
                            "Signed in. Check the connection and press “Save”.",
                            "Вход выполнен. Проверьте подключение и нажмите «Сохранить».",
                        ),
                        true,
                    )
            }
        }
    }

    fun signOut() {
        forget()
        val server = now()
        signedIn = false
        app.background { app.services.bb.signOut(server) }
    }
}
