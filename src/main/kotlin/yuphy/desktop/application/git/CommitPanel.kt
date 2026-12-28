// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ScheduledFuture
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.Change
import yuphy.desktop.domain.git.WorkingTree
import yuphy.engine.commit.CommitCheck
import yuphy.engine.common.Cancel
import yuphy.engine.git.GitStyle
import yuphy.engine.llm.LlmException

/**
 * Uncommitted changes and the way from them to a commit.
 *
 * @param branchesBusy a branch is being changed now
 * @param read the state of the project was read anew
 * @param committed there is a new commit
 */
class CommitPanel(
    private val scope: ProjectScope,
    private val branchesBusy: () -> Boolean,
    private val read: () -> Unit,
    private val committed: () -> Unit,
) {
    private val app = scope.services
    private val reader = WorkingTreeReader(app, scope.base)
    private var reading: ScheduledFuture<*>? = null
    private var writing: Cancel? = null

    /** Null until it was read. */
    var tree: WorkingTree? = null
        private set

    private val unchecked = HashSet<String>()

    var message = ""
    /** Grows when the message is replaced by the program: the field must show it. */
    var messageVersion = 0
        private set

    var taskNumber = ""
    /** The template of the team needs a number of a task. */
    var asksTaskNumber = false
        private set

    /** What is being done now, or null. */
    var doing: String? = null
        private set

    var problem: String? = null
        private set

    var done: String? = null
        private set

    /** What the added lines should not have. */
    var findings: List<CommitCheck.Finding> = emptyList()
        private set

    // ------------------------------------------------------------- the files --

    val chosen: List<Change>
        get() = tree?.changes?.filter(::isChosen) ?: emptyList()

    fun isChosen(change: Change): Boolean = change.path !in unchecked

    fun choose(change: Change, on: Boolean) {
        if (doing != null) return
        if (on) unchecked.remove(change.path) else unchecked.add(change.path)
        forgetFindings()
    }

    /**
     * Puts the rules of the user into the project, for the whole team.
     *
     * @return null, or why the file could not be written
     */
    fun share(rules: GitStyle): String? =
        try {
            Files.writeString(scope.base.resolve(GitStyle.FILE), rules.toJson())
            null
        } catch (e: IOException) {
            e.message ?: ""
        } finally {
            refresh()
        }

    /** Many files may change at once: git is asked when they calm down. */
    fun refresh() {
        if (scope.talk) return
        reading?.cancel(false)
        reading =
            scope.later(CALM) {
                scope.background {
                    val now = reader.read()
                    scope.ui {
                        tree = now
                        read()
                        scope.changed()
                    }
                }
            }
    }

    /** What a file was in the last commit; null when it was not there. Slow. */
    fun committedText(change: Change): String? = reader.before(change)

    /** Everything on the branch is different now. */
    fun branchChanged() {
        checked = null
        findings = emptyList()
        done = null
        problem = null
        refresh()
    }

    // ----------------------------------------------------------- the message --

    /**
     * Writes a message by the template of the team. The first press may only ask for the number of
     * the task.
     */
    fun writeMessage() {
        val style =
            try {
                GitStyle.of(app.gitStyle(), scope.base)
            } catch (e: IOException) {
                return fail(e.message)
            }
        val branch = tree?.branch ?: ""
        val number = style.taskInBranch(branch).ifEmpty { taskNumber.trim() }
        if (style.needsTask() && number.isEmpty() && !asksTaskNumber) {
            asksTaskNumber = true // the second press goes on without a number
            return scope.changed()
        }
        asksTaskNumber = false
        val cancel = Cancel()
        act(tr("Writing the message…", "Пишу сообщение…"), cancel) { root, files ->
            val text =
                CommitMessageAuthor(app, scope.base)
                    .write(style, branch, number, reader.texts(root, files), cancel)
            scope.ui { replaceMessage(text) }
        }
    }

    private fun replaceMessage(text: String) {
        message = text
        messageVersion++
        scope.changed()
    }

    val canCancel: Boolean
        get() = writing != null

    fun cancelMessage() {
        writing?.cancel()
    }

    // ------------------------------------------------------------ the commit --

    private data class Review(
        val branch: String,
        val head: String,
        val files: List<Change>,
        val digests: List<String>,
    )

    private var checked: Review? = null
    internal val blocked
        get() = findings.any { it.blocks() }

    private fun CommitCheck.Finding.blocks() =
        when (kind()) {
            CommitCheck.Kind.SECRET,
            CommitCheck.Kind.SECRET_FILE,
            CommitCheck.Kind.CONFLICT -> true
            else -> false
        }

    private fun digest(file: Path): String {
        if (Files.isSymbolicLink(file)) return Files.readSymbolicLink(file).toString()
        if (!Files.isRegularFile(file)) return ""
        val hash = java.security.MessageDigest.getInstance("SHA-256")
        Files.newInputStream(file, java.nio.file.LinkOption.NOFOLLOW_LINKS).use { stream ->
            val buffer = ByteArray(65536)
            while (true) {
                val size = stream.read(buffer)
                if (size < 0) break
                hash.update(buffer, 0, size)
            }
        }
        return java.util.HexFormat.of().formatHex(hash.digest())
    }

    fun commit(anyway: Boolean = false) {
        val text = message.trim()
        if (text.isEmpty()) return fail(tr("Write a message first.", "Сначала напишите сообщение."))
        val branch = tree?.branch ?: return
        val approved = if (anyway && !blocked) checked else null
        val stale =
            tr(
                "The selection or files changed. Review again.",
                "Изменились файлы или выбор. Проверьте ещё раз.",
            )
        act(tr("Checking and committing…", "Проверяю и делаю коммит…"), null) { root, files ->
            val now = reader.read()
            if (
                now.root != root ||
                    now.branch != branch ||
                    !now.changes.containsAll(files) ||
                    (now.going != null && files != now.changes)
            ) {
                scope.ui {
                    forgetFindings()
                    refresh()
                    fail(stale)
                }
                return@act
            }
            fun snapshot() =
                Review(
                    branch,
                    reader.head(root),
                    files,
                    files.map { digest(root.resolve(it.path)) },
                )
            val before = snapshot()
            val found = CommitCheck.find(reader.texts(root, files))
            val changed = approved != null && approved != before
            val allowed =
                if (anyway) approved == before && found.none { it.blocks() } else found.isEmpty()
            if (!allowed) {
                scope.ui {
                    if (chosen == files && tree?.branch == branch) {
                        findings = found
                        checked = before.takeIf { found.isNotEmpty() }
                    }
                    if (changed || found.isEmpty()) fail(stale)
                }
                return@act
            }
            if (before != snapshot() || reader.read().branch != branch) {
                scope.ui {
                    forgetFindings()
                    refresh()
                    fail(stale)
                }
                return@act
            }
            val trouble = reader.commit(root, files, text)
            val id = if (trouble == null) reader.head(root).take(8) else ""
            scope.ui { finishCommit(text, trouble, id) }
        }
    }

    private fun finishCommit(text: String, trouble: String?, id: String) {
        if (trouble == null) {
            forgetFindings()
            if (message.trim() == text) replaceMessage("")
            done =
                tr("Commit created locally", "Коммит создан локально") +
                    if (id.isEmpty()) "" else " · $id"
            committed()
        } else {
            problem = trouble
        }
        refresh()
    }

    fun forgetFindings() {
        checked = null
        findings = emptyList()
        scope.changed()
    }

    // ----------------------------------------------------------------- rest --

    private fun fail(why: String?) {
        problem = why
        scope.changed()
    }

    /** Works with the chosen files in the background, one thing at a time. */
    private fun act(
        what: String,
        cancel: Cancel?,
        work: (root: Path, files: List<Change>) -> Unit,
    ) {
        val root = tree?.root ?: return
        val files = chosen
        done = null
        if (branchesBusy())
            return fail(tr("Wait: a branch is being changed.", "Подождите: идёт работа с веткой."))
        if (files.isEmpty())
            return fail(tr("Choose at least one file.", "Отметьте хотя бы один файл."))
        problem = null
        if (doing != null) return scope.changed()
        doing = what
        writing = cancel
        scope.changed()
        scope.background(::fail) {
            try {
                work(root, files)
            } catch (e: LlmException) {
                throw IOException(e.message)
            } catch (e: Cancel.Cancelled) {
                // stopped by the user
            } finally {
                scope.ui {
                    doing = null
                    writing = null
                    scope.changed()
                }
            }
        }
    }

    private companion object {
        /** Milliseconds without a change. */
        const val CALM = 250L
    }
}
