// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.domain.text.DocumentRows
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.file.TextFile

internal data class ProjectMatch(
    val path: String,
    val line: Int,
    val preview: String,
    val highlight: IntRange,
)

internal class ProjectResults(val lines: List<ProjectMatch>, val more: Boolean)

/** A literal search of the text files the editor can display. One result per matching line. */
internal class ProjectSearch(private val scope: ProjectScope, private val cancel: Cancel) {
    fun find(query: String): ProjectResults {
        val found = ArrayList<ProjectMatch>()
        if (scope.talk || query.isBlank()) return ProjectResults(found, false)
        val root = scope.base.toRealPath()
        for (file in SearchPaths(scope, cancel).files()) {
            cancel.check()
            if (scope.disposed) break
            val text = read(file, root) ?: continue
            if (!text.contains(query, ignoreCase = true)) continue
            val path = scope.base.relativize(file).joinToString("/")
            val masker = Secrecy.Masker()
            for ((index, line) in text.splitToSequence('\n').withIndex()) {
                cancel.check()
                if (masker.mask(line) != line) continue
                val column = line.indexOf(query, ignoreCase = true)
                if (column < 0) continue
                if (found.size == MAX_RESULTS) return ProjectResults(found, true)
                found.add(match(path, index + 1, line, column, query.length))
            }
        }
        return ProjectResults(found, false)
    }

    private fun read(file: Path, root: Path): String? {
        val name = file.fileName.toString()
        if (Secrecy.isSecretFile(name) || DocumentRows.hasPreview(name)) return null
        return try {
            if (
                !Files.isRegularFile(file, NOFOLLOW_LINKS) ||
                    Files.size(file) > TabContent.MAX_TEXT ||
                    !file.toRealPath().startsWith(root)
            )
                return null
            val bytes =
                Files.newInputStream(file, NOFOLLOW_LINKS).use {
                    it.readNBytes(TabContent.MAX_TEXT.toInt() + 1)
                }
            if (bytes.size > TabContent.MAX_TEXT) return null
            // TextFile samples the beginning. Reject binary control bytes anywhere in a preview
            // source.
            if (bytes.any { it in 0..8 || it in 14..31 || it == 127.toByte() }) return null
            TextFile.decode(bytes)?.text()
        } catch (e: IOException) {
            // Files may disappear or become unreadable during a search. Keep the other results.
            null
        }
    }

    private fun match(
        path: String,
        line: Int,
        text: String,
        column: Int,
        length: Int,
    ): ProjectMatch {
        val indent = text.indexOfFirst { !it.isWhitespace() }.coerceIn(0, column)
        val start = maxOf(indent, column - BEFORE)
        val end = minOf(text.length, start + PREVIEW)
        val prefix = if (start > indent) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        val preview = prefix + text.substring(start, end).replace('\t', ' ') + suffix
        val from = prefix.length + column - start
        return ProjectMatch(
            path,
            line,
            preview,
            from until minOf(from + length, prefix.length + end - start),
        )
    }

    private companion object {
        const val MAX_RESULTS = 200
        const val BEFORE = 32
        const val PREVIEW = 120
    }
}
