package yuphy.desktop.infrastructure.bb

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.ConnectionLostException
import yuphy.desktop.domain.git.GitSource
import yuphy.engine.common.Product
import yuphy.engine.process.ProgramFinder

/**
 * "bb" and git of this computer. bb itself may be sent to a server elsewhere: it signs in there by
 * itself, see "bb access login".
 */
class LocalBbClient(
    private val app: AppServices,
    server: BbServer,
    private val credentials: BbCredentials,
    thisComputer: Set<String>,
) : BbClient(server, thisComputer) {
    private val home: Path = Path.of(System.getProperty("user.home"))

    override val bb: List<String> by lazy {
        val words = server.program.trim().ifEmpty { "bb" }.split(Regex("\\s+"))
        if (words.size > 1) return@lazy words
        val found =
            ProgramFinder.find(words[0], app.environment(), home) ?: throw BbException(noBb())
        // npm makes a .cmd file on Windows, and its interpreter spoils quotes and percent signs:
        // the script is started without it
        val script = Path.of(found).resolveSibling("node_modules/bb-app/dist/bb.js")
        if (WINDOWS && found.endsWith(".cmd", true) && Files.isRegularFile(script))
            listOf("node", script.toString())
        else listOf(found)
    }

    private val terminal =
        BbTerminal(
            { words, seconds -> run(bb + words, null, emptyMap(), null, seconds) },
            { file, computer ->
                ask("file", "read", file, "--host", computer, seconds = 600)
                    .asJsonObject
                    .text("content")
            },
            ::answer,
        )

    @Volatile private var now: Process? = null

    @Volatile private var closed = false

    override fun run(
        words: List<String>,
        input: String?,
        env: Map<String, String>,
        dir: String?,
        seconds: Int,
    ): Output {
        if (closed) throw ConnectionLostException("closed")
        val at =
            if (dir == null) home
            else
                runCatching { Path.of(dir) }.getOrNull()?.takeIf { Files.isDirectory(it) }
                    ?: throw BbException(
                        tr("The files are on the computer of bb.", "Файлы лежат на компьютере bb.")
                    )
        val p =
            app.startSeparate(
                if (WINDOWS) words.map(::quotedForWindows) else words,
                env + way(),
                at,
            )
        now = p
        val err = StringBuffer()
        val reading =
            readLines(p.errorStream) { if (err.length < 20_000) err.append(it).append('\n') }
        val limit = ProcessTimeout(seconds, p)
        try {
            runCatching {
                p.outputStream.use { o -> if (input != null) o.write(input.toByteArray()) }
            }
            val bytes = p.inputStream.readBytes()
            val code = p.waitFor()
            reading.join(1000)
            if (limit.isOver)
                throw BbException(
                    tr(
                        "bb did not answer in $seconds seconds.",
                        "bb не ответил за $seconds секунд.",
                    )
                )
            if (closed) throw ConnectionLostException("closed")
            return Output(code, bytes, err.toString())
        } finally {
            limit.close()
        }
    }

    /** Tells bb of this computer where to go and what to show at the gate. */
    private fun way(): Map<String, String> {
        val web = server.web ?: return emptyMap()
        val pass = credentials.of(server) ?: return mapOf("BB_SERVER_URL" to web)
        // a folder of its own: the settings of bb in the home folder may belong to another server
        return mapOf(
            "BB_SERVER_URL" to web,
            "BB_SERVER_HEADERS" to
                JsonObject().apply { addProperty(BbCredentials.HEADER, pass) }.toString(),
            "BB_DATA_DIR" to app.home.resolve("bb").resolve(server.id).toString(),
        )
    }

    /** The folder is on this computer: a server elsewhere may have one with the same name. */
    private fun near(path: String): Boolean =
        !away && runCatching { Files.isDirectory(Path.of(path)) }.getOrDefault(false)

    /** bb was sent to a server elsewhere, so nothing it does happens on this computer. */
    private val away: Boolean
        get() =
            server.web != null &&
                URI.create(server.web!!).host !in setOf("localhost", "127.0.0.1", "[::1]")

    override val here: Boolean
        get() = super.here || !away && server.machine.isEmpty()

    override fun script(text: String, task: BbTask?): Output {
        if (!away && (task == null || near(task.path)))
            return run(listOf(shell(), "-s"), text, emptyMap(), task?.path, 180)
        val at =
            if (task == null || task.environment.isEmpty()) machine()
            else listOf("--environment", task.environment)
        return terminal.run(at, text) { machine()[1] }
    }

    private var chosen: String? = null

    /** From another computer bb must be told where to task. */
    override fun machine(): List<String> {
        if (server.machine.isNotEmpty() || !away) return super.machine()
        val id =
            chosen
                ?: machines()
                    .let { all -> all.firstOrNull { it.connected } ?: all.firstOrNull() }
                    ?.id
                ?: throw BbException(
                    tr(
                        "bb has no computer to work on.",
                        "У bb нет ни одного компьютера для работы.",
                    )
                )
        chosen = id
        return listOf("--machine", id)
    }

    override fun put(bytes: ByteArray, folder: String): List<String> {
        val coder = Base64.getEncoder()
        // bb takes files up to 25 MB; a part that is a multiple of three bytes can be joined with
        // the next one
        return bytes.parts(MAX_PART).mapIndexed { i, part ->
            val name = "$folder/up-${System.nanoTime().toString(36)}-$i.b64"
            if (!away) Files.write(Path.of(name), coder.encode(part))
            else
                ask(
                    "file",
                    "write",
                    name,
                    "--stdin",
                    "--create-parents",
                    "--host",
                    machine()[1],
                    input = coder.encodeToString(part),
                    seconds = 600,
                )
            name
        }
    }

    override fun hand(file: Path): String = file.toAbsolutePath().toString()

    override fun call(
        plugin: String,
        method: String,
        input: JsonObject,
        seconds: Int,
    ): JsonElement {
        val file = Files.createTempFile(Product.ID, ".json")
        try {
            Files.writeString(file, input.toString())
            return ask(
                "plugin",
                "rpc",
                "call",
                plugin,
                method,
                "--input-file",
                file.toString(),
                seconds = seconds,
            )
        } finally {
            Files.deleteIfExists(file)
        }
    }

    /** sh of this computer; on Windows the one that comes with git. */
    private fun shell(): String {
        val env = app.environment()
        if (!WINDOWS) return ProgramFinder.find("sh", env, home) ?: "/bin/sh"
        return ProgramFinder.find("git", env, home)
            ?.let { Path.of(it).parent?.parent?.resolve("bin")?.resolve("bash.exe") }
            ?.takeIf { Files.isRegularFile(it) }
            ?.toString()
            ?: throw BbException(
                tr("Git for Windows was not found.", "Не нашёлся Git for Windows.")
            )
    }

    override fun source(task: BbTask): GitSource {
        if (near(task.path)) return GitSource(emptyList(), task.path, task.ref)
        val out = script("git bundle create - ${task.ref} ^${task.base}", task)
        if (!out.ok || out.bytes.isEmpty())
            throw BbException(out.err.trim().ifEmpty { "git bundle: ${out.code}" })
        val file = Files.createTempFile(Product.ID, ".bundle")
        file.toFile().deleteOnExit()
        Files.write(file, out.bytes)
        return GitSource(emptyList(), file.toString(), task.ref)
    }

    override fun close() {
        closed = true
        now?.destroyForcibly()
    }

    private companion object {
        /**
         * bb takes files up to 25 MB; a part that is a multiple of three bytes can be joined with
         * the next one.
         */
        const val MAX_PART = 9_000_000
    }
}

private fun ByteArray.parts(size: Int): List<ByteArray> =
    if (isEmpty()) listOf(this)
    else (indices step size).map { copyOfRange(it, minOf(this.size, it + size)) }
