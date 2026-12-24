// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbTask
import yuphy.engine.git.Git

/**
 * Repeats in the repository of the user what the agent has done with git in its copy: a new branch
 * and commits. The files are here already, so nothing in the folder changes.
 */
internal class MirrorHistory(
    app: AppServices,
    private val base: Path,
    private val store: MirrorStore,
    /** Its own index of git lies here: what the user has prepared for a commit is not touched. */
    dir: Path,
) {
    private val git = Git(app)
    private val index = mapOf("GIT_INDEX_FILE" to dir.resolve("commit.index").toString())

    /**
     * What the agent has left in its copy: the branch it stands on, and its last commit when there
     * are new ones.
     */
    class Left(val branch: String, val commit: String)

    /** @param complete everything the agent has done is here; [notes] are for the user */
    class Result(val notes: List<String>, val complete: Boolean)

    /**
     * @param now the files and the repository as they are here now
     * @param kept files of the agent that were not taken
     */
    fun repeat(left: Left, task: BbTask, now: MirrorStore.Shot, kept: Set<String>): Result {
        val branch = left.branch.takeIf { it.isNotEmpty() && it != store.branchName(task.begun) }
        val commits =
            if (left.commit.isEmpty()) emptyList() else store.commits(task.head, left.commit)
        if (store.root == null || branch == null && commits.isEmpty())
            return Result(emptyList(), true)
        if (now.branch != task.begun || now.head != task.head)
            return Result(
                listOf(
                    tr(
                        "The branch or its commits have changed here meanwhile, so what the agent did with git was not repeated.",
                        "Ветка или коммиты здесь тем временем изменились, поэтому действия агента с git не повторены.",
                    )
                ),
                false,
            )
        val notes = ArrayList<String>()
        val problem =
            branch?.let { begin(it, notes) }
                ?: commits.firstNotNullOfOrNull { add(it, kept, notes) }
        if (commits.isNotEmpty()) git.run(base, "update-index", "-q", "--refresh")
        if (problem != null) notes.add(problem)
        return Result(notes, problem == null)
    }

    /** Returns what went wrong, or null. */
    private fun begin(branch: String, notes: MutableList<String>): String? {
        if (store.branchName(branch) != branch)
            return tr("Not a name of a branch: ", "Это не имя ветки: ") + branch
        if (git.run(base, "show-ref", "--verify", "--quiet", "refs/heads/$branch").ok())
            return tr(
                "The agent has begun the branch $branch in its copy, but there is one with this name here. Switch to it yourself if you need it.",
                "Агент начал в своей копии ветку $branch, но такая здесь уже есть. Если нужно, переключитесь на неё сами.",
            )
        val made = git.run(base, "checkout", "-q", "-b", branch)
        if (!made.ok()) return made.text().trim()
        notes.add(tr("New branch: ", "Новая ветка: ") + branch)
        return null
    }

    /** Makes the same commit here, with the name and the hooks of the user. */
    private fun add(commit: String, kept: Set<String>, notes: MutableList<String>): String? {
        val message = store.message(commit)
        val subject = message.lines().first()
        val changes = store.changes("$commit^", commit)
        if (changes.any { it.path in kept })
            return tr(
                "The commit “$subject” was not repeated: some of its files were not taken.",
                "Коммит «$subject» не повторён: взяты не все его файлы.",
            )
        val contents = store.blobs(changes.filter { !it.deleted }.map { it.new })
        val list =
            changes
                .joinToString("") { e ->
                    val file = store.inside + e.path
                    if (e.deleted) "0 ${"0".repeat(e.old.length)}\t$file\u0000"
                    else "${e.mode} ${keep(contents.getValue(e.new))}\t$file\u0000"
                }
                .toByteArray()
        val born = git.run(base, "rev-parse", "-q", "--verify", "HEAD").ok()
        git.raw(base, index, null, "read-tree", if (born) "HEAD" else "--empty")
        git.raw(base, index, list, "update-index", "-z", "--index-info")
        val made = git.raw(base, index, message.toByteArray(), "commit", "-q", "-F", "-")
        if (!made.ok())
            return tr(
                "The commit “$subject” was not repeated: ",
                "Коммит «$subject» не повторён: ",
            ) + (made.err() + "\n" + made.text()).trim().take(400)
        git.raw(base, emptyMap(), list, "update-index", "-z", "--index-info")
        notes.add(tr("New commit: ", "Новый коммит: ") + subject)
        return null
    }

    /** Puts a content into the repository of the user and returns its id. */
    private fun keep(content: ByteArray): String =
        git.raw(base, emptyMap(), content, "hash-object", "-w", "--stdin").text().trim()
}
