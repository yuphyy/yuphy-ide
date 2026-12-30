// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.PageChoice
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono
import yuphy.engine.common.Secrecy
import yuphy.engine.mcp.TaskMcp
import yuphy.engine.mcp.TaskMcp.Method

@Composable
internal fun TaskPageWindow(app: App, w: Workspace) {
    app.live()
    val panel = w.taskPages
    if (!panel.shown) return
    var path by remember { mutableStateOf((w.editor.current as? Tab.OpenFile)?.name.orEmpty()) }
    var page by remember { mutableStateOf("1") }
    var method by remember { mutableStateOf(Method.READ) }
    val preview = panel.preview
    val result = panel.result
    Overlay(panel::close) {
        Sheet(Modifier.padding(22.dp).width(650.dp).silentClick()) {
            PanelHead(tr("Local MCP", "Локальный MCP")) {
                Action(tr("Close", "Закрыть"), small = true) { panel.close() }
            }
            Divider()
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Label(Secrecy.mask(w.displayName), weight = FontWeight.SemiBold, lines = 2)
                Note(
                    tr(
                        "Latest commit of this task only. Uncommitted edits are excluded. Configured servers are off because they could reach outside the task.",
                        "Только последний коммит задачи, без незакоммиченных правок. Настроенные серверы отключены, поскольку могут выйти за пределы задачи.",
                    )
                )
                if (panel.busy) {
                    Label(
                        tr("Checking the task and page…", "Проверяю задачу и страницу…"),
                        color = c.accent,
                    )
                    Action(tr("Cancel", "Отменить")) { panel.clear() }
                } else if (preview != null) {
                    Label(preview.branch + " · " + preview.head.take(12), style = mono(c.mute))
                    Label(
                        preview.choice.path +
                            " · " +
                            tr("lines ", "строки ") +
                            preview.first +
                            "–" +
                            preview.last +
                            " · " +
                            preview.size +
                            tr(" bytes", " байт")
                    )
                    Note(
                        TaskMcp.SERVER + " / " + preview.choice.method.id + " · v" + TaskMcp.VERSION
                    )
                    Label(
                        tr(
                            "Read once on this computer. The page stays out of chat, models and external servers.",
                            "Разовое чтение на этом компьютере. Страница не попадёт в чат, модель или на внешний сервер.",
                        ),
                        color = c.accent,
                    )
                    WrapRow {
                        Action(
                            if (method == Method.READ) tr("Show page", "Показать страницу")
                            else tr("Count characters", "Посчитать символы"),
                            Look.MAIN,
                        ) {
                            panel.confirm(preview)
                        }
                        Action(tr("Back", "Назад")) { panel.clear() }
                    }
                } else if (result != null) {
                    Label(
                        path +
                            " · " +
                            tr("lines ", "строки ") +
                            result.first() +
                            "–" +
                            result.last()
                    )
                    Note(
                        tr("Local only · characters ", "Только на этом компьютере · символов ") +
                            result.characters() +
                            " · Git " +
                            result.blob().take(12),
                        color = c.accent,
                    )
                    if (result.method() == Method.READ)
                        SelectionContainer { Label(result.text(), style = mono(c.ink)) }
                    Action(tr("Choose another page", "Выбрать другую страницу"), Look.SOFT) {
                        panel.clear()
                    }
                    Note(tr("Call ", "Вызов ") + result.id())
                } else {
                    WrapRow {
                        Method.values().forEach { item ->
                            Action(
                                if (item == Method.READ) tr("Page text", "Текст страницы")
                                else tr("Character count", "Число символов"),
                                if (method == item) Look.SOFT else Look.QUIET,
                                small = true,
                            ) {
                                panel.clear()
                                method = item
                            }
                        }
                    }
                    Label(tr("File in the task", "Файл в задаче"))
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(focus) { focus.requestFocus() }
                    Field(
                        path,
                        {
                            panel.clear()
                            path = it
                        },
                        Modifier.fillMaxWidth().focusRequester(focus),
                        "src/Main.kt",
                        code = true,
                    )
                    Note(
                        tr(
                            "UTF-8 · TXT, MD, KT, JAVA · up to 256 KiB. Each page covers 40 lines, up to 8,000 characters.",
                            "UTF-8 · TXT, MD, KT, JAVA · до 256 КиБ. Страница включает до 40 строк и 8 000 символов.",
                        )
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Label(tr("Page", "Страница"))
                        Field(
                            page,
                            {
                                panel.clear()
                                page = it
                            },
                            Modifier.width(86.dp),
                        )
                        Action(
                            tr("Check locally", "Проверить локально"),
                            Look.MAIN,
                            enabled = path.isNotBlank() && (page.toIntOrNull() ?: 0) in 1..10000,
                        ) {
                            panel.prepare(PageChoice(path, page.toInt(), method))
                        }
                    }
                    panel.problem?.let { Label(it, color = c.bad) }
                }
            }
        }
    }
}
