// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale
import yuphy.desktop.application.chat.teamIssue
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.desktop.ui.chat.accessName
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.c
import yuphy.engine.api.Access
import yuphy.engine.common.Secrecy

internal fun RunStatus.costLine(): String {
    fun price(value: Double?) = value?.let { String.format(Locale.ROOT, "%.4f USD", it) } ?: "?"
    return buildList {
            add(
                tr("Reported tokens", "Учтено токенов") +
                    " " +
                    (tokens?.toString() ?: unknownSignal)
            )
            if (options.rate > 0) add(tr("Estimate", "Оценка") + " ≈ " + price(estimate))
            if (options.tokens > 0 || options.budget > 0) {
                add(tr("Left before next step threshold", "До порога следующего шага"))
                if (options.tokens > 0)
                    add((tokensLeft?.toString() ?: "?") + " " + tr("tokens", "токенов"))
                if (options.budget > 0) add("≈ " + price(moneyLeft))
            }
        }
        .joinToString(" · ")
}

@Composable
internal fun StudioRun(app: App, w: Workspace) {
    val board = app.tasks
    app.live()
    val id = w.scope.taskId ?: return
    val job =
        (board.development.latest.keys + board.jobs.map { it.task }).firstOrNull {
            it.id == id && it.dir == w.base && w.chat?.id == id
        } ?: return
    val run =
        board.development.latest[job]
            ?: board.jobs.firstOrNull { it.task == job }?.session
            ?: return
    Column(
        Modifier.heightIn(max = 142.dp).verticalScroll(rememberScrollState()).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        RunStrip(
            app,
            job,
            run,
            board.specs.info[id]?.takeIf { board.repository == job.origin }?.evidence,
            true,
        )
    }
}

@Composable
internal fun RunStrip(
    app: App,
    job: WorkTask,
    run: Development,
    proof: Evidence?,
    studio: Boolean = false,
) {
    val board = app.tasks
    app.live()
    val control = board.development.control(job)
    val state = run.observation(control != null) ?: return
    val recorded = state.actor
    val step = state.step
    val paused = control?.paused == true
    val w = board.live(job)
    val chat = w?.chat?.takeIf { it.id == job.id }
    val answer = chat?.messages?.lastOrNull { it.workReply }
    val part = answer?.parts?.lastOrNull { it.type == "step" }
    val checking = step.stage.inspecting
    val who = if (checking) tr("Reviewer", "Ревьюер") else tr("Worker", "Исполнитель")
    val version = proof?.takeIf { it.key == run.version }
    val source = version?.let { "v" + it.number } ?: run.version.take(10)
    val requested = recorded?.let { Access.of(it.access) }
    val actual =
        when {
            checking -> Access.READ
            requested == Access.FULL && step.round > 0 -> Access.ASK
            else -> requested
        }
    val current = chat?.let { Access.of(it.access) ?: app.settings.config().access() }
    var details by remember(job, run.version) { mutableStateOf(false) }
    val label =
        when {
            paused -> tr("Paused", "На паузе")
            w?.answers?.needsUser(chat) == true -> tr("Awaiting input", "Ждём ответа")
            else -> step.stage.label()
        }
    val issue =
        recorded
            ?.team
            ?.takeUnless { it == "alone" }
            ?.let { app.settings.teamIssue(it.removePrefix("team-"), true) }
    WrapRow {
        Action(
            "$label · $who · " + tr("Spec", "ТЗ") + " " + source,
            Look.SOFT,
            small = true,
            lines = 2,
        ) {
            details = !details
        }
        if (control != null && step.stage.running) {
            Action(
                if (control.checking) tr("Checking…", "Сверяем…")
                else if (paused) tr("Resume", "Продолжить") else tr("Pause", "Пауза"),
                enabled = !control.disabled && !control.checking,
                small = true,
            ) {
                if (paused) control.resume() else control.pause()
            }
            Action(tr("Stop", "Остановить"), small = true, enabled = !control.disabled) {
                control.stop()
            }
        }
    }
    if (paused)
        Note(
            tr(
                "An action already started may finish. The next step waits for access and revision checks.",
                "Начатое действие может завершиться. Следующий шаг ждёт проверки доступа и версии.",
            ),
            color = c.warn,
        )
    if (current != null && requested != null && current != requested)
        Note(tr("Access changed", "Доступ изменился") + " · " + accessName(current), color = c.warn)
    if (issue != null) {
        Note(issue.message, color = c.warn)
        Action(tr("Check teammate", "Проверить участника"), small = true) {
            app.teamIssue = issue
            app.settingsPage = Page.TEAM
        }
    }
    if (studio && step.note.isNotBlank() && step.stage != Stage.RETURN)
        Note(Secrecy.mask(step.note), color = c.warn)
    Note(state.costLine())
    if (details || paused) {
        val actor = if (checking) recorded?.reviewer else recorded?.worker
        Note(
            Secrecy.mask(actor ?: unknownSignal) +
                " · " +
                tr("Strategy", "Стратегия") +
                " — · " +
                tr("Level", "Уровень") +
                " —"
        )
        Note(
            tr("Requested", "Запрошено") +
                " · " +
                (requested?.let(::accessName) ?: unknownSignal) +
                "   /   " +
                tr("Step access", "Доступ шага") +
                " · " +
                (actual?.let(::accessName) ?: unknownSignal)
        )
        Note(
            tr("Current criterion", "Текущий критерий") +
                " · " +
                unknownSignal +
                "   /   " +
                tr("Pending", "Не проверены") +
                " · " +
                (version?.pending?.joinToString { it.id }?.ifEmpty { "—" } ?: unknownSignal)
        )
        if (!checking && part != null) {
            val action =
                when {
                    part.state == "wait" -> tr("Awaiting confirmation", "Нужно подтверждение")
                    part.state == "run" && control != null ->
                        tr("Tool in progress", "Инструмент выполняется")
                    part.command && part.exitCode != null ->
                        tr("Command exit", "Код команды") + " " + part.exitCode
                    part.state == "ok" -> tr("Tool finished", "Инструмент завершён")
                    else -> unknownSignal
                }
            Note(
                Secrecy.mask(
                    listOf(part.by, part.tool, action)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                )
            )
        }
        if (studio && !board.shown && w != null)
            Action(tr("Open tasks to compare", "К задачам и сравнению"), small = true) {
                board.show(w)
            }
    }
}
