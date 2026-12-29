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
import yuphy.desktop.domain.bb.*
import yuphy.desktop.domain.spec.Audience
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c
import yuphy.engine.api.Access
import yuphy.engine.common.Secrecy

@Composable
internal fun BbExecutionPanel(app: App, job: WorkTask, server: BbServer, binding: BbBinding?) {
    val board = app.tasks
    val live = board.live(job)
    val chat = live?.chat ?: board.jobs.firstOrNull { it.task == job }?.saved
    val access = BbDispatch.access(app.services, chat)
    if (access == null) {
        Note(BbDispatch.changed, color = c.warn)
        return
    }
    var preview by
        remember(job, server, binding, access, chat?.updated) { mutableStateOf<BbDispatch?>(null) }
    val plan = preview
    if (plan != null && plan.binding == binding) {
        BbSendPreview(
            plan,
            !board.busy && live?.inUse != true,
            {
                preview = null
                board.open(job) { w ->
                    if (!w.bbExecution.start(plan, plan.mode)) app.flash(finishFirst)
                }
            },
            { preview = null },
        )
    } else if (binding != null) {
        val warning =
            when {
                access == Access.EDIT ->
                    tr(
                        "bb cannot guarantee a ban on commands. Use a local model.",
                        "bb не гарантирует запрет команд. Выберите локальную модель.",
                    )
                access == Access.READ ->
                    tr(
                        "bb cannot enforce read-only access here.",
                        "bb не гарантирует здесь режим «Только чтение».",
                    )
                live?.draft?.files?.isNotEmpty() == true ->
                    tr(
                        "Remove attachments from the draft first.",
                        "Сначала уберите вложения из черновика.",
                    )
                live?.selection?.fullOnce == true ->
                    tr(
                        "Turn off one-time full access first.",
                        "Сначала отключите разовый полный доступ.",
                    )
                job.id in board.dependencyReport().blocked ->
                    tr("Resolve dependencies first.", "Сначала закройте зависимости.")
                else -> null
            }
        if (warning != null) Note(warning, color = c.warn)
        else
            Action(
                tr("Preview task for bb", "Предпросмотр для bb"),
                Look.SOFT,
                small = true,
                enabled = !board.busy && live?.inUse != true,
            ) {
                board.work({ trees ->
                    trees.verify(job)
                    BbDispatch.preview(app.services, job, server, binding, access)
                }) {
                    preview = it
                }
            }
    }
}

@Composable
internal fun BbSendPreview(
    plan: BbDispatch,
    enabled: Boolean,
    send: () -> Unit,
    close: () -> Unit,
) {
    val binding = plan.binding
    var allowed by remember(plan) { mutableStateOf(false) }
    Card(c.accent) {
        WrapRow {
            AgentBadge(Audience.WORK.label(), Suit.PILOT.classic)
            Label(Secrecy.mask(plan.server.title + " · " + plan.server.pick))
        }
        Label(Secrecy.mask(plan.job.title + " · v" + plan.revision.number + " · " + binding.branch))
        Note(
            Secrecy.mask(
                listOf(binding.server, binding.host, binding.distro)
                    .filter { it.isNotEmpty() }
                    .joinToString(" · ") +
                    " · " +
                    binding.project +
                    " · " +
                    binding.environment +
                    "\n" +
                    binding.folder +
                    "\n" +
                    binding.base +
                    " → " +
                    binding.head
            )
        )
        Label(
            when (plan.access) {
                Access.EDIT -> tr("Edit only unavailable", "Режим без команд недоступен")
                Access.ASK ->
                    tr(
                        "bb · accept-edits. The agent may edit files and run commands in the workspace without asking each time.",
                        "bb · accept-edits. Агент может менять файлы и выполнять команды в рабочей папке без отдельного запроса.",
                    )
                Access.FULL ->
                    tr(
                        "Full access · commands without confirmation",
                        "Полный доступ · команды без подтверждения",
                    )
                Access.READ -> tr("Read-only unavailable", "Только чтение недоступно")
            },
            color = c.warn,
        )
        Note(
            tr(
                "One worker. Only the text below goes to bb. The agent can access this folder. No sandbox or automatic review.",
                "Один исполнитель. В bb уйдёт текст ниже. Агент получит доступ к папке. Без песочницы и автоматического ревью.",
            )
        )
        Column(
            Modifier.fillMaxWidth().heightIn(max = 196.dp).verticalScroll(rememberScrollState())
        ) {
            SelectionContainer { Note(plan.prompt) }
        }
        Tick(
            allowed,
            tr(
                "Allow this bb mode for this run only",
                "Разрешить этот режим bb только для этого запуска",
            ),
        ) {
            allowed = it
        }
        WrapRow {
            Action(
                tr("Send once to bb", "Отправить в bb один раз"),
                Look.MAIN,
                enabled = enabled && allowed,
            ) {
                send()
            }
            Action(tr("Cancel", "Отмена")) { close() }
        }
    }
}

@Composable
internal fun BbRunStatus(app: App, job: WorkTask, task: BbTask) {
    val board = app.tasks
    var unlock by remember(task.execution) { mutableStateOf(false) }
    Card(if (task.open) c.warn else c.line) {
        Label(Secrecy.mask("bb · " + task.pick + " · v" + task.revision + " · " + task.normalMode))
        Note(
            Secrecy.mask(
                listOf(task.machine, task.environment, task.thread, task.path, task.checked)
                    .filterNotNull()
                    .filter { it.isNotEmpty() }
                    .joinToString(" · ")
            )
        )
        if (!task.open) {
            Note(
                tr(
                    "Check the local diff, tests and acceptance criteria.",
                    "Проверьте местные изменения, тесты и критерии приёмки.",
                )
            )
            return@Card
        }
        if (board.live(job)?.answers?.busy == true) return@Card
        Note(task.uncertainty(), color = c.warn)
        if (!unlock)
            WrapRow {
                if (task.thread.isNotEmpty())
                    Action(
                        tr("Continue monitoring", "Продолжить наблюдение"),
                        Look.SOFT,
                        small = true,
                        enabled = !board.busy,
                    ) {
                        board.open(job) { if (!it.bbExecution.resume()) app.flash(finishFirst) }
                    }
                Action(
                    tr("Unlock manually…", "Разблокировать вручную…"),
                    small = true,
                    enabled = !board.busy,
                ) {
                    unlock = true
                }
            }
        else {
            Note(
                tr(
                    "First check in bb that work has ended. Unlocking does not stop the agent or approve changes. Monitoring will end.",
                    "Сначала убедитесь в bb, что работа завершена. Разблокировка завершит наблюдение. Она не остановит агента и не примет изменения.",
                )
            )
            WrapRow {
                Action(
                    tr("I checked bb, unlock", "Проверил в bb, разблокировать"),
                    enabled = !board.busy,
                ) {
                    board.open(job) {
                        if (!it.bbExecution.release(task.execution)) app.flash(finishFirst)
                    }
                }
                Action(tr("Cancel", "Отмена")) { unlock = false }
            }
        }
    }
}
