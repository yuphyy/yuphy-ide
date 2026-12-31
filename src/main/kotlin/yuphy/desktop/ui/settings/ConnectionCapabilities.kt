// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.runtime.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.engine.llm.EndpointFactory
import yuphy.engine.llm.LlmException
import yuphy.engine.llm.ProviderProfile
import yuphy.engine.llm.RequestBudget

@Composable
internal fun ConnectionCapabilities(settings: Settings, connection: Connection) {
    var open by remember(connection.id) { mutableStateOf(false) }
    Action(
        tr("Connection capabilities", "Возможности подключения") + if (open) " ▴" else " ▾",
        Look.QUIET,
        small = true,
    ) {
        open = !open
    }
    if (open) {
        val notes =
            remember(settings.language, connection) { capabilityNotes(settings, connection) }
        notes.forEach { Note(it) }
    }
}

/** The form may contain unsaved edits. No key lookup, catalogue refresh or connection check. */
internal fun capabilityNotes(settings: Settings, connection: Connection): List<String> = buildList {
    add(tr("From settings only. No request sent.", "По настройкам, без отправки запроса."))
    val config = settings.config(connection)
    try {
        val endpoint =
            EndpointFactory.create(config, "", connection.model.trim(), connection.effort)
        val profile = ProviderProfile.describe(config, endpoint)
        if (profile.identity().delegated())
            add(
                tr(
                    "The provider chooses the actual model.",
                    "Конкретную модель выбирает провайдер.",
                )
            )
        add(
            when {
                connection.codex ->
                    tr("This CLI adapter sends text only.", "Через CLI передаётся только текст.")
                profile.supports(ProviderProfile.Feature.VISION) ->
                    tr("Images enabled in settings.", "Изображения включены в настройках.")
                else -> tr("Images disabled in settings.", "Изображения выключены в настройках.")
            }
        )
        add(
            tr(
                "Tool support is unconfirmed here. Run the connection check to test it. The check uses your quota.",
                "Вызов инструментов здесь не проверен. Чтобы проверить его, нажмите «Проверить подключение». Это расходует лимит.",
            )
        )
        add(
            tr(
                "Direct document input is unavailable with this adapter.",
                "Этот адаптер не поддерживает отправку документа целиком в исходном формате.",
            )
        )
        RequestBudget.verifyOptions(endpoint)
    } catch (problem: LlmException) {
        add(tr("For analysis", "Для анализа") + " · " + problem.message)
    }
}
