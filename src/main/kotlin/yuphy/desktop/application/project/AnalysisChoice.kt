// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import yuphy.desktop.domain.chat.Attachment
import yuphy.engine.agent.AnalysisSource
import yuphy.engine.agent.EvidencePlan
import yuphy.engine.document.office.TableRequest
import yuphy.engine.llm.MaterialRoute

internal data class TableChoice(
    val sheet: String = "",
    val range: String = "",
    val operation: TableRequest.Operation = TableRequest.Operation.READ,
    val header: Boolean = false,
    val unit: String = "",
) {
    fun request() = TableRequest(sheet, range, header, operation, unit)
}

internal data class AnalysisChoice(
    val mode: MaterialRoute.Mode = MaterialRoute.Mode.ASSISTED,
    val ranges: Map<Int, String> = emptyMap(),
    val imagePages: Map<Int, String> = emptyMap(),
    val attempts: String = "",
    val tools: Boolean = false,
    val fallback: Boolean = false,
    val once: Boolean = false,
    val strict: Boolean = true,
    val json: Boolean = false,
    val format: EvidencePlan.Format = EvidencePlan.Format.AUTO,
    val skill: String? = null,
    val tables: Map<Int, TableChoice> = emptyMap(),
) {
    fun range(index: Int, file: Attachment): Pair<Int, Int>? {
        val text = ranges[index]?.trim().orEmpty()
        if (text.isEmpty()) return file.from to file.to
        val start = text.substringBefore('-').toIntOrNull() ?: return null
        val end = text.substringAfter('-').toIntOrNull() ?: return null
        if (start < 1 || start > end || file.from > 0 && (start < file.from || end > file.to))
            return null
        return start to end
    }
}

internal class AnalysisItem(
    val name: String,
    val source: AnalysisSource? = null,
    val error: String = "",
)
