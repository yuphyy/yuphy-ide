// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import yuphy.desktop.common.tr
import yuphy.engine.api.Access

/** Names of the access modes, from the weakest. */
fun accessName(access: Access): String =
    when (access) {
        Access.READ -> tr("Read only", "Только чтение")
        Access.EDIT -> tr("Edits, no commands", "Правки без команд")
        Access.FULL -> tr("Full access", "Полный доступ")
        Access.ASK -> tr("Asks before commands", "Команды с разрешения")
    }

/** The same for the narrow row under the composer. */
internal fun accessShort(access: Access): String =
    when (access) {
        Access.READ -> tr("Read only", "Только чтение")
        Access.EDIT -> tr("No commands", "Без команд")
        Access.FULL -> tr("Full access", "Полный доступ")
        Access.ASK -> tr("Asks first", "С разрешения")
    }

fun accessHint(access: Access): String =
    when (access) {
        Access.READ ->
            tr("Looks and answers, changes nothing", "Смотрит и отвечает, ничего не меняет")
        Access.EDIT ->
            tr(
                "Changes files of the project, runs nothing",
                "Меняет файлы проекта, ничего не запускает",
            )
        Access.FULL -> tr("Runs commands without asking", "Запускает команды без вопросов")
        Access.ASK -> tr("Asks before running each command", "Спрашивает перед каждой командой")
    }

internal fun modeName(mode: String): String =
    when (mode) {
        "accept-edits" ->
            tr("Edits files, asks about commands", "Правит файлы, о командах спрашивает")
        "auto" -> tr("Asks only about risky things", "Спрашивает только о рискованном")
        "full" -> tr("Asks nothing", "Ни о чём не спрашивает")
        else -> tr("As set in bb", "Как настроено в bb")
    }
