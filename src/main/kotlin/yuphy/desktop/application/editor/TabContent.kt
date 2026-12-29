// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.port.EditRestriction
import yuphy.desktop.application.port.PreviewVersion
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.text.DiffBlock
import yuphy.desktop.domain.text.DocumentRows
import yuphy.desktop.domain.text.Highlight
import yuphy.desktop.domain.text.Piece
import yuphy.engine.change.FileJournal
import yuphy.engine.document.FileText
import yuphy.engine.file.Diff
import yuphy.engine.file.TextFile

/** What a file looks like: lines with their colored pieces, or a [note] instead of them. */
class TabContent(
    val text: String?,
    val rows: List<Diff.Row>,
    val pieces: List<List<Piece>>,
    val note: String?,
    val blocks: List<DiffBlock> = emptyList(),
) {
    internal var editSource: EditSource? = null
        private set

    internal var restriction: EditRestriction? = null
        private set

    internal var blocksAvailable = false
        private set

    internal var outdated = false
        private set

    private var version: PreviewVersion? = null

    companion object {
        /** Stands for a version that is not text. */
        const val BINARY = "\u0000"
        internal const val MAX_TEXT = 4_000_000L
        internal const val MAX_DOCUMENT = 60_000_000L

        private fun note(text: String) = TabContent(null, emptyList(), emptyList(), text)

        private fun notText() =
            note(
                tr(
                    "This is not a text file. No preview is available.",
                    "Это не текстовый файл. Предпросмотр недоступен.",
                )
            )

        /** The preview and its scroll state belong to this particular content object. */
        internal fun refresh(file: Path, project: ProjectScope, previous: TabContent?): TabContent {
            if (!DocumentRows.hasPreview(file.fileName.toString())) return read(file, null, project)
            val version = project.services.editorStorage.previewVersion(file)
            if (version != null && previous != null && version == previous.version) return previous
            return read(file, null, project).also { it.version = version }
        }

        /** Reads a file; with [before] it is compared with this version. Slow. */
        fun read(
            file: Path,
            before: String?,
            project: ProjectScope? = null,
            journal: FileJournal.SavedChange? = null,
        ): TabContent {
            val exists = Files.isRegularFile(file)
            if (!exists && before == null)
                return note(tr("There is no such file any more.", "Этого файла больше нет."))
            val name = file.fileName.toString()
            val document = DocumentRows.isDocument(name)
            if (exists && before == null && !document && DocumentRows.hasPreview(name))
                return notText()
            if (exists && Files.size(file) > if (document) MAX_DOCUMENT else MAX_TEXT)
                return note(
                    tr(
                        "The file is too big to show here.",
                        "Файл слишком большой, чтобы показать его здесь.",
                    )
                )
            if (
                exists &&
                    !document &&
                    (before == null || journal != null) &&
                    project != null &&
                    !project.talk
            ) {
                val bytes = Files.readAllBytes(file)
                val format = TextFile.decode(bytes) ?: return notText()
                return present(name, before, format.text()).also {
                    if (before == null) {
                        it.restriction = EditSource.restriction(project, file, bytes, format)
                        if (it.restriction == null)
                            it.editSource =
                                EditSource(
                                    bytes,
                                    format,
                                    FileJournal.previousEdit(
                                        project.dataDir,
                                        file,
                                        bytes,
                                        MAX_TEXT.toInt(),
                                    ),
                                )
                    } else if (journal != null) {
                        it.outdated = !journal.matches(bytes)
                        it.blocksAvailable =
                            !it.outdated &&
                                it.blocks.isNotEmpty() &&
                                !DocumentRows.hasPreview(name) &&
                                !bytes.contains(0) &&
                                project.services.editorStorage.writable(project.base, file)
                    }
                }
            }
            val text =
                try {
                    if (exists) FileText.read(file) else ""
                } catch (e: IOException) {
                    if (!document) throw e
                    return note(
                        tr("The document cannot be read: ", "Документ не читается: ") + e.message
                    )
                }
            return if (text == null) notText() else present(name, before, text)
        }

        fun compare(name: String, before: String, after: String): TabContent =
            if (BINARY in before || BINARY in after) notText() else present(name, before, after)

        /** Keep the already computed comparison when a block decision succeeds. */
        internal fun remaining(name: String, before: String, after: String): TabContent? {
            if (before == after) return null
            return compare(name, before, after)
                .takeIf { it.blocks.isNotEmpty() }
                ?.also { it.blocksAvailable = true }
        }

        private fun present(name: String, before: String?, text: String): TabContent {
            val now = text.replace("\r\n", "\n")
            val source =
                if (before == null)
                    now.split('\n').mapIndexed { i, line -> Diff.Row(' ', i + 1, i + 1, line) }
                else Diff.rows(before.replace("\r\n", "\n"), now)
            val blocks = if (before == null) emptyList() else DiffBlock.group(source)
            val rows = display(name, source)
            val same = before != null && blocks.isEmpty()
            return TabContent(
                text,
                rows,
                color(name, rows, compared = before != null),
                if (same) tr("No differences.", "Отличий нет.") else null,
                if (source.size == rows.size) blocks
                else DocumentRows.wrappedBlocks(blocks, source.size, rows),
            )
        }

        private fun display(name: String, plain: List<Diff.Row>): List<Diff.Row> {
            val lines = if (DocumentRows.isDocument(name)) DocumentRows.rows(name, plain) else plain
            return lines.map {
                if ('\t' in it.text())
                    Diff.Row(it.kind(), it.before(), it.after(), it.text().replace("\t", "    "))
                else it
            }
        }

        /**
         * Both versions are colored on their own: a removed line must not open a comment in the new
         * one.
         */
        private fun color(
            name: String,
            rows: List<Diff.Row>,
            compared: Boolean,
        ): List<List<Piece>> {
            val file = name.substringAfterLast('/')
            val language = if ('.' in file) file.substringAfterLast('.') else file
            fun version(without: Char) =
                Highlight.lines(rows.filter { it.kind() != without }.map { it.text() }, language)
                    .iterator()
            val now = version(without = '-')
            val old = if (compared) version(without = '+') else null
            return rows.map { row ->
                val before = if (row.kind() != '+') old?.next() else null
                if (row.kind() == '-') before!! else now.next()
            }
        }
    }
}
