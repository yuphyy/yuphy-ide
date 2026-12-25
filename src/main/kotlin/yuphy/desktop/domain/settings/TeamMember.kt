// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.settings

import yuphy.desktop.common.tr
import yuphy.engine.api.Role

/** An agent that works for the one of a chat, see [Role]. */
data class TeamMember(
    val id: String = "",
    val name: String = "",
    val kind: String = Role.WORK,
    val purpose: String = "",
    /** Its own AGENTS.md. */
    val instructions: String = "",
    /** Id of the connection; empty: the model of the chat. */
    val connection: String = "",
    val model: String = "",
    val effort: String = "",
    val on: Boolean = true,
    val avatar: Int? = null,
) {
    companion object {
        fun preset(kind: String): TeamMember =
            when (kind) {
                Role.WORK ->
                    TeamMember(
                        Connection.newId(),
                        tr("Developer", "Исполнитель"),
                        kind,
                        tr(
                            "New features, corrections and tests that touch several files",
                            "Новые функции, исправления и тесты, которые затрагивают несколько файлов",
                        ),
                        tr(
                            "- Read the code you change and its tests first.\n- Keep the style of the project: names, structure, libraries. Add no new dependencies without need.\n- Write a test for new behavior. Do not weaken the old tests.",
                            "- Сначала прочитай код, который меняешь, и его тесты.\n- Держись стиля проекта: имена, структура, библиотеки. Новые зависимости без нужды не добавляй.\n- На новое поведение напиши тест. Старые тесты не ослабляй.",
                        ),
                    )
                Role.REVIEW ->
                    TeamMember(
                        Connection.newId(),
                        tr("Reviewer", "Ревьюер"),
                        kind,
                        "",
                        tr(
                            "- Check the edges: empty values, errors, a repeated call, several threads.\n- Check that a test really catches the error and does not just repeat the code.\n- Look closely at money, access rights, database queries and calls to other systems.",
                            "- Проверь границы: пустые значения, ошибки, повторный вызов, несколько потоков.\n- Проверь, что тест действительно ловит ошибку, а не повторяет код.\n- Внимательно смотри на деньги, права доступа, запросы к базе и вызовы других систем.",
                        ),
                    )
                else ->
                    TeamMember(
                        Connection.newId(),
                        tr("Scout", "Разведчик"),
                        Role.HELP,
                        tr(
                            "Finds where something is done in the project, collects facts from many files, answers questions about the code",
                            "Находит, где в проекте что-то сделано, собирает факты из многих файлов, отвечает на вопросы о коде",
                        ),
                        tr(
                            "- Begin with a search and read only the parts of files you need.\n- Tell what you saw in the code from what you suppose.",
                            "- Начинай с поиска и читай только нужные части файлов.\n- Отделяй то, что видел в коде, от предположений.",
                        ),
                    )
            }
    }
}
