// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import yuphy.desktop.application.project.AnalysisChoice
import yuphy.desktop.application.project.AnalysisSession
import yuphy.desktop.application.project.AttachmentAnalysis
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.c
import yuphy.engine.agent.EvidencePlan.Format
import yuphy.engine.llm.MaterialRoute.Mode

private fun Format.label() =
    when (this) {
        Format.AUTO -> tr("By question", "По вопросу")
        Format.EXACT -> tr("Find a quote", "Найти цитату")
        Format.SUMMARY -> tr("Cited summary", "Сводка с источниками")
        Format.FREE -> tr("Free answer", "Свободный ответ")
    }

@Composable
internal fun EvidenceOptions(
    s: AnalysisSession,
    value: AnalysisChoice,
    names: List<String>?,
    change: (AnalysisChoice) -> Unit,
) {
    val showFormats = value.mode == Mode.AUTO || value.mode == Mode.ASSISTED
    var expanded by remember(s) { mutableStateOf(false) }
    val current =
        value.skill ?: s.requestedSkill.ifEmpty { if (s.automatic) tr("Auto", "Авто") else "" }
    if (showFormats)
        WrapRow {
            for (format in Format.entries) Action(
                format.label(),
                if (value.format == format) Look.SOFT else Look.QUIET,
                small = true,
            ) {
                change(value.copy(format = format, json = value.json && format != Format.SUMMARY))
            }
        }
    Action(
        tr("Skill · ", "Навык · ") +
            current.ifBlank { tr("None", "Без навыка") } +
            if (expanded) " ▴" else " ▾",
        Look.OUTLINE,
        small = true,
    ) {
        expanded = !expanded
        if (expanded) s.methods()
    }
    if (expanded) {
        Note(
            tr(
                "Only the approved text. No scripts. Check the instructions in the preview.",
                "Только разрешённый текст. Без скриптов. Проверьте инструкцию в предпросмотре.",
            )
        )
        WrapRow {
            if (s.automatic || s.requestedSkill.isNotEmpty())
                Action(s.requestedSkill.ifEmpty { tr("Auto", "Авто") }, Look.SOFT, small = true) {
                    change(value.copy(skill = null))
                    expanded = false
                }
            Action(tr("No skill", "Без навыка"), Look.QUIET, small = true) {
                change(value.copy(skill = ""))
                expanded = false
            }
            for (name in names.orEmpty()) Action(name, Look.OUTLINE, small = true) {
                change(value.copy(skill = name))
                expanded = false
            }
        }
        if (names?.isEmpty() == true)
            Note(tr("No enabled installed skills.", "Нет включённых установленных навыков."))
    }
}

@Composable
internal fun EvidencePreview(action: AttachmentAnalysis) {
    val plan = action.plan ?: return
    val skill = action.session?.method
    Label(
        plan.format().label() + " · " + (skill?.ref()?.name() ?: tr("No skill", "Без навыка")),
        color = c.accent,
    )
    if (skill != null) {
        var shown by remember(skill) { mutableStateOf(false) }
        Note(
            tr(
                "Method · review its use in the answer",
                "Методика · проверьте её применение в ответе",
            ) + " · " + skill.ref().version().take(8)
        )
        Action(
            if (shown) tr("Hide instructions", "Скрыть инструкцию")
            else tr("Show instructions", "Показать инструкцию"),
            Look.OUTLINE,
            small = true,
        ) {
            shown = !shown
        }
        if (shown) SourceText(skill.text())
    }
    if (plan.strict()) {
        var show by remember(plan) { mutableStateOf(false) }
        Note(
            tr(
                "One request. Quotes and addresses come from the selected files. Check what they mean.",
                "Один запрос. Цитаты и адреса берём из выбранных файлов. Проверьте смысл вывода.",
            )
        )
        Action(
            if (show) tr("Collapse excerpts", "Свернуть фрагменты")
            else tr("Show matching excerpts", "Показать найденные фрагменты"),
            Look.SOFT,
            small = true,
        ) {
            show = !show
        }
        if (show)
            action.evidence
                .mapNotNull { it.source }
                .forEachIndexed { index, source ->
                    Note("S" + (index + 1) + " · " + source.name())
                    SourceText(source.preview())
                }
    }
}
