// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.runtime.Composable
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Secrecy

@Composable
internal fun TrialHistoryWindow(history: List<TrialReceipt>) {
    Card(c.line) {
        Note(
            if (history.isEmpty()) tr("No earlier trials.", "Ранних проверок нет.")
            else
                tr(
                    "Last 20 attempts. Past results cannot authorize acceptance.",
                    "Последние 20 попыток. Прошлые результаты не дают разрешения на приёмку.",
                )
        )
        for (receipt in history) {
            Divider()
            val decision =
                if (receipt.state == TrialState.READY) tr("Not accepted", "Не принято")
                else receipt.state.label()
            Label(receipt.time.take(19).replace('T', ' ') + " UTC    ·    " + decision)
            Note(
                Secrecy.mask(
                    receipt.sources.joinToString(" + ") { it.take(10) } +
                        " → " +
                        receipt.target.take(10) +
                        "    ·    " +
                        (receipt.commit?.take(12) ?: "—")
                )
            )
            if (receipt.results.isNotEmpty()) {
                Note(
                    if (receipt.verified) tr("Checks passed", "Проверки прошли")
                    else tr("Checks not verified", "Проверки не подтверждены")
                )
                for ((index, item) in receipt.results.withIndex()) {
                    val status =
                        when (item) {
                            "RUNNING" -> tr("Interrupted", "Прервано")
                            "EXITED" -> TrialCheckState.ERROR.label()
                            else ->
                                TrialCheckState.entries.firstOrNull { it.name == item }?.label()
                                    ?: item.toIntOrNull()?.toString()
                                    ?: "?"
                        }
                    val label = Secrecy.mask(receipt.labels?.getOrNull(index).orEmpty())
                    Note((index + 1).toString() + "   " + label + "   ·   " + status)
                }
            }
        }
    }
}
