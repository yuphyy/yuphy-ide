// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import yuphy.desktop.common.MAC
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.same
import yuphy.desktop.testing.sh
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes

internal fun bbGateTests() {
    if (!WINDOWS && !MAC)
        test("bb: signing in at the gate, files come through the terminal of bb") {
            val far = Files.createTempDirectory("bb").toRealPath()
            sh(far, "git", "init", "-q", "-b", "main", "wt")
            for ((k, v) in listOf("user.name" to "S", "user.email" to "s@s")) sh(
                far.resolve("wt"),
                "git",
                "config",
                k,
                v,
            )
            Files.writeString(far.resolve("wt/a.txt"), "one\n")
            sh(far.resolve("wt"), "git", "add", "-A")
            sh(far.resolve("wt"), "git", "commit", "-qm", "start")
            val here = Files.createTempDirectory("here").toRealPath()
            sh(here, "git", "clone", "-q", far.resolve("wt").toString(), "p")
            Files.writeString(far.resolve("wt/a.txt"), "one\ntwo\n")
            Files.write(far.resolve("wt/new file.bin"), byteArrayOf(0, 1, 2, 10, 13))
            val asked = CopyOnWriteArrayList<String>()
            val gate =
                com.sun.net.httpserver.HttpServer.create(InetSocketAddress("127.0.0.2", 0), 0)
            val address = "http://127.0.0.2:${gate.address.port}"
            gate.createContext("/api/connect/redeem-machine") { x ->
                val body = String(x.requestBody.readBytes())
                asked.add(body)
                val good = "GOOD-CODE" in body
                val out =
                    (if (good)
                            "{\"credential\":\"pass-1\",\"machineId\":\"m\",\"serverUrl\":\"$address\"}"
                        else "{}")
                        .toByteArray()
                x.sendResponseHeaders(if (good) 200 else 404, out.size.toLong())
                x.responseBody.use { it.write(out) }
            }
            gate.start()
            val program =
                Files.writeString(
                    far.resolve("bb"),
                    """
            #!/bin/sh
            [ "${'$'}BB_SERVER_HEADERS" = '{"x-bb-connect-machine":"pass-1"}' ] && [ "${'$'}BB_SERVER_URL" = "$address" ] || { echo '{"ok":false,"error":{"code":"http_401","message":"HTTP 401: Unauthorized"}}'; exit 1; }
            case "${'$'}1 ${'$'}2" in
              "project list") echo "[{\"id\":\"p\",\"name\":\"${'$'}(basename "${'$'}BB_DATA_DIR")\"}]" ;;
              "terminal run") while [ "${'$'}1" != -- ]; do shift; done; shift; cd "$far/wt"; o=${'$'}("${'$'}@" | awk '{ printf "%s\\n", ${'$'}0 }'); printf '{"exitCode":143,"truncated":false,"output":"%s"}' "${'$'}o"; exit 143 ;;
            esac
        """
                        .trimIndent() + "\n",
                )
            program.toFile().setExecutable(true)
            val home = Files.createTempDirectory("agent-home")
            val app = DesktopServices(home)
            val b = BbServer(id = "g", ssh = false, address = address, program = program.toString())
            BbServer.testGate = address
            yes(
                "sign in" in
                    runCatching { app.bb.connect(b).projects() }.exceptionOrNull()!!.message!!
            )
            yes(
                "did not fit" in
                    runCatching { app.bb.signIn(b, "abcd-1234") }.exceptionOrNull()!!.message!!
            )
            same(address, app.bb.signIn(b, " good-code "))
            yes(asked.last().contains("\"kind\":\"host\"") && asked.last().contains("yuphy IDE"))
            yes(app.bb.signedIn(b))
            // it goes nowhere else
            yes(!app.bb.signedIn(b.copy(address = "http://127.0.0.2:1")))
            val line = app.bb.connect(b)
            same(listOf("g"), line.projects().map { it.name })
            val work =
                BbTask().also {
                    it.thread = "thr_1"
                    it.path = far.resolve("wt").toString()
                    it.environment = "env_1"
                }
            BbWorkFiles.commitWork(line, work, "", "It's done", GitAuthor("Me O'Neil", "me@here"))
            same(listOf("a.txt 1", "new file.bin 0"), work.files.map { "${it.path} ${it.added}" })
            same("one\n" to "one\ntwo\n", BbWorkFiles.texts(line, work, work.files[0]))
            val from = line.source(work)
            val p = here.resolve("p")
            sh(p, "git", "fetch", "-q", from.from, from.ref + ":refs/heads/bb/x")
            same("Me O'Neil It's done", sh(p, "git", "log", "-1", "--format=%an %s", "bb/x").trim())
            sh(p, "git", "switch", "-q", "bb/x")
            yes(
                Files.readAllBytes(p.resolve("new file.bin"))
                    .contentEquals(byteArrayOf(0, 1, 2, 10, 13))
            )
            // nothing has changed: the same commit
            val before = work.commit
            BbWorkFiles.commitWork(line, work, "", "Again", GitAuthor("Me", "me@here"))
            same(before, work.commit)
            app.bb.signOut(b)
            yes(!app.bb.signedIn(b))
            BbServer.testGate = null
            gate.stop(0)
        }
}
