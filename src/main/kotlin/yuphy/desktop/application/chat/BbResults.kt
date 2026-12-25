// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import com.google.gson.Gson
import java.nio.file.Files
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.bb.BbWorkFiles
import yuphy.desktop.application.bb.ProjectMirror
import yuphy.desktop.application.editor.EditorTabs
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.application.git.Branches
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.RemoteFile
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.EditedFile
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.git.GitSource
import yuphy.engine.document.FileText

/**
 * What agents of bb have left: branches on their computer and files that were changed on both
 * sides.
 */
class BbResults(
    private val scope: ProjectScope,
    private val chats: Conversations,
    private val branches: Branches,
    private val editor: EditorTabs,
    private val filesChanged: () -> Unit,
) {
    private val app = scope.services

    /** What is being taken from bb now, or what came of it. */
    var taken: BbTask? = null
        private set

    private fun serverOf(task: BbTask): BbServer? =
        app.settings.value.bb.firstOrNull { it.id == task.server }

    /** The page of the task in bb itself. */
    fun page(task: BbTask): String? = serverOf(task)?.page(task.project, task.thread)

    /** Brings the work from the computer of bb into a branch here. */
    private fun enableGit() =
        scope.flash(tr("Enable Git in Commit first.", "Сначала включите Git в разделе «Коммит»."))

    fun take(task: BbTask) {
        if (!scope.gitEnabled) return enableGit()
        val server =
            serverOf(task)
                ?: return scope.flash(
                    tr(
                        "This server of bb is not in the settings any more.",
                        "Этого сервера bb больше нет в настройках.",
                    )
                )
        taken = task
        val commit = task.commit
        val remote = branches.current?.upstream?.substringBefore('/')?.ifEmpty { null } ?: "origin"
        val source = {
            if (commit.isEmpty()) GitSource(emptyList(), remote, "refs/heads/" + task.branch)
            else app.bb.connect(server).use { it.source(task) }
        }
        branches.sync.bring(nameFor(task), source) { got ->
            task.local = got
            task.taken = commit
            chats.save()
            scope.changed()
        }
    }

    private fun nameFor(task: BbTask) =
        task.local.ifEmpty {
            if (task.branch.startsWith("bb/")) task.branch else "bb/" + task.thread
        }

    fun compare(task: BbTask, file: RemoteFile) =
        if (!scope.gitEnabled) enableGit()
        else
            scope.background {
                val server = serverOf(task) ?: return@background
                val (before, after) =
                    app.bb.connect(server).use { BbWorkFiles.texts(it, task, file) }
                scope.ui { editor.show(Tab.Versions(file.path, task.commit, before, after)) }
            }

    // ------------------------------------------- files changed on both sides --

    private fun mirror(task: BbTask): ProjectMirror? =
        serverOf(task)?.let { ProjectMirror(app, scope.project, it) }

    /** Shows our version and the one of the agent. */
    fun compareHeld(task: BbTask, file: RemoteFile) =
        scope.background {
            val here = scope.base.resolve(file.path)
            val before =
                if (Files.isRegularFile(here)) FileText.read(here) ?: TabContent.BINARY else ""
            val after = String(mirror(task)?.theirs(file) ?: return@background, Charsets.UTF_8)
            scope.ui {
                editor.show(Tab.Versions(file.path, task.now, before.replace("\r\n", "\n"), after))
            }
        }

    /** The version of the agent goes into the project instead of the one here. */
    fun useTheirs(chat: Chat, answer: Message, file: RemoteFile) =
        scope.background {
            val task = answer.bbTask ?: return@background
            val edited = mirror(task)?.prefer(chat.id, file) ?: return@background
            scope.ui {
                task.files.remove(file)
                edited.mapTo(answer.edited) { Gson().fromJson(it, EditedFile::class.java) }
                chats.save()
                filesChanged()
                scope.changed()
            }
        }

    fun keepOurs(answer: Message, file: RemoteFile) {
        answer.bbTask?.files?.remove(file)
        chats.save()
        scope.changed()
    }
}
