// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import yuphy.desktop.application.FolderRules
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel
import yuphy.engine.file.FileIndex
import yuphy.engine.file.SkippedFolders
import yuphy.engine.git.Git

/** Git decides which paths are ignored, including rules inherited from outside a subproject. */
internal class SearchPaths(
    private val base: Path,
    private val dataDir: Path,
    private val git: Git,
    private val cancel: Cancel,
    private val enabled: Boolean = true,
) {
    constructor(
        scope: ProjectScope,
        cancel: Cancel,
    ) : this(scope.base, scope.dataDir, Git(scope.services), cancel, scope.gitEnabled)

    fun files(): Sequence<Path> {
        cancel.check()
        if (!enabled) return FolderRules(base).files(cancel).asSequence()
        if (generateSequence(base) { it.parent }.any { Files.exists(it.resolve(".git")) })
            return listed(emptyMap())

        // An ordinary folder without ignore rules can be searched without Git installed.
        val paths = ArrayList<Path>()
        var rules = false
        FileIndex.walk(base, cancel) { file ->
            rules = file.fileName.toString() == ".gitignore"
            paths.add(file)
            !rules
        }
        if (!rules) return paths.asSequence()

        // Give Git an empty repository outside the user's folder to interpret nested .gitignore
        // files. Only ls-files runs over the project. No paths or contents are added to an index.
        val empty = Files.createTempDirectory("project-search-")
        try {
            val repository = mapOf("GIT_DIR" to empty.toString())
            runGit(empty, repository, "init", "-q", "--bare", "--template=", ".")
            return listed(repository + ("GIT_WORK_TREE" to base.toString()))
        } finally {
            empty.toFile().deleteRecursively()
        }
    }

    private fun listed(environment: Map<String, String>): Sequence<Path> {
        // With a nonexistent index even tracked paths are checked against current ignore rules.
        val index = dataDir.resolve("search-${UUID.randomUUID()}.index")
        val result =
            runGit(
                base,
                environment +
                    mapOf("GIT_INDEX_FILE" to index.toString(), "GIT_NO_LAZY_FETCH" to "1"),
                "ls-files",
                "--others",
                "--exclude-standard",
                "-z",
                *SkippedFolders.NAMES.map { "--exclude=$it/" }.toTypedArray(),
                "--",
                ".",
            )
        return result
            .splitToSequence('\u0000')
            .filter { it.isNotEmpty() && !it.endsWith('/') }
            .map { base.resolve(it) }
    }

    private fun runGit(
        directory: Path,
        environment: Map<String, String>,
        vararg arguments: String,
    ): String {
        val result =
            try {
                git.rawCancellable(directory, environment, null, cancel, *arguments)
            } catch (e: IOException) {
                throw IOException(unavailable(), e)
            }
        if (!result.ok()) throw IOException(unavailable())
        return result.text()
    }

    private fun unavailable() =
        tr(
            "Could not check ignored files. Check that Git is installed and try again.",
            "Не удалось проверить исключения. Проверьте, установлен ли Git, и повторите поиск.",
        )
}
