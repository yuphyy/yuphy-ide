// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import yuphy.desktop.common.tr

internal fun missingRepository(error: String) =
    error.lineSequence().any { it.startsWith("fatal: not a git repository (", ignoreCase = true) }

internal enum class GitReadiness {
    READY,
    MISSING,
    UNBORN,
    UNAVAILABLE;

    fun description() =
        when (this) {
            MISSING -> tr("This folder is not a git repository.", "Эта папка не git-репозиторий.")
            UNBORN ->
                tr(
                    "Create the first commit before starting a task.",
                    "Создайте первый коммит перед запуском задачи.",
                )
            UNAVAILABLE ->
                tr(
                    "Could not check Git. Check the installation and repository permissions.",
                    "Не удалось проверить Git. Проверьте установку и доступ к репозиторию.",
                )
            READY -> tr("Local base available", "Локальная база доступна")
        }
}

internal class MissingRepository : java.io.IOException(GitReadiness.MISSING.description())
