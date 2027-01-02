// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.AnalysisItem
import yuphy.desktop.application.project.AttachmentAnalysis
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.c

@Composable
internal fun AnalysisSourceCard(
    name: String,
    item: AnalysisItem?,
    range: String,
    editable: Boolean,
    index: Int,
    submitted: Boolean,
    acknowledged: Boolean,
    action: AttachmentAnalysis,
    pdf: Boolean = false,
    office: String = "",
    imagePage: String = "",
    changeImage: (String) -> Unit = {},
    change: (String) -> Unit,
) {
    val data = item?.source
    val unit =
        when {
            office.startsWith("ppt") -> tr("Slides", "Слайды")
            office.isNotEmpty() -> tr("Paragraphs", "Абзацы")
            else -> ""
        }
    var expanded by remember(name) { mutableStateOf(false) }
    var shown by remember(data) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth()
            .background(c.raise, round(9))
            .border(1.dp, c.line, round(9))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(
                (if (data == null) "" else "S" + (index + 1) + " · ") + name,
                Modifier.weight(1f),
                weight = FontWeight.Medium,
                lines = 2,
            )
            if (editable)
                Action(
                    if (pdf) tr("PDF pages", "Страницы PDF")
                    else if (unit.isNotEmpty()) unit else tr("Choose range", "Выбрать диапазон"),
                    Look.SOFT,
                    small = true,
                ) {
                    expanded = !expanded
                }
        }
        if (expanded && editable && office.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Note(unit)
                    Field(
                        range,
                        change,
                        Modifier.fillMaxWidth(),
                        tr("All, 7 or 2-5", "Все, 7 или 2-5"),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Note(tr("Picture number", "Номер рисунка"))
                    Field(
                        imagePage,
                        changeImage,
                        Modifier.fillMaxWidth(),
                        tr("Text only", "Только текст"),
                    )
                }
            }
            Note(
                if (office.startsWith("ppt"))
                    tr(
                        "Slides in presentation order, without speaker notes.",
                        "По порядку показа, без заметок докладчика.",
                    )
                else
                    tr(
                        "Count paragraphs from 1, including headings, blank lines and table cells.",
                        "Считайте абзацы с 1, включая заголовки, пустые абзацы и ячейки таблиц.",
                    )
            )
            Note(
                tr(
                    "For a picture, choose one paragraph or slide and enter the picture number starting at 1. Auto or Hybrid shares just that image with Vision.",
                    "Для рисунка выберите один абзац или слайд и укажите номер рисунка с 1. В Auto или Hybrid модель с Vision получит только этот рисунок.",
                )
            )
        } else if (expanded && editable && pdf) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Note(tr("Allowed pages", "Разрешённые страницы"))
                    Field(
                        range,
                        change,
                        Modifier.fillMaxWidth(),
                        tr("Auto, 7,90 or 2-5", "Авто, 7,90 или 2-5"),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Note(tr("One page as an image", "Одна страница как изображение"))
                    Field(
                        imagePage,
                        changeImage,
                        Modifier.fillMaxWidth(),
                        tr("Auto or page number", "Авто или номер страницы"),
                    )
                }
            }
            Note(
                tr(
                    "Auto uses the question for diagrams. Check the pages and picture before sending.",
                    "Для схем режим «Авто» учитывает вопрос. Перед отправкой проверьте номера страниц и изображение.",
                )
            )
        } else if (expanded && editable)
            Field(
                range,
                change,
                Modifier.fillMaxWidth(),
                tr("Lines 2-12 or a PDF page", "Строки 2-12 или номер страницы PDF"),
            )
        else if (range.isNotBlank() || imagePage.isNotBlank())
            Note(
                listOfNotNull(
                        range.takeIf { it.isNotBlank() },
                        imagePage
                            .takeIf { it.isNotBlank() }
                            ?.let { tr("Image · ", "Изображение · ") + it },
                    )
                    .joinToString(" · ")
            )
        if (item != null && data == null && item.error != action.problem)
            Note(item.error, color = c.warn)
        if (data != null) {
            Note(
                data.mode().title() +
                    " · " +
                    data.reason() +
                    " · " +
                    data.address() +
                    " · " +
                    data.bytes() +
                    tr(" bytes", " байт")
            )
            if (data.partial())
                Note(
                    tr("Only part of the content is available", "Доступна только часть данных"),
                    color = c.warn,
                )
            Note(
                tr("Read locally", "Прочитано локально") +
                    " · " +
                    (if (submitted) tr("Transmission attempted", "Попытка передачи")
                    else tr("Not sent", "Не отправлено")) +
                    " · " +
                    (if (acknowledged) tr("Reply received", "Ответ получен")
                    else tr("No receipt", "Нет подтверждения")) +
                    tr(" · Answer coverage unknown", " · Охват ответа неизвестен")
            )
            val pages =
                remember(data) {
                    val selected = data.pages()
                    (listOf(data.visualPage()) + selected.take(3) + selected.takeLast(1))
                        .filter { it > 0 }
                        .distinct()
                }
            if (pages.isNotEmpty() && !action.busy && !action.saving) {
                if (action.started)
                    Note(
                        tr(
                            "Opening the original closes this analysis. Save your summary first.",
                            "При переходе к оригиналу анализ закроется. Сначала сохраните итог.",
                        )
                    )
                WrapRow {
                    pages.forEach { page ->
                        Action(tr("Open p. ", "Открыть стр. ") + page, Look.SOFT, small = true) {
                            action.inspect(data, page)
                        }
                    }
                }
            }
            if (data.image()) {
                val picture = remember(data) { data.picture().toComposeImageBitmap() }
                Image(picture, name, Modifier.fillMaxWidth().heightIn(max = 210.dp))
            }
            if (data.preview().isNotEmpty()) {
                Action(
                    if (shown) tr("Hide", "Скрыть") else tr("Show source", "Показать источник"),
                    Look.QUIET,
                    small = true,
                ) {
                    shown = !shown
                }
                if (shown) SourceText(data.preview())
            }
        }
    }
}
