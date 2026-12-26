// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.io.IOException
import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.git.Change
import yuphy.desktop.domain.git.WorkingTree
import yuphy.engine.git.Git

/** The keys are paths from the repository root. Chat IDs never leave the UI thread. */
internal data class WorkFiles(val paths: Set<String>, val chats: Map<String, Set<String>>) {
    companion object {
        fun current(tree: WorkingTree?, base: Path, chats: List<Chat>): WorkFiles {
            if (tree == null || !tree.repository) return WorkFiles(emptySet(), emptyMap())
            val paths = names(tree.changes).toMutableSet()
            val byChat = mutableMapOf<String, MutableSet<String>>()
            for (chat in chats) for (edit in chat.pendingChanges) {
                val file =
                    runCatching { base.resolve(edit.abs.ifBlank { edit.path }).normalize() }
                        .getOrNull() ?: continue
                if (!file.startsWith(tree.root) || file == tree.root) continue
                val path = tree.root.relativize(file).joinToString("/")
                paths.add(path)
                byChat.getOrPut(path) { linkedSetOf() }.add(chat.id)
            }
            return WorkFiles(paths, byChat)
        }

        fun names(changes: List<Change>): Set<String> = buildSet {
            for (change in changes) {
                add(change.path)
                change.old?.let { add(it) }
            }
        }
    }
}

/** Ask only for paths, using the same first-parent comparison as the details of a merge. */
internal class CommitOverlaps(private val scope: ProjectScope) {
    @Volatile private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    fun find(
        hashes: List<String>,
        paths: Set<String>,
        failure: (String) -> Unit,
        result: (Map<String, Set<String>>) -> Unit,
    ) {
        scope.background({ if (!cancelled) failure(it) }) {
            val matches = read(hashes, paths)
            scope.ui { if (!cancelled) result(matches) }
        }
    }

    internal fun read(hashes: List<String>, paths: Set<String>): Map<String, Set<String>> {
        if (paths.isEmpty()) return emptyMap()
        val matches = linkedMapOf<String, Set<String>>()
        val git = Git(scope.services)
        for (batch in hashes.chunked(BATCH)) {
            if (cancelled) break
            require(batch.all { HASH.matches(it) })
            // Read literal names from git. Neither paths nor user input become options or
            // pathspecs.
            val out =
                git.raw(
                    scope.base,
                    mapOf("GIT_NO_LAZY_FETCH" to "1"),
                    null,
                    "log",
                    "--no-walk=unsorted",
                    "--diff-merges=first-parent",
                    "--root",
                    "--no-renames",
                    "--no-ext-diff",
                    "--no-textconv",
                    "--no-show-signature",
                    "--name-only",
                    "-z",
                    "--format=%x00%H",
                    *batch.toTypedArray(),
                    "--",
                )
            if (out.code() != 0) throw IOException(unavailable())
            parse(out.text(), batch.toSet(), paths, matches)
        }
        return matches
    }

    private fun parse(
        text: String,
        expected: Set<String>,
        paths: Set<String>,
        matches: MutableMap<String, Set<String>>,
    ) {
        // A name cannot contain NUL. A double NUL therefore always starts another commit,
        // including after a commit that changed no files.
        val seen = hashSetOf<String>()
        for (record in text.removePrefix("\u0000").splitToSequence("\u0000\u0000")) {
            val hash = record.substringBefore('\u0000')
            if (hash !in expected || !seen.add(hash)) throw IOException(unavailable())
            val files = record.substringAfter('\u0000', "").removePrefix("\n")
            val common = matching(names(files), paths)
            if (common.isNotEmpty()) matches[hash] = common
        }
        if (seen != expected) throw IOException(unavailable())
    }

    private fun unavailable() =
        tr(
            "Git couldn't read the changed paths. Refresh the history and try again.",
            "Git не смог прочитать список файлов. Обновите историю и повторите попытку.",
        )

    companion object {
        /** Both history and task diffs use --no-renames -z, preserving both sides verbatim. */
        fun names(output: String) = output.splitToSequence('\u0000').filter { it.isNotEmpty() }

        fun matching(candidates: Sequence<String>, paths: Set<String>) =
            candidates.filterTo(linkedSetOf()) { it in paths }

        private const val BATCH = 80
        private val HASH = Regex("[0-9a-f]{40}([0-9a-f]{24})?")
    }
}
