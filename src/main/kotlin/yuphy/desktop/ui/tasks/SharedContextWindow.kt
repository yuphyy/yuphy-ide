// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.chat.SharedSnapshot
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono
import yuphy.engine.common.Secrecy

@Composable
internal fun SharedContextWindow(app: App, w: Workspace) {
    app.live()
    val panel = app.sharing
    val enabled = panel.enabled
    val preview = panel.preview
    val snapshot = preview?.snapshot
    Overlay(panel::close) {
        Sheet(Modifier.padding(horizontal = 20.dp, vertical = 38.dp).width(740.dp).silentClick()) {
            PanelHead(tr("Shared context", "Общий контекст")) {
                Action(tr("Close", "Закрыть"), small = true) { panel.close() }
            }
            Divider()
            Column(
                Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WrapRow {
                    Label(
                        when (enabled) {
                            true -> tr("On for this project", "Включён для проекта")
                            false -> tr("Off for this project", "Выключен для проекта")
                            null -> tr("Project settings", "Настройки проекта")
                        },
                        weight = FontWeight.SemiBold,
                        color = if (enabled == true) c.accent else c.ink,
                    )
                    if (enabled != null)
                        Action(
                            if (enabled) tr("Disable", "Выключить") else tr("Enable", "Включить"),
                            if (enabled) Look.QUIET else Look.SOFT,
                            small = true,
                            enabled = !panel.busy,
                        ) {
                            panel.preference(!enabled)
                        }
                }
                Label(
                    tr(
                        "Preview up to six other tasks locally. You choose whether to share the snapshot with the lead model for one request. Ordinary sends and the queue leave it out.",
                        "Посмотрите сводку по соседним задачам на этом компьютере. После проверки её можно отправить основной модели с одним запросом. При обычной отправке и в очереди снимка нет.",
                    )
                )
                Note(
                    tr(
                        "Local Git and task status only. No chat text, file contents or command output. Check names, goals and paths for private information.",
                        "Источник — локальный Git и состояние задач. Тексты чатов, содержимое файлов и вывод команд не включаются. Проверьте названия, цели и пути на наличие личных данных.",
                    )
                )
                panel.problem?.let { Label(it, color = c.bad) }
                if (panel.busy)
                    Label(
                        tr("Checking local data…", "Проверяю локальные данные…"),
                        color = c.accent,
                    )
                if (enabled == true) {
                    if (snapshot != null) SnapshotData(snapshot)
                    val connection = w.selection.connection
                    val explanation =
                        when {
                            snapshot?.count == 0 ->
                                tr("No other available tasks.", "Нет других доступных задач.")
                            w.answers.busy ->
                                tr("Wait for the current answer.", "Дождитесь текущего ответа.")
                            !w.selection.configured ->
                                tr(
                                    "Connect a model before sending.",
                                    "Подключите модель перед отправкой.",
                                )
                            w.draft.files.isNotEmpty() ->
                                tr(
                                    "Remove attachments to send a snapshot.",
                                    "Уберите вложения для отправки снимка.",
                                )
                            w.draft.text.isBlank() ->
                                tr(
                                    "Write a draft in the task chat first.",
                                    "Сначала напишите запрос в чате задачи.",
                                )
                            else ->
                                tr("Recipient", "Получатель") +
                                    "  ·  " +
                                    Secrecy.mask(
                                        listOf(
                                                connection.name.trim(),
                                                connection.host,
                                                w.selection.modelId,
                                            )
                                            .filter { it.isNotBlank() }
                                            .distinct()
                                            .joinToString("  ·  ")
                                    )
                        }
                    Note(explanation, color = c.ink)
                    WrapRow {
                        Action(
                            if (snapshot == null) tr("Preview", "Предпросмотр")
                            else tr("Refresh", "Обновить"),
                            enabled = !panel.busy,
                        ) {
                            panel.refresh()
                        }
                        if (preview != null)
                            Action(
                                tr(
                                    "Send draft and snapshot once",
                                    "Отправить запрос и снимок один раз",
                                ),
                                Look.MAIN,
                                enabled =
                                    !w.answers.busy &&
                                        w.chat?.let {
                                            preview.matches(w.scope, it, w.selection, w.draft)
                                        } == true,
                            ) {
                                panel.send()
                            }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.SnapshotData(snapshot: SharedSnapshot) {
    val scroll = key(snapshot) { rememberScrollState() }
    Box(Modifier.fillMaxWidth().weight(1f, fill = false)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(scroll).padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for ((title, result) in snapshot.overview) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Label(title, Modifier.weight(1f), weight = FontWeight.SemiBold, lines = 1)
                    Label(result, color = c.accent)
                }
            }
            Note(
                tr("Exact snapshot", "Точный снимок") +
                    "  ·  " +
                    snapshot.count +
                    " / 6  ·  " +
                    snapshot.json.length +
                    " / 6000"
            )
            SelectionContainer(
                Modifier.fillMaxWidth().background(c.soft, round(8)).padding(12.dp)
            ) {
                Label(snapshot.json, style = mono(c.ink))
            }
        }
        Scroller(scroll)
    }
}
