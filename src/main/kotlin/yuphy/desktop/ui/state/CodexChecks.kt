// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Connection

/** Session-only facts. No credentials, CLI output or chat text. */
internal class CodexChecks {
    private data class Query(
        val id: String,
        val base: String,
        val model: String,
        val effort: String,
    )

    private data class Fact(
        val ok: Boolean?,
        val time: String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")),
    )

    private val probes = mutableStateMapOf<Query, Fact>()
    private var login by mutableStateOf<Fact?>(null)
    private var catalog by mutableStateOf<Fact?>(null)

    fun signedIn(ok: Boolean) {
        login = Fact(ok)
    }

    fun listed(ok: Boolean?) {
        catalog = Fact(ok)
    }

    fun checked(c: Connection, ok: Boolean?) {
        probes[Query(c.id, c.baseUrl, c.model, c.effort)] = Fact(ok)
    }

    private fun status(f: Fact?) =
        when (f?.ok) {
            true -> tr("confirmed", "подтверждено")
            false -> tr("failed", "ошибка")
            null ->
                if (f == null) tr("not checked", "нет проверки") else tr("stopped", "остановлено")
        } + (f?.let { " · " + it.time } ?: "")

    fun discovery() =
        tr("CLI sign-in", "Вход CLI") +
            " · " +
            status(login) +
            "    " +
            tr("Catalog", "Каталог") +
            " · " +
            status(catalog)

    fun response(c: Connection) =
        tr("Last check", "Последняя проверка") +
            " · " +
            c.model +
            " · " +
            status(probes[Query(c.id, c.baseUrl, c.model, c.effort)])
}
