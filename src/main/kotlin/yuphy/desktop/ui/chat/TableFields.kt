// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.TableChoice
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.c
import yuphy.engine.document.office.TableRequest.Operation

@Composable
internal fun TableFields(
    name: String,
    file: String,
    value: TableChoice,
    result: String?,
    change: (TableChoice) -> Unit,
    calculate: () -> Unit,
) {
    val workbook = file.endsWith(".xlsx", true) || file.endsWith(".xlsm", true)
    val counting = value.operation != Operation.READ
    Column(
        Modifier.fillMaxWidth()
            .background(c.raise, round(9))
            .border(1.dp, c.line, round(9))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Label(name, weight = FontWeight.Medium, lines = 2)
        WrapRow {
            for (op in Operation.values()) Action(
                when (op) {
                    Operation.READ -> tr("Cells", "Ячейки")
                    Operation.SUM -> tr("Sum", "Сумма")
                    Operation.COMPARE -> tr("Compare totals", "Сравнить суммы")
                },
                if (value.operation == op) Look.MAIN else Look.OUTLINE,
                small = true,
            ) {
                change(value.copy(operation = op))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (workbook)
                Column(Modifier.weight(1f)) {
                    Note(tr("Visible sheet", "Видимый лист"))
                    Field(
                        value.sheet,
                        { change(value.copy(sheet = it)) },
                        Modifier.fillMaxWidth(),
                        tr("June", "Июнь"),
                    )
                }
            Column(Modifier.weight(1f)) {
                Note(tr("Cell range", "Диапазон"))
                Field(
                    value.range,
                    { change(value.copy(range = it)) },
                    Modifier.fillMaxWidth(),
                    when (value.operation) {
                        Operation.SUM -> "B2:B20"
                        Operation.COMPARE -> "B2:C20"
                        Operation.READ -> "A1:D20"
                    },
                    code = true,
                )
            }
            if (counting)
                Column(Modifier.weight(1f)) {
                    Note(tr("Unit", "Единица"))
                    Field(
                        value.unit,
                        { change(value.copy(unit = it)) },
                        Modifier.fillMaxWidth(),
                        tr("RUB, kg…", "RUB, кг…"),
                    )
                }
        }
        Tick(
            value.header,
            tr("First selected row contains headers", "Первая строка диапазона содержит заголовки"),
        ) {
            change(value.copy(header = it))
        }
        if (counting) {
            Note(
                if (value.operation == Operation.SUM)
                    tr(
                        "One numeric column. Blanks are skipped. Only the summary can be shared.",
                        "Один числовой столбец. Пропуски не учитываются. Передать можно только итог.",
                    )
                else
                    tr(
                        "Two adjacent columns in the same unit. Each total skips its own blanks.",
                        "Два соседних столбца в одной единице. В каждом отдельно пропускаются пустые ячейки.",
                    )
            )
            Action(
                tr("Calculate without a model", "Посчитать без модели"),
                Look.SOFT,
                small = true,
                enabled =
                    value.range.isNotBlank() &&
                        value.unit.isNotBlank() &&
                        (!workbook || value.sheet.isNotBlank()),
                onClick = calculate,
            )
        } else
            Note(
                if (workbook)
                    tr(
                        "Only visible cells in this range. Charts are not checked.",
                        "Только видимые ячейки диапазона. Диаграммы не проверяются.",
                    )
                else
                    tr(
                        "UTF-8. Rows follow records, including quoted line breaks.",
                        "UTF-8. Перенос внутри кавычек не начинает новую строку.",
                    )
            )
        if (result != null)
            Column(
                Modifier.fillMaxWidth().background(c.soft, round(7)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Label(
                    tr("IDE calculation · not sent", "Расчёт IDE · не отправлено"),
                    color = c.accent,
                    weight = FontWeight.Medium,
                )
                SelectionContainer { Label(result, lines = 12) }
            }
    }
}
