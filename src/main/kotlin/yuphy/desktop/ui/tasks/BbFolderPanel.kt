// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.swing.Timer
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.project.BbBinding
import yuphy.desktop.application.project.BbWorkspace
import yuphy.desktop.application.project.ChangedBinding
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy

/** Opening the panel is passive. A previously recorded identity is never a green status. */
@Composable
internal fun BbFolderPanel(app: App, job: WorkTask) {
    val servers = app.settings.bb
    if (servers.isEmpty()) {
        Label(
            tr(
                "bb · Add a server in Settings to check this folder.",
                "bb · Для проверки папки добавьте сервер в настройках.",
            ),
            color = c.mute,
        )
        return
    }
    var selected by remember(job, servers) { mutableStateOf(servers.singleOrNull()) }
    var distro by remember(job, selected) { mutableStateOf("") }
    val panel = remember(job, selected, distro) { FolderCheck(app) }
    DisposableEffect(panel) { onDispose { panel.stop() } }
    Card(c.line) {
        WrapRow {
            Label(tr("bb workspace", "Рабочая папка bb"))
            Label(
                panel.status,
                color =
                    when {
                        panel.confirmed != null -> c.ok
                        panel.problem != null -> c.warn
                        else -> c.mute
                    },
            )
        }
        Dropdown(
            selected?.let { it.workspaceLabel() } ?: tr("Select a server", "Выбрать сервер"),
            {
                servers.map { server ->
                    Choice(
                        server.workspaceLabel(),
                        Secrecy.mask(
                            listOf(server.machine, server.id)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                        ),
                        chosen = server == selected,
                    ) {
                        selected = server
                    }
                }
            },
            framed = true,
        )
        val server = selected
        if (server != null) {
            if (server.machine.isNotBlank())
                Label(
                    tr("Machine ID", "ID компьютера") + " · " + Secrecy.mask(server.machine),
                    color = c.mute,
                )
            if (!server.mirror || server.machine.isBlank() || !server.ready)
                Label(
                    tr(
                        "In bb settings select a machine and the open project folder.",
                        "В настройках bb выберите компьютер и режим «С тем, что открыто здесь».",
                    ),
                    color = c.warn,
                )
            else {
                if (WINDOWS)
                    Field(
                        distro,
                        { distro = it },
                        Modifier.fillMaxWidth(),
                        tr(
                            "WSL2 distribution · leave blank for Windows",
                            "Дистрибутив WSL2 · для Windows оставьте пустым",
                        ),
                    )
                Label(
                    tr(
                        "Checking the folder sends no files or prompts. Starting an agent needs separate confirmation.",
                        "Проверка папки не отправляет файлы и запросы. Запуск агента нужно подтвердить отдельно.",
                    ),
                    color = c.mute,
                )
                panel.problem?.let { Label(it, color = c.warn) }
                (panel.confirmed ?: panel.proposed)?.let { link ->
                    Label(
                        Secrecy.mask(
                            tr(
                                "Server ${link.server} · Project ${link.project} · Environment ${link.environment}",
                                "Сервер ${link.server} · Проект ${link.project} · Окружение ${link.environment}",
                            )
                        ),
                        color = c.mute,
                    )
                    Label(Secrecy.mask(link.folder) + " · " + link.head.take(12), color = c.mute)
                    val moment =
                        DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss", Locale.ROOT)
                            .withZone(ZoneId.systemDefault())
                            .format(Instant.parse(link.checked))
                    Label("CLI ${link.cli} · bb ${link.version} · $moment", color = c.mute)
                }
                if (panel.running)
                    Action(tr("Cancel check", "Отменить проверку"), small = true) { panel.stop() }
                else
                    Action(
                        if (panel.proposed == null) tr("Check folder", "Проверить папку")
                        else tr("Recheck and replace link", "Проверить и сменить привязку"),
                        small = true,
                        enabled = !app.tasks.busy,
                    ) {
                        panel.start(job, server, distro.trim())
                    }
                BbExecutionPanel(app, job, server, panel.confirmed)
            }
        }
    }
}

internal fun BbServer.workspaceLabel() =
    Secrecy.mask(listOf(title, machineName, pick).filter { it.isNotBlank() }.joinToString(" · "))

private class FolderCheck(private val app: App) {
    private var token by mutableStateOf<Cancel?>(null)
    val running
        get() = token != null

    var confirmed by mutableStateOf<BbBinding?>(null)
    var proposed by mutableStateOf<BbBinding?>(null)
    var problem by mutableStateOf<String?>(null)
    private val expiry =
        Timer(60000) {
                confirmed = null
                proposed = null
            }
            .apply { isRepeats = false }
    val status
        get() =
            when {
                running -> tr("Checking…", "Проверяю…")
                confirmed != null -> tr("Verified at last check", "Подтверждено при проверке")
                problem != null && proposed == null -> tr("Unavailable", "Недоступно")
                else -> tr("Check required", "Требует проверки")
            }

    fun stop() {
        expiry.stop()
        val active = token
        token = null
        confirmed = null
        proposed = null
        if (active != null) app.background { active.cancel() }
    }

    fun start(job: WorkTask, server: BbServer, distro: String) {
        if (running) return
        val replace = proposed
        stop()
        problem = null
        val current = Cancel()
        token = current
        app.background {
            val result = runCatching {
                BbWorkspace(app.services).verify(job, server, distro, current, replace)
            }
            app.ui {
                if (token !== current) return@ui
                token = null
                val failure = result.exceptionOrNull()
                when {
                    current.isCancelled ->
                        problem =
                            tr(
                                "Check timed out. Try again.",
                                "Время проверки истекло. Повторите попытку.",
                            )
                    failure == null -> confirmed = result.getOrNull()
                    failure is ChangedBinding -> {
                        proposed = failure.candidate
                        problem = failure.message
                    }
                    failure is IllegalStateException &&
                        failure.message?.contains("Check failed") == false ->
                        problem = Secrecy.mask(failure.message.orEmpty()).take(280)
                    else ->
                        problem =
                            tr(
                                "Check the bb connection, CLI version and Git folder.",
                                "Проверьте подключение bb, версию команды и папку Git.",
                            )
                }
                expiry.restart()
            }
        }
    }
}
