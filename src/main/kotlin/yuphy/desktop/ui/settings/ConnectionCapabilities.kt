// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Tick
import yuphy.engine.llm.EndpointFactory
import yuphy.engine.llm.LlmException
import yuphy.engine.llm.ProviderProfile
import yuphy.engine.llm.RequestBudget

@Composable
internal fun ProtocolField(one: Connection, change: (Connection) -> Unit) {
    Item(tr("API protocol", "Протокол API")) {
        Dropdown(
            if (one.responses) "Responses" else "Chat Completions",
            {
                listOf(
                    Choice("Chat Completions", "/chat/completions", !one.responses) {
                        change(one.copy(responses = false, pdfModel = "", pdfGraphics = false))
                    },
                    Choice("Responses", "/responses", one.responses) {
                        change(one.copy(responses = true))
                    },
                )
            },
            Modifier.fillMaxWidth(),
            framed = true,
        )
    }
}

@Composable
internal fun PdfCapabilities(one: Connection, change: (Connection) -> Unit) {
    Note(
        tr(
            "Responses requests store: false. The provider may still keep logs.",
            "В запросе Responses указано store: false. Провайдер может вести журналы.",
        )
    )
    val id = one.model.trim()
    if (id.isBlank() || id.lowercase() in setOf("auto", "default")) {
        Note(
            tr(
                "Select a specific model to enable PDF input.",
                "Для передачи PDF укажите конкретную модель.",
            )
        )
        return
    }
    val enabled = one.pdfModel == id
    Tick(enabled, tr("This model accepts whole PDFs", "Эта модель принимает PDF целиком")) {
        change(one.copy(pdfModel = if (it) id else "", pdfGraphics = false))
    }
    if (enabled) {
        Tick(
            one.pdfGraphics,
            tr("The model also sees diagrams inside PDFs", "Модель также видит схемы внутри PDF"),
        ) {
            change(one.copy(pdfGraphics = it))
        }
        Note(
            tr(
                "Analysis asks for permission before sending the original.",
                "Перед отправкой оригинала потребуется подтверждение в окне анализа.",
            )
        )
    }
}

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
            if (profile.supports(ProviderProfile.Feature.PDF_GRAPHICS))
                tr("Whole PDF with diagrams enabled.", "Включена передача PDF со схемами.")
            else if (profile.supports(ProviderProfile.Feature.PDF))
                tr(
                    "Whole PDF enabled. Diagram support unconfirmed.",
                    "Включена передача PDF. Поддержка схем не подтверждена.",
                )
            else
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
