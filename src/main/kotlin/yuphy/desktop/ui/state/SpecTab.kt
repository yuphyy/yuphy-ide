// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import yuphy.desktop.common.tr

internal enum class SpecTab {
    OVERVIEW,
    EDITOR,
    CONTEXT,
    SKILLS,
    RUN,
    CHECKS,
    REVIEW,
    HISTORY;

    fun label() =
        when (this) {
            OVERVIEW -> tr("Overview", "Обзор")
            EDITOR -> tr("Specification", "ТЗ")
            CONTEXT -> tr("Context", "Контекст")
            SKILLS -> tr("Skills", "Навыки")
            RUN -> tr("Execution", "Исполнение")
            CHECKS -> tr("Acceptance", "Приёмка")
            REVIEW -> tr("Review", "Ревью")
            HISTORY -> tr("History", "История")
        }
}

internal enum class Entry {
    WORDS,
    FORM,
    MARKDOWN,
}
