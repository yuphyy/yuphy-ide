// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.ConnectionLostException
import yuphy.engine.common.Product
import yuphy.engine.process.ProgramFinder

/**
 * One connection of ssh with a shell at the other end; commands go to it one after another. Keys,
 * names and jumps are taken from the user's own ssh. The program knows no passwords and never
 * agrees to an unknown server for the user.
 */
internal class SshConnection(private val app: AppServices, private val server: BbServer) :
    Closeable {
    /** Stands at the end of the output of every command. */
    val mark =
        Product.ID +
            "-" +
            (1..12).map { "abcdefghijklmnopqrstuvwxyz0123456789".random() }.joinToString("")

    @Volatile private var process: Process? = null
    @Volatile private var closed = false
    private var output: InputStream? = null
    private var errors = LinkedBlockingQueue<String>()

    /** Runs a script. The connection is made with the first one. */
    @Synchronized
    fun run(script: String, seconds: Int): BbClient.Output {
        if (process?.isAlive != true) open()
        return exchange(script, seconds)
    }

    private fun open() {
        if (closed) throw ConnectionLostException("closed")
        if (!server.ready)
            throw BbException(
                tr(
                    "The server must look like user@host or be a name from ~/.ssh/config.",
                    "Сервер должен выглядеть как user@host или быть именем из ~/.ssh/config.",
                )
            )
        val started =
            app.startSeparate(command(), emptyMap(), Path.of(System.getProperty("user.home")))
        val said = LinkedBlockingQueue<String>()
        errors = said
        readLines(started.errorStream) { said.offer(it) }
        output = started.inputStream.buffered(1 shl 16)
        process = started
        if (closed) started.destroyForcibly()
        exchange(FIND_PROGRAMS, 60, first = true)
    }

    private fun command(): List<String> {
        val to = server.host.trim()
        val port = to.substringAfterLast(':', "")
        return listOf(program()) +
            OPTIONS +
            listOf(
                "-T",
                "-o",
                "ConnectTimeout=20",
                "-o",
                "ServerAliveInterval=15",
                "-o",
                "ServerAliveCountMax=4",
                "-o",
                "LogLevel=ERROR",
            ) +
            (if (port.isEmpty()) emptyList() else listOf("-p", port)) +
            listOf(to.substringBeforeLast(':'), "sh")
    }

    /** ssh of this computer. */
    fun program(): String =
        ProgramFinder.find("ssh", app.environment(), Path.of("."))
            ?: Path.of("C:\\Windows\\System32\\OpenSSH\\ssh.exe")
                .takeIf { WINDOWS && Files.isRegularFile(it) }
                ?.toString()
            ?: throw BbException(
                tr(
                    "There is no ssh on this computer. On Windows: Settings → System → Optional features → OpenSSH Client.",
                    "На этом компьютере нет ssh. В Windows: Параметры → Система → Дополнительные компоненты → Клиент OpenSSH.",
                )
            )

    private fun exchange(script: String, seconds: Int, first: Boolean = false): BbClient.Output {
        val p = process!!
        val limit = ProcessTimeout(seconds, p)
        try {
            p.outputStream.apply {
                write(
                    "$script\nprintf '\\n%s %s\\n' '$mark' \"\$?\"\nprintf '%s\\n' '$mark' >&2\n"
                        .toByteArray()
                )
                flush()
            }
            return readAnswer(output!!)
        } catch (e: IOException) {
            p.destroyForcibly()
            process = null
            if (limit.isOver)
                throw ConnectionLostException(
                    tr(
                        "The server did not answer in $seconds seconds.",
                        "Сервер не ответил за $seconds секунд.",
                    )
                )
            Thread.sleep(150) // the reason comes by another way
            val said =
                generateSequence { errors.poll() }.filter { mark !in it }.joinToString("\n").trim()
            throw if (first && !SshProblems.temporary(said))
                BbException(SshProblems.explain(server, said))
            else ConnectionLostException(SshProblems.explain(server, said))
        } finally {
            limit.close()
        }
    }

    /** Reads until the line with the mark and the exit code. */
    private fun readAnswer(from: InputStream): BbClient.Output {
        val got = ByteArrayOutputStream()
        var line = 0 // where the current one begins
        while (true) {
            val b = from.read()
            if (b < 0) throw IOException("closed")
            if (b != '\n'.code) {
                got.write(b)
                if (got.size() > MAX_ANSWER) throw IOException("too much")
                continue
            }
            val size = got.size()
            if (size - line in mark.length + 2..mark.length + 5) {
                val all = got.toByteArray()
                val words = String(all, line, size - line, Charsets.UTF_8)
                if (words.startsWith("$mark "))
                    return BbClient.Output(
                        words.substringAfter(' ').toIntOrNull() ?: -1,
                        all.copyOf(maxOf(0, line - 1)),
                        readErrors(),
                    )
            }
            got.write(b)
            line = got.size()
        }
    }

    /** What the last command has written to its second output. */
    private fun readErrors(): String {
        val all = StringBuilder()
        while (true) {
            val l = errors.poll(2, TimeUnit.SECONDS) ?: break
            if (l.startsWith(mark)) break
            if (all.length < MAX_ERRORS) all.append(l).append('\n')
        }
        return all.toString()
    }

    override fun close() {
        closed = true
        process?.destroyForcibly()
    }

    companion object {
        private const val MAX_ANSWER = 40_000_000
        private const val MAX_ERRORS = 20_000

        /** No questions: there is nobody to answer them. */
        val OPTIONS = listOf("-o", "BatchMode=yes")

        /**
         * A command over ssh does not get the variables of the user's terminal, so bb from npm or
         * nvm would not be found.
         */
        private val FIND_PROGRAMS =
            """
            for d in "${'$'}HOME/.local/bin" "${'$'}HOME/bin" "${'$'}HOME/.npm-global/bin" "${'$'}HOME/.volta/bin" "${'$'}HOME/.bun/bin" "${'$'}HOME"/.nvm/versions/node/*/bin /usr/local/bin /opt/homebrew/bin; do [ -d "${'$'}d" ] && PATH="${'$'}PATH:${'$'}d"; done
            command -v bb >/dev/null 2>&1 || { p=${'$'}("${'$'}{SHELL:-sh}" -ilc 'printf "\n%s" "${'$'}PATH"' 2>/dev/null </dev/null | tail -n 1); [ -n "${'$'}p" ] && PATH="${'$'}p:${'$'}PATH"; }
            export PATH GIT_TERMINAL_PROMPT=0 LANGUAGE=en
            """
                .trimIndent()
    }
}
