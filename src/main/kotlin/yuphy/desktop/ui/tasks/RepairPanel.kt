// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.runtime.*
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.EditDesk
import yuphy.desktop.ui.theme.c

@Composable
internal fun RepairPanel(desk: EditDesk, run: RepairSummary) {
    Card(c.line) {
        Label(tr("Diagnostic repair", "Исправление по диагностике"), color = c.accent)
        Note(
            tr("Model requests", "Запросы модели") +
                " " +
                run.sends +
                "/" +
                run.limit +
                "  ·  " +
                tr("Commands", "Команды") +
                " " +
                run.commands +
                "/5" +
                "  ·  " +
                tr("Corrections", "Исправления") +
                " " +
                run.repairs +
                "/2"
        )
        Note(
            tr("Tokens", "Токены") +
                " " +
                (run.tokens ?: "—") +
                "  ·  " +
                tr("Active time", "Время работы") +
                " " +
                run.milliseconds / 1000 +
                tr(" / 600 s", " / 600 с") +
                "  ·  " +
                tr("Format retries", "Повторы формата") +
                " " +
                run.formats +
                "/1" +
                "  ·  " +
                tr("Pasted replies", "Ответов вручную") +
                " " +
                run.pasted
        )
        if (run.sends > 0)
            Note(
                tr("Estimated cost", "Оценка стоимости") +
                    " · " +
                    (run.cost?.toString() ?: tr("unknown", "неизвестна"))
            )
        for ((index, step) in run.history.withIndex()) {
            val name =
                if (index == 0) tr("Baseline", "До правки") else tr("Edit ", "Правка ") + index
            Label(name + " · " + step.version.take(9) + " · exit " + (step.exit ?: "—"))
            Note(
                step.finding.label(),
                color = if (step.finding == WorkingFinding.PASSED) c.accent else c.warn,
            )
            for ((test, data) in step.failures) Note(
                test +
                    data.values
                        .replace(" expected=", tr(" · expected ", " · ожидалось "))
                        .replace(" actual=", tr(", got ", ", получено "))
            )
        }
        if (run.message.isNotBlank()) Label(run.message)
        if (run.changes > 0)
            Note(
                tr(
                    "Undo affects only the last edit. Compare all changes in the task before committing. Review and acceptance are separate.",
                    "Откат отменит только последнюю правку. Перед коммитом сравните все изменения задачи. Ревью и приёмка выполняются отдельно.",
                )
            )
        if (!desk.busy && run.phase != RepairPhase.DONE)
            WrapRow {
                if (run.phase == RepairPhase.NEXT || run.phase == RepairPhase.FORMAT)
                    Action(
                        if (run.phase == RepairPhase.NEXT)
                            tr("Preview correction", "Подготовить исправление")
                        else tr("Prepare one format retry", "Подготовить повтор по формату"),
                        Look.MAIN,
                    ) {
                        desk.nextRepair()
                    }
                Action(tr("End diagnostic run", "Завершить исправление")) { desk.stop() }
            }
    }
}

@Composable
internal fun RepairSample(request: CodeRequest, plan: CodingPreview) {
    val learning = request.learning ?: return
    val start = plan.comparison
    if (start == null || request.choice.tools) {
        Note(
            tr(
                "Line repair history needs a dated model ID and a text plan. No learning across tasks here.",
                "Для истории исправлений нужны модель с датой версии и текстовый план. Здесь результаты других задач не учитываются.",
            )
        )
        return
    }
    var state by remember(plan) { mutableStateOf(start) }
    Tick(
        state.enabled,
        tr(
            "Remember comparable checks in this IDE session",
            "Учитывать сопоставимые проверки в этом сеансе IDE",
        ),
    ) {
        state = learning.reset(start.key, it)
    }
    if (state.enabled) {
        Note(
            tr(
                "Local project · verified model version · selected line",
                "Локальный проект · подтверждённая версия модели · выбранная строка",
            ) + " · " + state.size + "/5"
        )
        if (state.limited) {
            Label(
                state.reason!!.label() +
                    " · " +
                    state.failures +
                    "/" +
                    state.sample +
                    " · " +
                    tr("Auto limited to Guided", "Авто ограничено режимом «По шагам»"),
                color = c.warn,
            )
            Note(tr("Consecutive passes", "Успешных подряд") + " · " + state.successes + "/3")
        }
        WrapRow {
            if (state.canRestore)
                Action(
                    tr("Lift limit for the next plan", "Снять ограничение для следующего плана")
                ) {
                    state = learning.restore(state)
                }
            Action(tr("Clear sample", "Сбросить выборку"), small = true) {
                state = learning.reset(start.key, true)
            }
        }
    }
    if (state != start)
        Note(
            tr(
                "Rebuild the plan to use the new setting. Check history stays in the card.",
                "Для применения составьте новый план. История проверок останется в карточке.",
            )
        )
}
