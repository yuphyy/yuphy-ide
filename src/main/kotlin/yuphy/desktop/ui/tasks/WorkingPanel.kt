// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.EditDesk
import yuphy.desktop.ui.state.SpecEditor
import yuphy.desktop.ui.theme.c

private fun String.items() = if (isBlank()) emptyList() else split(',').map { it.trim() }

@Composable
internal fun WorkingPanel(editor: SpecEditor, request: CodeRequest, desk: EditDesk) {
    if (request.version.task.environment != "local") return
    var open by remember { mutableStateOf(false) }
    var command by remember { mutableStateOf("") }
    var names by remember { mutableStateOf("") }
    var outputs by remember { mutableStateOf("") }
    var seconds by remember { mutableStateOf("120") }
    var baseline by remember { mutableStateOf(false) }
    var preview by remember(desk.repairing) { mutableStateOf<WorkingCheck?>(null) }
    var message by remember { mutableStateOf("") }
    val history = editor.workingHistory
    val input = Procedure(command, names.items(), outputs.items(), seconds.toIntOrNull() ?: 0)
    SideEffect { desk.input = input }
    val task = request.version.task
    val pilot = desk.repairing
    if (pilot && desk.summary?.phase != RepairPhase.CHECK) return
    val drafts =
        editor.board.live(task)?.editor?.tabs?.filterIsInstance<Tab.OpenFile>()?.any {
            it.draft?.dirty == true || it.draft?.saving == true
        } == true
    val ready = !drafts && !editor.busy && !editor.board.busy && !desk.busy && !editor.modified
    if (!pilot)
        Action(
            tr("Check before commit", "Проверить до коммита") + if (open) "  ▴" else "  ▾",
            Look.SOFT,
            enabled = !desk.busy,
        ) {
            open = !open
            preview = null
        }
    var index by remember(history.firstOrNull()) { mutableIntStateOf(0) }
    var advanced by remember { mutableStateOf(false) }
    if ((!open && !pilot) || desk.busy) return
    if (pilot && preview == null) {
        val initial = desk.summary?.changes == 0
        Label(
            if (initial) tr("First, reproduce the failure", "Сначала воспроизведите ошибку")
            else tr("Check the saved edit", "Проверьте записанную правку")
        )
        Note(input.command + " · " + names)
        Action(tr("Preview command", "Проверить команду"), Look.MAIN, enabled = ready) {
            desk.previewCheck(input, initial) { preview = it }
        }
        if (!ready) Note(finishFirst, color = c.warn)
        return
    }
    val review = preview
    if (review != null) {
        Card(c.line) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AgentBadge(task.title, Suit.PILOT.classic, Pose.WATCH, true)
                Column(Modifier.weight(1f)) {
                    Label(
                        if (review.baseline) tr("Baseline run", "Исходный прогон")
                        else tr("Working files", "Рабочие файлы"),
                        color = c.accent,
                    )
                    Note(
                        request.criterion +
                            " · " +
                            task.branch +
                            " · " +
                            review.version.head.take(9) +
                            " · " +
                            review.version.inputs.take(10)
                    )
                }
            }
            SelectionContainer {
                Column {
                    Label(review.command)
                    Note(task.dir.toString())
                }
            }
            Note(
                review.version.shell +
                    " · " +
                    tr("Limited environment", "Ограниченное окружение") +
                    " · " +
                    seconds +
                    tr(" s", " с")
            )
            Label(tr("Tests", "Тесты") + " · " + names)
            Note(tr("Allowed outputs", "Допустимые файлы вывода") + " · " + outputs.ifBlank { "—" })
            Note(
                tr(
                    "Run only trusted code. The process runs as you, can use the network and write outside this folder. The worktree is not a sandbox.",
                    "Запускайте только доверенный код. Процесс с вашими правами может выйти в сеть и писать за пределами папки. Worktree не изолирует процесс.",
                ),
                color = c.warn,
            )
            WrapRow {
                Action(
                    tr("Allow this run once", "Разрешить один запуск"),
                    Look.MAIN,
                    enabled = ready,
                ) {
                    preview = null
                    desk.runCheck(review) {
                        history.add(0, it)
                        if (history.size > 20) history.removeAt(history.lastIndex)
                        baseline = false
                        editor.board.live(task)?.filesChanged()
                    }
                }
                Action(tr("Decline", "Отказаться")) {
                    preview = null
                    if (pilot) desk.stop()
                }
            }
        }
        return
    }
    Note(
        tr(
            "Local run on saved files only. It does not approve a criterion or integration. Check manually if the runner is unavailable.",
            "Локальная проверка сохранённых файлов. Приёмка ТЗ и интеграции остаётся отдельной. Если запуск недоступен, проверьте вручную.",
        )
    )
    if (drafts)
        Note(
            tr("Save open files before running.", "Сохраните открытые файлы перед запуском."),
            color = c.warn,
        )
    else if (!ready) Note(finishFirst, color = c.warn)
    Label(tr("Your command", "Ваша команда"))
    Field(
        command,
        {
            command = it
            message = ""
        },
        Modifier.fillMaxWidth(),
        hint = "java Checks.java {run}",
        code = true,
    )
    Label(tr("Test IDs, separated by commas", "ID тестов через запятую"))
    Field(
        names,
        {
            names = it
            message = ""
        },
        Modifier.fillMaxWidth(),
        hint = "PageSize, Limit",
        code = true,
    )
    Note(
        tr(
            "For test confirmation pass {run} to a trusted runner. It must print one line per test. Without it only the exit code is known.",
            "Для подтверждения передайте {run} доверенному скрипту. Нужна строка для каждого теста. Без неё известен только код выхода.",
        ) + "\nYUPHY_TEST <UUID> <ID> PASS | FAIL | SKIP"
    )
    WrapRow {
        Tick(baseline, tr("Baseline before editing", "Исходный прогон до правки")) {
            baseline = it
            message = ""
        }
        Action(tr("Time and outputs", "Время и файлы вывода"), small = true) {
            advanced = !advanced
        }
    }
    if (advanced) {
        WrapRow {
            Label(tr("Timeout in seconds (1–120)", "Таймаут в секундах (1–120)"))
            Field(
                seconds,
                {
                    seconds = it
                    message = ""
                },
                Modifier.width(88.dp),
            )
        }
        Note(
            tr(
                "Exact ignored files under build, target or out, separated by commas (.class, .xml, .txt, .log)",
                "Игнорируемые Git файлы в build, target или out через запятую (.class, .xml, .txt, .log)",
            )
        )
        Field(
            outputs,
            {
                outputs = it
                message = ""
            },
            Modifier.fillMaxWidth(),
            hint = "build/report.xml",
            code = true,
        )
    }
    if (!input.valid && command.isNotBlank() && names.isNotBlank())
        Note(invalidProcedure, color = c.warn)
    WrapRow {
        Action(
            tr("Preview command", "Проверить команду"),
            Look.SOFT,
            enabled = ready && input.valid,
        ) {
            message = ""
            desk.previewCheck(input, baseline) { preview = it }
        }
        val last = history.getOrNull(index)
        if (last != null)
            Action(tr("Compare version", "Сверить версию"), enabled = ready && input.valid) {
                message = ""
                desk.perform({ WorkingCheck.note(it, input, last) }) {
                    message =
                        if (it == null) staleCheck
                        else
                            tr(
                                "Matched at last comparison.",
                                "При последней сверке версия совпала.",
                            )
                }
            }
    }
    if (message.isNotBlank()) Note(message, color = if (message == staleCheck) c.warn else c.mute)
    if (history.isNotEmpty())
        WorkingHistory(history, index) {
            index = it
            message = ""
        }
}

@Composable
private fun WorkingHistory(history: List<WorkingResult>, index: Int, select: (Int) -> Unit) {
    Divider()
    val result = history[index]
    val old = history.drop(index + 1)
    val initial = old.firstOrNull { it.baseline && result.comparable(it) }
    val process = result.command
    WrapRow {
        Label(
            tr("Run history in this card", "История запусков в этой карточке") +
                " · " +
                history.size
        )
        Action("←", enabled = index < history.lastIndex, small = true) { select(index + 1) }
        Note((history.size - index).toString() + " / " + history.size)
        Action("→", enabled = index > 0, small = true) { select(index - 1) }
    }
    Note(
        result.time +
            " · " +
            result.criterion +
            " · " +
            result.version.head.take(9) +
            " · " +
            result.version.inputs.take(10)
    )
    Label(
        process.state.label() +
            " · exit " +
            (process.exitCode ?: "—") +
            " · " +
            (process.milliseconds ?: "—") +
            " ms"
    )
    Label(
        result.finding.label(),
        color = if (result.finding == WorkingFinding.PASSED) c.accent else c.warn,
    )
    if (result.checked == null)
        Note(tr("File version unconfirmed.", "Версия файлов не подтверждена."), color = c.warn)
    else if (!result.verified) Note(staleCheck, color = c.warn)
    else if (result.version.outputs != result.checked.outputs)
        Note(tr("Declared outputs changed.", "Изменились заявленные файлы вывода."))
    for ((name, test) in result.tests) Label(
        name +
            " · " +
            test.state.label() +
            test.values
                .replace(" expected=", tr(" · expected ", " · ожидалось "))
                .replace(" actual=", tr(", got ", ", получено ")) +
            " · " +
            result.difference(name, initial)
    )
    var details by remember(result) { mutableStateOf(false) }
    Action(tr("Command and output", "Команда и вывод"), small = true) { details = !details }
    if (details) {
        SelectionContainer { Label(process.command) }
        if (process.output.isNotBlank())
            Field(process.output, {}, Modifier.fillMaxWidth(), lines = 6, code = true)
    }
}
