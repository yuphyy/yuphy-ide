// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import yuphy.desktop.application.project.AnalysisChoice
import yuphy.desktop.application.project.AnalysisSession
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.engine.llm.MaterialRoute.Mode

internal fun Mode.title() = name.lowercase().replaceFirstChar { it.uppercase() }

@Composable
internal fun AnalysisOptions(
    s: AnalysisSession,
    value: AnalysisChoice,
    names: List<String>?,
    change: (AnalysisChoice) -> Unit,
) {
    WrapRow {
        for (mode in Mode.values()) Action(
            mode.title(),
            if (mode == value.mode) Look.MAIN else Look.OUTLINE,
            small = true,
        ) {
            change(
                value.copy(
                    mode = mode,
                    fallback = false,
                    format = yuphy.engine.agent.EvidencePlan.Format.AUTO,
                )
            )
        }
    }
    Note(
        when (value.mode) {
            Mode.AUTO ->
                tr(
                    "Choose a representation per file. Keep the selected model.",
                    "Подобрать представление каждого файла для выбранной модели.",
                )
            Mode.NATIVE ->
                tr("Whole compatible text or image.", "Весь совместимый текст или изображение.")
            Mode.HYBRID ->
                tr(
                    "Selected text, comparisons and supported images.",
                    "Фрагменты текста, сопоставление и доступные изображения.",
                )
            Mode.ASSISTED ->
                tr(
                    "Prepared text. Up to 64 KiB of document excerpts per request.",
                    "Подготовленный текст. До 64 КиБ выдержек документов за запрос.",
                )
        }
    )
    EvidenceOptions(s, value, names, change)
    var more by remember { mutableStateOf(false) }
    var recognition by remember { mutableStateOf(false) }
    WrapRow {
        Action(tr("Request limits", "Лимиты запроса"), Look.SOFT, small = true) { more = !more }
        Action(tr("Recognition settings", "Настроить распознавание"), Look.QUIET, small = true) {
            recognition = !recognition
        }
    }
    if (recognition)
        Note(
            tr(
                "No recognition module connected. Select text or a model with Vision.",
                "Модуль распознавания не подключён. Выберите текст или модель с поддержкой изображений.",
            )
        )
    if (more || s.cli) {
        Field(
            value.attempts,
            { change(value.copy(attempts = it.filter(Char::isDigit).take(6))) },
            Modifier.fillMaxWidth(),
            tr(
                "Maximum attempts · empty for automatic",
                "Лимит попыток · пусто для автоматического выбора",
            ),
        )
        if (s.cli)
            Tick(
                value.strict,
                tr(
                    "Require an exact network limit (blocks CLI)",
                    "Строгий сетевой лимит (блокирует CLI)",
                ),
            ) {
                change(value.copy(strict = it))
            }
        else {
            Tick(value.once, tr("Allow a single transmission", "Разрешить ровно одну передачу")) {
                change(value.copy(once = it))
            }
            Tick(
                value.tools,
                tr(
                    "This model supports Read for selected text",
                    "Модель поддерживает вызов Read для выбранного текста",
                ),
                enabled = !value.once,
            ) {
                change(value.copy(tools = it))
            }
            if (value.tools && value.mode == Mode.AUTO && !value.once)
                Tick(
                    value.fallback,
                    tr(
                        "If Read is explicitly unsupported, allow sending this text directly",
                        "При явном отказе в Read разрешить прямую передачу текста",
                    ),
                ) {
                    change(value.copy(fallback = it))
                }
        }
        Tick(
            value.json,
            tr(
                "JSON object · excerpt lookup has no retry",
                "Объект JSON · поиск цитаты без повторов",
            ),
            enabled = value.format != yuphy.engine.agent.EvidencePlan.Format.SUMMARY,
        ) {
            change(value.copy(json = it))
        }
    }
}
