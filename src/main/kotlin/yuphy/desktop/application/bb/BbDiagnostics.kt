// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonObject
import java.io.IOException
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.MAC
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbMachine
import yuphy.desktop.domain.bb.BbProject
import yuphy.desktop.domain.bb.BbServer
import yuphy.engine.common.Product
import yuphy.engine.common.Secrecy

internal class ServerOptions(
    val projects: List<BbProject>,
    val agents: List<Pair<String, String>>,
    val machines: List<BbMachine>,
)

/** One connection check. Only fixed labels and validated versions can enter the report. */
internal class BbDiagnostics(server: BbServer) {
    private enum class Stage {
        CONNECT,
        CLI,
        PROJECTS,
        AGENTS,
        DONE,
    }

    private enum class Comparison {
        UNKNOWN,
        MATCH,
        DIFFERENT,
    }

    private val transport =
        when {
            server.ssh -> "SSH"
            server.web != null -> "URL"
            else -> "local"
        }
    private var stage = Stage.CONNECT
    private var machines: Boolean? = null
    private var cli: String? = null
    private var remote: String? = null

    fun check(client: BbClient): ServerOptions {
        stage = Stage.CLI
        cli = version(client.version())
        stage = Stage.PROJECTS
        val projects = client.projects()
        stage = Stage.AGENTS
        val agents = client.agents()
        val computers =
            try {
                client.machines().also { machines = true }
            } catch (e: IOException) {
                // The machine list is optional on old servers.
                machines = false
                emptyList()
            }
        // --version is the CLI. Only the installed version in the status belongs to the server.
        remote =
            try {
                val status = client.ask("updates", "status", seconds = 12) as? JsonObject
                version((status?.get("app") as? JsonObject)?.text("currentVersion"))
            } catch (e: IOException) {
                // An unavailable update service must not block an otherwise working connection.
                null
            }
        stage = Stage.DONE
        return ServerOptions(projects, agents, computers)
    }

    private fun version(raw: String?): String? =
        raw?.trim()?.removePrefix("v")?.takeIf { VERSION.matches(it) }

    private val comparison: Comparison
        get() =
            when {
                cli == null || remote == null -> Comparison.UNKNOWN
                cli == remote -> Comparison.MATCH
                else -> Comparison.DIFFERENT
            }

    val mismatch: Boolean
        get() = comparison == Comparison.DIFFERENT

    fun summary(): String {
        val unknown = tr("unknown", "неизвестна")
        val versions =
            tr(
                "bb CLI ${cli ?: unknown}, server ${remote ?: unknown}.",
                "Версия команды bb — ${cli ?: unknown}, версия сервера — ${remote ?: unknown}.",
            )
        return versions +
            " " +
            when (comparison) {
                Comparison.MATCH -> tr("Versions match.", "Версии совпадают.")
                Comparison.DIFFERENT ->
                    tr(
                        "Versions differ. If tasks fail, use the same bb version on both sides.",
                        "Версии различаются. При сбоях используйте одну версию bb на компьютере и сервере.",
                    )
                Comparison.UNKNOWN ->
                    tr("Could not compare versions.", "Сравнить версии не удалось.")
            }
    }

    fun report(ide: String): String {
        val platform =
            when {
                WINDOWS -> "Windows"
                MAC -> "macOS"
                else -> "Linux"
            }
        val result =
            when (stage) {
                Stage.CONNECT -> tr("Connection failed", "Сбой подключения")
                Stage.CLI -> tr("Could not start bb", "Не удалось запустить bb")
                Stage.PROJECTS -> tr("Project list failed", "Не удалось получить проекты")
                Stage.AGENTS -> tr("Agent list failed", "Не удалось получить агентов")
                Stage.DONE -> tr("Connection OK", "Подключение работает")
            }
        val computers =
            when (machines) {
                true -> tr("Machine list OK", "Список компьютеров получен")
                false -> tr("Machine list unavailable", "Список компьютеров недоступен")
                null -> tr("Machine list unchecked", "Список компьютеров не проверен")
            }
        return listOf(
                "${Product.NAME} ${version(ide) ?: "?"} ($platform)",
                "bb $transport",
                summary(),
                result,
                computers,
            )
            .joinToString("\n")
    }

    private companion object {
        val VERSION = Regex("""[0-9]{1,5}\.[0-9]{1,5}\.[0-9]{1,5}""")
    }
}

/** Keep the original error for protocol negotiation until it reaches a person. */
internal fun bbProblem(message: String): String {
    val detail = message.trim()
    if (
        detail.startsWith("{") ||
            detail.startsWith("[") ||
            "Cannot read properties of undefined" in detail ||
            "Invalid input: expected" in detail
    )
        return tr(
            "The bb response could not be read. Check the connection in Settings → bb servers and compare the versions. If the task already started, open it in bb before retrying.",
            "Не удалось прочитать ответ bb. Проверьте подключение и версии в «Настройки → Серверы bb». Если задача уже запущена, перед повтором откройте её в bb.",
        )
    return Secrecy.mask(detail)
}
