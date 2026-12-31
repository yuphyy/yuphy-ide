// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.port

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.Closeable
import java.nio.file.Path
import yuphy.desktop.common.flag
import yuphy.desktop.common.objects
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbAgent
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbMachine
import yuphy.desktop.domain.bb.BbModel
import yuphy.desktop.domain.bb.BbProject
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.BbUsage
import yuphy.desktop.domain.bb.ConnectionLostException
import yuphy.desktop.domain.git.GitSource

/**
 * Runs commands in the server where bb lives. Slow: only for the background.
 *
 * @param thisComputer ids under which servers of bb know this computer
 */
abstract class BbClient(protected val server: BbServer, private val thisComputer: Set<String>) :
    Closeable {
    /** What a command has given. */
    class Output(val code: Int, val bytes: ByteArray, val err: String) {
        val ok
            get() = code == 0

        val text: String by lazy { String(bytes, Charsets.UTF_8) }
    }

    /** @param words what to run, [input] goes to its standard input */
    protected abstract fun run(
        words: List<String>,
        input: String?,
        env: Map<String, String>,
        dir: String?,
        seconds: Int,
    ): Output

    /** How bb is started: one word or several. */
    protected abstract val bb: List<String>

    /** Runs a script of sh there, in the folder of a task or in the home folder. */
    abstract fun script(text: String, task: BbTask? = null): Output

    /**
     * Puts bytes there and returns the names of the files that hold them, written in base64.
     * [folder] is a private folder there.
     */
    abstract fun put(bytes: ByteArray, folder: String): List<String>

    /**
     * Calls a method of a plugin of bb. The words of the call go in a file, which bb reads where it
     * runs itself.
     */
    protected abstract fun call(
        plugin: String,
        method: String,
        input: JsonObject,
        seconds: Int,
    ): JsonElement

    /**
     * What the providers of bb have left, the same as on its card "Provider usage": for every
     * computer and every pool of accounts. An older bb has no such card, and there the usual
     * command tells about the computer of the server.
     */
    fun usage(fresh: Boolean): BbUsage {
        val all = ask("provider", "list").objects()
        val names = all.associate { it.text("id") to it.text("displayName") }
        val ids =
            all.filter {
                    (it.get("maintenance") as? JsonObject)?.get("usage")?.toString() != "false"
                }
                .map { it.text("id") }
        val card =
            try {
                call(
                    "bb--provider-usage",
                    "getUsage",
                    JsonObject().apply {
                        addProperty("force", fresh)
                        add("machineIds", JsonNull.INSTANCE)
                        add("providerIds", JsonArray().apply { ids.forEach(::add) })
                        addProperty("maxAgeMs", 60_000)
                    },
                    120,
                )
                    as? JsonObject
            } catch (e: ConnectionLostException) {
                throw e
            } catch (e: BbException) {
                null
            }
        if (card?.get("machines") is JsonArray) return BbUsage.card(card)
        return BbUsage.plain(
            ask(
                    *listOfNotNull("settings", "usage", if (fresh) "--refresh" else null)
                        .toTypedArray(),
                    *machine().toTypedArray(),
                    seconds = 120,
                )
                .asJsonObject,
            names,
        )
    }

    /** A file of this computer as an argument for bb, which looks for it where it runs itself. */
    abstract fun hand(file: Path): String

    internal open fun hand(
        source: yuphy.engine.material.SourceRef,
        cancel: yuphy.engine.common.Cancel,
        limit: Long,
    ): String {
        if (source.size() > limit || source.changedOnDisk(cancel))
            throw yuphy.engine.material.SourceRef.changed()
        cancel.check()
        return hand(source.path())
    }

    /** The computer agents work on, as arguments for bb. */
    open fun machine(): List<String> =
        if (server.machine.isEmpty()) emptyList() else listOf("--machine", server.machine)

    /** The agent works right here: it sees the files itself. */
    open val here: Boolean
        get() = server.machine in thisComputer

    /** Where git of this computer can take the work from. */
    abstract fun source(task: BbTask): GitSource

    /** A command of bb. Its answer is one JSON value. */
    fun ask(vararg args: String, input: String? = null, seconds: Int = 60): JsonElement {
        val out = run(bb + args + "--json", input, emptyMap(), null, seconds)
        val json = parsed(out)
        if (out.ok && json != null && (json as? JsonObject)?.get("ok")?.toString() != "false")
            return json
        throw failure(out, json)
    }

    private fun parsed(out: Output): JsonElement? =
        runCatching { JsonParser.parseString(out.text.trim()) }
            .getOrNull()
            ?.takeIf { !it.isJsonNull }

    /** The answer of a command whose exit code means something else. */
    protected fun answer(out: Output): JsonObject =
        (parsed(out) as? JsonObject)?.takeIf { it.get("ok")?.toString() != "false" }
            ?: throw failure(out, parsed(out))

    private fun failure(out: Output, json: JsonElement?): BbException {
        val error = (json as? JsonObject)?.get("error") as? JsonObject
        val said =
            error?.let { it.text("message") }?.ifEmpty { null }
                ?: out.err
                    .lines()
                    .map { it.removePrefix("Error: ").removePrefix("error: ").trim() }
                    .firstOrNull { it.isNotEmpty() }
                ?: out.text.trim().take(400)
        val code = error?.text("code").orEmpty()
        // bb 0.52 wraps a failed server connection in a generic "error".
        if (
            code in setOf("server_unreachable", "http_502", "http_503", "http_504") ||
                (code.isEmpty() || code == "error") &&
                    said.startsWith("Cannot connect to BB server")
        )
            return ConnectionLostException(
                tr(
                    "The bb server is not responding. Check the connection and server status.",
                    "Сервер bb не отвечает. Проверьте подключение и состояние сервера.",
                )
            )
        return BbException(explain(said, out.code), code)
    }

    /**
     * Words of the user go through the standard input: they may be long and hold any characters.
     * Older versions of bb cannot read it, so there they stand in the command.
     */
    fun tell(args: List<String>, option: String, words: String, plain: List<String>): JsonElement =
        try {
            ask(*args.toTypedArray(), option, "-", input = words, seconds = 180)
        } catch (e: BbException) {
            if (e.code != "unknown_option" && "unknown option" !in (e.message ?: "")) throw e
            ask(*args.toTypedArray(), *plain.toTypedArray(), words, seconds = 180)
        }

    private fun entries(kind: String): List<JsonObject> {
        val answer = ask(kind, "list")
        if (answer !is JsonArray || answer.any { it !is JsonObject })
            throw BbException(
                tr(
                    "bb returned an unexpected list. Check the versions of the bb command and server.",
                    "bb вернул список в неизвестном формате. Сверьте версии команды и сервера bb.",
                )
            )
        return answer.objects()
    }

    fun projects(): List<BbProject> =
        entries("project").map { o ->
            val at =
                o.get("sources")?.objects()?.let { all ->
                    all.firstOrNull { it.flag("isDefault") } ?: all.firstOrNull()
                }
            BbProject(
                o.text("id"),
                o.text("name"),
                o.text("gitRemoteUrl"),
                at?.let { it.text("path") } ?: "",
                at?.let { it.text("hostId") } ?: "",
            )
        }

    /** The one the server stands on comes first. */
    fun machines(): List<BbMachine> =
        entries("machine")
            .map {
                BbMachine(
                    it.text("id"),
                    it.text("name"),
                    it.text("status") == "connected",
                    it.text("machineProviderId").isEmpty(),
                    it.text("id") in thisComputer,
                )
            }
            .sortedBy { !it.server }

    fun agents(): List<Pair<String, String>> =
        entries("provider")
            .filter {
                it.get("available")?.takeIf { value -> value.isJsonPrimitive }?.asBoolean != false
            }
            .map { it.text("id") to it.text("displayName") }

    fun models(agent: String): List<Pair<String, String>> = catalog(agent).map { it.id to it.name }

    /** Models of one agent. An agent that is not installed there has none. */
    fun catalog(agent: String): List<BbModel> =
        ask("provider", "models", agent, *machine().toTypedArray(), seconds = 90)
            .objects()
            .map { o ->
                BbModel(
                    o.text("model").ifEmpty { o.text("id") },
                    o.text("displayName"),
                    o.getAsJsonArray("supportedReasoningEfforts")
                        ?.objects()
                        ?.map { it.text("reasoningEffort") }
                        ?.filter { it.isNotEmpty() } ?: emptyList(),
                    o.text("defaultReasoningEffort"),
                    o.get("isDefault")?.asBoolean == true,
                )
            }
            .filter { it.id.isNotEmpty() }

    /** Everything that can answer on this server. */
    fun catalog(): List<BbAgent> =
        agents().map { (id, name) ->
            BbAgent(
                id,
                name.ifEmpty { id },
                try {
                    catalog(id)
                } catch (e: ConnectionLostException) {
                    throw e
                } catch (e: BbException) {
                    emptyList()
                },
            )
        }

    fun version(seconds: Int = 60): String =
        run(bb + "--version", null, emptyMap(), null, seconds).let {
            if (it.ok) it.text.trim().lines().last()
            else throw BbException(explain(it.err.trim().ifEmpty { it.text.trim() }, it.code))
        }

    private fun explain(said: String, code: Int): String =
        when {
            code == 127 || "command not found" in said || said.isEmpty() && code == 126 ->
                if (server.ssh)
                    tr(
                        "There is no command “bb” on the server for this user. Say in the settings how it is started there, for example /home/dev/.npm-global/bin/bb.",
                        "На сервере у этого пользователя нет команды bb. Укажите в настройках, как она запускается, например /home/dev/.npm-global/bin/bb.",
                    )
                else noBb()
            "Unauthorized" in said && server.gate != null ->
                if (server.ssh) said
                else
                    tr(
                        "${server.gate!!.substringAfter("://")} does not let this program in yet: sign in with a code, Settings → bb servers → Sign in.",
                        "${server.gate!!.substringAfter("://")} пока не пускает программу: войдите по коду, «Настройки → Серверы bb → Вход».",
                    )
            "Unauthorized" in said ->
                tr(
                    "The server asks to sign in with a code: Settings → bb servers → Sign in.",
                    "Сервер просит войти по коду: «Настройки → Серверы bb → Вход».",
                )
            "server_unreachable" in said ->
                tr(
                    "The command “bb” works, but the bb server does not answer. Is it running?",
                    "Команда bb работает, но сам сервер bb не отвечает. Он запущен?",
                )
            else -> said.replace(Regex("(^|: )HTTP \\d{3}: "), "$1")
        }

    companion object {
        fun noBb(): String =
            tr(
                "There is no command “bb” on this computer. Install it: npm install -g bb-app, or choose the connection over SSH.",
                "На этом компьютере нет команды bb. Поставьте её: npm install -g bb-app, или выберите подключение по SSH.",
            )
    }
}
