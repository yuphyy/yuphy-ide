// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel
import yuphy.engine.file.FileIndex
import yuphy.engine.file.SkippedFolders

/** Local filtering for a workspace that has not opted into running Git. */
internal class FolderRules(private val base: Path) {
    private val root =
        generateSequence(base) { it.parent }
            .firstOrNull { Files.exists(it.resolve(".git"), NOFOLLOW_LINKS) } ?: base
    private val rules = mutableMapOf<Path, List<Rule>>()
    private val allowed = mutableMapOf<Path, Boolean>()
    private val exclude by lazy {
        val repository = root.resolve(".git")
        if (
            Files.exists(repository, NOFOLLOW_LINKS) &&
                !Files.isDirectory(repository, NOFOLLOW_LINKS)
        ) {
            // A linked checkout may inherit exclusions outside this folder.
            throw unavailable()
        }
        read(repository.resolve("info/exclude"))
    }

    fun files(cancel: Cancel): List<Path> {
        val files = ArrayList<Path>()
        FileIndex.walk(base, cancel) { file ->
            if (accept(file)) files.add(file)
            true
        }
        return files
    }

    fun accept(file: Path): Boolean {
        if (!file.startsWith(base) || file == base) return false
        return include(file, false)
    }

    private fun include(file: Path, folder: Boolean): Boolean {
        if (file == root) return true
        val name = file.fileName.toString()
        if (name.equals(".git", true) || name.lowercase() in SkippedFolders.NAMES) return false
        if (
            folder &&
                (Files.isSymbolicLink(file) || Files.exists(file.resolve(".git"), NOFOLLOW_LINKS))
        )
            return false
        if (!allowed.getOrPut(file.parent) { include(file.parent, true) }) return false
        var dir = file.parent
        while (true) {
            val local = rules.getOrPut(dir) { read(dir.resolve(".gitignore")) }
            val path = dir.relativize(file).joinToString("/")
            fun match(rule: Rule) =
                (!rule.directory || folder) &&
                    rule.pattern.matches(bytes(if (rule.anchored) path else name))
            local.lastOrNull(::match)?.let {
                return it.keep
            }
            if (dir == root) return exclude.lastOrNull(::match)?.keep ?: true
            dir = dir.parent
        }
    }

    private class Rule(
        val keep: Boolean,
        val directory: Boolean,
        val anchored: Boolean,
        val pattern: Regex,
    )

    private fun read(path: Path): List<Rule> {
        if (Files.notExists(path, NOFOLLOW_LINKS)) return emptyList()
        if (!Files.isRegularFile(path, NOFOLLOW_LINKS) || Files.size(path) > MAX_RULES)
            throw unavailable()
        val lines =
            try {
                Files.readAllLines(path)
            } catch (e: IOException) {
                throw unavailable()
            }
        return lines.mapNotNull { raw ->
            val line = raw.removePrefix("\uFEFF").trimEnd(' ')
            if (line.isEmpty() || line.startsWith('#')) return@mapNotNull null
            val keep = line.startsWith('!')
            val glob = line.removePrefix("!").removeSuffix("/")
            if (glob.isEmpty()) return@mapNotNull null
            Rule(
                keep,
                line.endsWith('/'),
                '/' in glob,
                pattern(bytes(glob.removePrefix("/")), keep),
            )
        }
    }

    // Wildcards such as ? in Git match one byte of the UTF-8 path.
    private fun bytes(value: String) = String(value.toByteArray(), Charsets.ISO_8859_1)

    private fun pattern(glob: String, keep: Boolean): Regex {
        // Reject unsupported constructs rather than guessing that a path is safe to send.
        if (
            glob.length > MAX_PATTERN ||
                glob.count { it == '*' } > MAX_STARS ||
                '[' in glob ||
                '\\' in glob ||
                '\u0000' in glob
        )
            throw unavailable()
        val result = StringBuilder()
        var i = 0
        while (i < glob.length) {
            when {
                glob.startsWith("**/", i) && (i == 0 || glob[i - 1] == '/') -> {
                    result.append("(?:.*/)?")
                    i += 3
                }
                glob.startsWith("/**", i) && i + 3 == glob.length -> {
                    result.append("/.*")
                    i += 3
                }
                glob[i] == '*' -> {
                    while (glob.getOrNull(i) == '*') i++
                    result.append("[^/]*")
                }
                glob[i] == '?' -> {
                    result.append("[^/]")
                    i++
                }
                else -> result.append(Regex.escape(glob[i++].toString()))
            }
        }
        val options = mutableSetOf(RegexOption.DOT_MATCHES_ALL)
        if (!keep) options.add(RegexOption.IGNORE_CASE)
        return Regex(result.toString(), options)
    }

    private fun unavailable() =
        IOException(
            tr(
                "Cannot safely check the ignore rules in this folder. Check .gitignore and the repository folder, or enable Git in Commit and retry.",
                "Не удалось безопасно проверить исключения. Проверьте .gitignore и папку репозитория или включите Git в разделе «Коммит» и повторите попытку.",
            )
        )

    private companion object {
        const val MAX_RULES = 1_000_000
        const val MAX_PATTERN = 1024
        const val MAX_STARS = 12
    }
}
