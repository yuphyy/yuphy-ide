// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.nio.file.Path
import java.util.Base64
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.bb.ShellText
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.git.GitSource

/** bb and git of a server, over [SshConnection]. */
class SshBbClient(app: AppServices, server: BbServer, thisComputer: Set<String>) :
    BbClient(server, thisComputer) {
    private val connection = SshConnection(app, server)

    override val bb: List<String>
        get() = listOf(server.program.trim().replace(Regex("[\\r\\n]+"), " ").ifEmpty { "bb" })

    override fun run(
        words: List<String>,
        input: String?,
        env: Map<String, String>,
        dir: String?,
        seconds: Int,
    ): Output {
        // the first word may be a whole line of the user's own: "docker exec -i bb bb"
        val line =
            env.entries.joinToString("") { "${it.key}=${ShellText.quote(it.value)} " } +
                words.first() +
                words.drop(1).joinToString("") { " " + ShellText.quote(it) }
        val command = if (dir == null) line else "cd ${ShellText.quote(dir)} && $line"
        val end = "EOF_${connection.mark}"
        return connection.run(
            if (input == null) "{ $command ; } </dev/null"
            else
                "{ $command ; } <<'$end'\n${input.replace("\r\n", "\n").replace("\u0000", "")}\n$end",
            seconds,
        )
    }

    override fun script(text: String, task: BbTask?): Output =
        run(listOf("sh", "-s"), text, emptyMap(), task?.path, 180)

    override fun put(bytes: ByteArray, folder: String): List<String> {
        val name = "$folder/up-${System.nanoTime().toString(36)}.b64"
        write("cat >" + ShellText.quote(name), bytes)
        return listOf(name)
    }

    private fun write(command: String, bytes: ByteArray) {
        val out =
            run(
                listOf("sh", "-c", command),
                Base64.getMimeEncoder().encodeToString(bytes),
                emptyMap(),
                null,
                900,
            )
        if (!out.ok) throw BbException(out.err.trim().ifEmpty { "$command: ${out.code}" })
    }

    override fun call(
        plugin: String,
        method: String,
        input: JsonObject,
        seconds: Int,
    ): JsonElement =
        ask(
            "plugin",
            "rpc",
            "call",
            plugin,
            method,
            "--input-file",
            "/dev/stdin",
            input = input.toString(),
            seconds = seconds,
        )

    /** bb runs on the server, so the file must be there first. */
    override fun hand(file: Path): String = throw yuphy.engine.material.SourceRef.denied()

    internal override fun hand(
        source: yuphy.engine.material.SourceRef,
        cancel: yuphy.engine.common.Cancel,
        limit: Long,
    ): String {
        val bytes = source.transferBytes(limit, cancel)
        cancel.check()
        val folder =
            script(PREPARE_FOLDER).let {
                if (it.ok) it.text.trim() else throw BbException(it.err.trim())
            }
        val name = "$folder/" + source.path().fileName
        cancel.check()
        write("base64 -d >" + ShellText.quote(name), bytes)
        return name
    }

    override fun source(task: BbTask): GitSource {
        val ssh =
            "\"" +
                connection.program().replace('\\', '/') +
                "\" " +
                SshConnection.OPTIONS.joinToString(" ")
        return GitSource(
            listOf("-c", "core.sshCommand=$ssh"),
            "ssh://" + server.host.trim() + task.path.replace("%", "%25").replace(" ", "%20"),
            task.ref,
        )
    }

    override fun close() = connection.close()

    private companion object {
        /**
         * Makes a folder for files of the user; folders of two weeks ago are not needed any more.
         */
        const val PREPARE_FOLDER =
            "umask 077; mkdir -p \"\$HOME/.yuphy/files\" && find \"\$HOME/.yuphy/files\" -mindepth 1 -maxdepth 1 -mtime +14 -exec rm -rf {} + && mktemp -d \"\$HOME/.yuphy/files/XXXXXXXX\""
    }
}
