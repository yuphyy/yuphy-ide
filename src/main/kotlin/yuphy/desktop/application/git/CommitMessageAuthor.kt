// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.bb.BbOneShot
import yuphy.desktop.common.tr
import yuphy.engine.commit.CommitWriter
import yuphy.engine.commit.FileChange
import yuphy.engine.common.Cancel
import yuphy.engine.git.GitStyle

/** Asks the model from the settings, or an agent of bb, for a message for a commit. */
internal class CommitMessageAuthor(private val app: AppServices, private val base: Path) {
    fun write(
        style: GitStyle,
        branch: String,
        number: String,
        changes: List<FileChange>,
        cancel: Cancel,
    ): String {
        val settings = app.settings.value
        val author = settings.writer()
        check(!base.startsWith(app.taskRoot) || settings.bb.none { it.id == author.place }) {
            tr("bb is unavailable in task worktrees", "bb недоступен в рабочем дереве задачи")
        }
        val server = settings.bb.firstOrNull { it.id == author.place && it.ready }
        if (server != null) {
            val question =
                BbOneShot(
                    app,
                    server.with(author.model, app.bbModels?.quick(server, author.model) ?: ""),
                    tr("Message for a commit", "Сообщение коммита"),
                    cancel,
                )
            return CommitWriter.write(app, question::ask, style, base, branch, number, changes)
        }
        val model =
            if (author.model.isEmpty()) app.connection(author.place)
            else app.connection(author.place, author.model)
        return CommitWriter.write(app, model, style, base, branch, number, changes, cancel)
    }
}
