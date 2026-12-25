// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import yuphy.desktop.common.tr

internal fun recoveryHint(error: String): String? {
    val reason = error.lowercase()
    return when {
        "pathspec '.'" in reason ->
            tr(
                "An empty folder is fine. Retry the request. If you want a first commit, create a file and select it in Commit.",
                "В пустой папке можно работать. Повторите запрос. Для первого коммита создайте файл и выберите его в разделе «Коммит».",
            )
        "pathspec" in reason ->
            tr(
                "Check the file name and its path relative to the project. If you renamed the file, use its new path.",
                "Проверьте имя файла и путь от папки проекта. Если файл переименован, укажите новый путь.",
            )
        "index.lock" in reason ->
            tr(
                "Wait for the other Git operation to finish. Close any open commit editor and retry.",
                "Дождитесь завершения другой операции Git. Закройте открытый редактор коммита и повторите попытку.",
            )
        "not a git repository" in reason ->
            tr(
                "Open the repository folder. For a new repository, run git init in its terminal first.",
                "Откройте папку репозитория. Если создаёте новый, выполните git init в его терминале.",
            )
        "no space left" in reason || "disk full" in reason ->
            tr(
                "Check free disk space on your computer and the bb server.",
                "Проверьте свободное место на компьютере и сервере bb.",
            )
        "permission denied" in reason || "access is denied" in reason ->
            tr(
                "Check the account and its access to the named file or server.",
                "Проверьте учётную запись и её доступ к указанному файлу или серверу.",
            )
        "connection refused" in reason || "timed out" in reason || "connection reset" in reason ->
            tr(
                "Check the connection and server address in Settings. If the task is still running in bb, continue it here.",
                "Проверьте подключение и адрес сервера в настройках. Если задача ещё выполняется в bb, продолжите её здесь.",
            )
        else -> null
    }
}
