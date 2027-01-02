// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.Control
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.EditDesk
import yuphy.desktop.ui.state.SpecEditor
import yuphy.desktop.ui.system.SystemClipboard
import yuphy.desktop.ui.theme.*
import yuphy.engine.llm.MaterialRoute.Mode

@Composable
internal fun EditPanel(editor: SpecEditor, desk: EditDesk, plan: CodingPreview) {
    var opened by remember(plan) { mutableStateOf(false) }
    Divider()
    val offer = desk.offer
    if (offer == null && !desk.finished) {
        if (plan.route.mode != Mode.ASSISTED) {
            Note(
                tr(
                    "For an exact text proposal choose Text preparation, then rebuild the plan.",
                    "Для точной замены выберите стратегию «Подготовка текста» и заново составьте план.",
                )
            )
            return
        }
        Action(
            tr("Exact edit", "Точная правка") + if (opened) "  ▴" else "  ▾",
            Look.SOFT,
            enabled = !desk.busy,
        ) {
            opened = !opened
        }
        if (opened) ChooseTarget(desk, plan)
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AgentBadge(editor.doc.title, Suit.PILOT.classic, Pose.WATCH, true)
        Column(Modifier.weight(1f)) {
            Label(tr("Exact edit", "Точная правка") + " · " + plan.criterion.id, color = c.accent)
            Label(plan.criterion.expected)
            Note(plan.recipient + " · " + editor.task?.branch + " · " + plan.receipt.head.take(9))
        }
    }
    if (offer == null) return
    Note(
        tr("Model calls", "Обращения к модели") +
            " · " +
            offer.calls +
            if (offer.calls == 0) ""
            else "   " + tr("Tokens", "Токены") + " · " + (offer.usage?.toString() ?: "—")
    )
    if (desk.finished || desk.busy) return
    val result = desk.proposal
    if (result != null) {
        Label(tr("Review the entire change", "Сверьте всю правку"))
        SelectionContainer {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 310.dp).verticalScroll(rememberScrollState())
            ) {
                for (line in result.diff.lines()) {
                    val ink =
                        when (line.substringAfter(' ').firstOrNull()) {
                            '+' -> c.accent
                            '-' -> c.bad
                            else -> c.ink
                        }
                    Label(line, style = mono(ink), color = ink)
                }
            }
        }
        if (!result.writable) Note(cannotWrite, color = c.warn)
        else
            Note(
                tr(
                    "Compare the public API and tests manually. This writes exactly the changes shown. No tests or commit will run.",
                    "Сверьте публичный API и тесты вручную. Запишутся только показанные изменения. Тесты и коммит не запустятся.",
                )
            )
        WrapRow {
            Action(
                tr("Apply shown changes", "Применить показанные изменения") +
                    " · " +
                    offer.paths.size,
                Look.MAIN,
                enabled = result.writable,
            ) {
                desk.apply()
            }
            Action(tr("Decline", "Отклонить")) { desk.reject() }
        }
    } else if (!offer.spent) AskPanel(desk, offer)
    else
        Note(
            tr(
                "This attempt is closed. Build a fresh plan to try again.",
                "Попытка завершена. Для повтора составьте новый план.",
            )
        )
}

@Composable
private fun ChooseTarget(desk: EditDesk, plan: CodingPreview) {
    val rows = plan.budget.included
    val target = plan.context.target ?: return
    val choices = rows.filter { it.file == target.file && it.kind != EvidenceKind.TEST }
    val selection = choices.filter { it.kind == EvidenceKind.SELECTION }
    var primary by
        remember(plan) {
            mutableStateOf(choices.firstOrNull { it.kind == EvidenceKind.NEARBY } ?: target)
        }
    var json by remember(plan) { mutableStateOf(false) }
    var others by remember(plan) { mutableStateOf(listOf<CodeEvidence>()) }
    if (selection.isEmpty()) {
        Dropdown(
            primary.address,
            {
                choices.take(100).map { item ->
                    Choice(item.address, item.text.take(120), item == primary) { primary = item }
                }
            },
        )
    } else Note(target.address + "–" + selection.last().line)
    val main = selection.ifEmpty { listOf(primary) }
    Field(main.joinToString("\n") { it.text }, {}, Modifier.fillMaxWidth(), lines = 3, code = true)
    Tick(
        json,
        if (plan.route.control == Control.RESTRICTED)
            tr("Strict JSON · one block", "Строгий JSON · один блок")
        else tr("Strict JSON · allow linked files", "Строгий JSON · разрешить связанные файлы"),
        enabled = !desk.busy,
    ) {
        json = it
        others = emptyList()
    }
    if (json && plan.route.control != Control.RESTRICTED) {
        val links =
            rows.filter {
                it.file != target.file && it.kind == EvidenceKind.MATCH && sourcePath(it.file)
            }
        if (links.isNotEmpty()) {
            Note(
                tr(
                    "Optional call sites. Choose one line per file.",
                    "Дополнительные места вызова. По одной строке на файл.",
                )
            )
            for (item in links.take(16)) {
                val included = item in others
                Tick(
                    included,
                    item.address + " · " + item.text.trim().take(80),
                    enabled =
                        !desk.busy &&
                            (included || others.size < 2 && others.none { it.file == item.file }),
                ) {
                    others = if (it) others + item else others - item
                }
            }
        }
    }
    Note(
        if (json && others.isNotEmpty())
            tr(
                "All selected files require one decision. A write can stop partway through.",
                "Для всех выбранных файлов нужно одно решение. Запись может прерваться между файлами.",
            )
        else if (json)
            tr(
                "Use the exact original text and version in JSON.",
                "Укажите точный исходный текст и версию в JSON.",
            )
        else
            tr(
                "One block between two unique markers. No JSON or tools required.",
                "Один блок между двумя уникальными метками. JSON и инструменты не требуются.",
            )
    )
    Action(
        tr("Prepare request locally", "Подготовить запрос локально"),
        Look.SOFT,
        enabled = !desk.busy,
    ) {
        desk.prepare(
            plan,
            if (json) EditFormat.JSON else EditFormat.MARKERS,
            listOf(main) + others.map { listOf(it) },
        )
    }
}

@Composable
private fun AskPanel(desk: EditDesk, offer: EditOffer) {
    var manual by remember(offer) { mutableStateOf(false) }
    var text by remember(offer) { mutableStateOf("") }
    for ((index, path) in offer.paths.withIndex()) Note(
        "F" + (index + 1) + " · " + path + " · " + offer.envelope.blocks[index].first
    )
    Label(tr("Request preview", "Предпросмотр запроса") + " · " + offer.bytes + " B")
    val body = offer.rules + "\n\n" + offer.data
    Field(body, {}, Modifier.fillMaxWidth(), lines = 7, code = true)
    WrapRow {
        CopyButton { SystemClipboard.copy(body) }
        Tick(manual, tr("Paste a response", "Вставить ответ")) { manual = it }
    }
    if (manual) {
        Field(text, { text = it }, Modifier.fillMaxWidth(), lines = 5, code = true)
        Action(
            tr("Check locally", "Проверить локально"),
            Look.MAIN,
            enabled = text.isNotBlank() && text.length <= 256000,
        ) {
            desk.submit(text)
        }
    } else {
        Note(
            tr(
                "One request with the worker brief and selected code. The provider may charge for it. No tools or automatic retry.",
                "Один запрос с ТЗ исполнителя и выбранным кодом. Провайдер может списать средства. Без инструментов и автоповтора.",
            )
        )
        if (!offer.maySend)
            Note(
                tr(
                    "CLI needs permission to run. You can paste a response.",
                    "Для CLI нужно разрешение на запуск. Можно вставить ответ.",
                ),
                color = c.warn,
            )
        Action(tr("Send once", "Отправить один раз"), Look.MAIN, enabled = offer.maySend) {
            desk.submit(null)
        }
    }
}

@Composable
internal fun EditHistory(editor: SpecEditor, desk: EditDesk, task: WorkTask) {
    if (desk.busy) {
        WrapRow {
            Note(tr("Checking this step…", "Проверяем шаг…"))
            Action(tr("Stop", "Остановить"), small = true) { desk.stop() }
        }
        return
    }
    if (desk.note.isNotBlank()) Note(desk.note, color = c.warn)
    if (desk.offer != null && !desk.finished) return
    if (task.environment != "local") return
    var confirm by remember(desk.report) { mutableStateOf(false) }
    Action(
        tr("Check last edit", "Сверить последнюю правку"),
        small = true,
        enabled = !editor.busy && !editor.board.busy,
    ) {
        confirm = false
        desk.checkLast()
    }
    desk.report?.let { last ->
        Note(
            last.receipt.criterion +
                " · " +
                last.receipt.base.head.take(9) +
                " · " +
                last.receipt.id.take(8)
        )
        for ((path, state) in last.states) Label(
            state.label() + " · " + path,
            color = if (state == EditState.CONFLICT) c.warn else c.ink,
        )
        if (last.canUndo) {
            if (!desk.canRestore) Note(cannotWrite, color = c.warn)
            if (confirm)
                Note(
                    tr(
                        "Only unchanged results of this attempt will be restored, in reverse order.",
                        "В обратном порядке будут отменены только неизменённые результаты этой попытки.",
                    )
                )
            WrapRow {
                Action(
                    if (confirm) tr("Confirm undo", "Подтвердить откат")
                    else tr("Undo this edit", "Отменить правку"),
                    Look.SOFT,
                    enabled = desk.canRestore,
                ) {
                    if (confirm) desk.restore() else confirm = true
                }
                if (confirm) Action(tr("Cancel", "Отмена")) { confirm = false }
            }
        }
        Note(
            tr(
                "For a full comparison open Compare in the task card.",
                "Для полного сравнения нажмите «Сравнить» в карточке задачи.",
            )
        )
    }
}
