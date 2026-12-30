// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.nio.file.Path
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c
import yuphy.engine.api.CapabilityPolicy
import yuphy.engine.api.ProjectInfo
import yuphy.engine.common.Cancel
import yuphy.engine.mcp.McpConfig
import yuphy.engine.mcp.McpServers

private const val MCP_SAMPLE =
    """{
  "mcpServers": {
    "context7": {
      "url": "https://mcp.context7.com/mcp"
    },
    "files": {
      "command": "npx",
      "args": ["-y", "@modelcontextprotocol/server-filesystem", "."]
    }
  }
}"""

@Composable
internal fun McpPage(app: App, text: String?, change: (String) -> Unit) {
    app.live()
    val workspace = app.workspace
    val policy =
        workspace?.let { CapabilityPolicy.current(app.services, it.project) }
            ?: CapabilityPolicy.CHAT
    val allowed = policy.manualServers()
    var verdict by remember(workspace, text) { mutableStateOf<Verdict?>(null) }
    val stop = remember(workspace, text, allowed) { Cancel() }
    DisposableEffect(stop) { onDispose { stop.cancel() } }
    var busy by remember(stop) { mutableStateOf(false) }
    Label(
        tr(
            "Servers that give the agent more tools. The same JSON as in other programs; \${NAME} takes a variable of your system. It is kept in the protected storage, because it may hold tokens.",
            "Серверы, которые дают агенту новые инструменты. Тот же JSON, что в других программах; \${ИМЯ} берёт переменную системы. Хранится в защищённом хранилище, потому что в нём бывают токены.",
        ),
        color = c.mute,
    )
    Label(
        if (!allowed) policy.reason()
        else
            tr(
                "Checking starts local programs or contacts remote servers. Only check servers you trust.",
                "При проверке IDE запускает программы или обращается к удалённым серверам. Проверяйте только те серверы, которым доверяете.",
            ),
        color = if (allowed) c.mute else c.warn,
    )
    Field(
        text ?: "",
        change,
        Modifier.fillMaxWidth(),
        if (text == null) tr("reading…", "читаю…") else MCP_SAMPLE,
        lines = 11,
        code = true,
    )
    var selected by remember(workspace, text) { mutableStateOf<String?>(null) }
    val names =
        remember(allowed, text) {
            if (!allowed || text.isNullOrBlank()) emptyList()
            else runCatching { McpConfig.names(text) }.getOrDefault(emptyList())
        }
    if (names.size > 1 && !busy) {
        val all = tr("All configured servers", "Все настроенные серверы")
        Dropdown(
            selected ?: all,
            {
                (listOf(null) + names).map { name ->
                    Choice(name ?: all, chosen = name == selected) {
                        selected = name
                        verdict = null
                    }
                }
            },
            framed = true,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Action(
            if (selected == null) tr("Check the servers", "Проверить серверы")
            else tr("Check selected server", "Проверить выбранный сервер"),
            Look.SOFT,
            enabled = allowed && !busy && !text.isNullOrBlank(),
        ) {
            val target = selected
            busy = true
            verdict = Verdict(tr("Connecting…", "Подключаюсь…"), null)
            val project =
                workspace?.project
                    ?: ProjectInfo("settings", "MCP", Path.of(System.getProperty("user.home")))
            app.background {
                val v =
                    try {
                        val all = McpServers.check(app.services, text, project, stop, target)
                        Verdict(
                            all.joinToString("\n") { x ->
                                x.name() +
                                    ": " +
                                    if (!x.enabled()) tr("turned off", "выключен")
                                    else
                                        x.error()
                                            ?: (count(
                                                x.tools().size,
                                                "tool",
                                                "tools",
                                                "инструмент",
                                                "инструмента",
                                                "инструментов",
                                            ) +
                                                if (x.tools().isEmpty()) ""
                                                else ": " + x.tools().take(12).joinToString())
                            },
                            all.none { it.enabled() && it.error() != null },
                        )
                    } catch (e: Cancel.Cancelled) {
                        return@background
                    } catch (e: IllegalArgumentException) {
                        Verdict(e.message ?: "", false)
                    }
                app.ui {
                    if (stop.isCancelled) return@ui
                    verdict = v
                    busy = false
                }
            }
        }
        if (text != null && text.isBlank())
            Action(tr("Insert an example", "Вставить пример")) { change(MCP_SAMPLE) }
    }
    Said(verdict)
}
