// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.tr
import yuphy.engine.change.FileJournal
import yuphy.engine.file.Diff
import yuphy.engine.file.TextFile

/** Runs off the UI thread. Acceptance advances the baseline, only rollback writes the project. */
internal class BlockReview(
    private val scope: ProjectScope,
    private val directory: Path,
    private val original: FileJournal.SavedChange,
) {
    private val pending = original.pending()
    private val file = original.file()
    private val storage = scope.services.editorStorage

    class Result(val remaining: TabContent?, val kept: Boolean, val sizes: Diff.Result?)

    fun decide(tab: Tab.Compare, content: TabContent, index: Int, accept: Boolean): Result {
        if (scope.taskId != null) yuphy.engine.file.TaskFiles.check(scope.base, file)
        val block = content.blocks[index]
        if (tab.journal != pending || tab.file != file || !content.blocksAvailable) changed()
        val baseline = pending.before() ?: changed()
        val disk = current()
        val old = TextFile.decode(baseline) ?: changed()
        val now = TextFile.decode(disk) ?: changed()
        if (old.text() != tab.before || now.text() != content.text) changed()
        if (old.charset() != now.charset() || baseline.contains(0) || disk.contains(0))
            throw IOException(
                tr(
                    "The file encoding changed. Review the whole file.",
                    "Кодировка изменилась. Проверьте файл целиком.",
                )
            )
        val next =
            if (accept) splice(baseline, block.before, disk, block.after)
            else splice(disk, block.after, baseline, block.before)
        if (next.size > TabContent.MAX_TEXT)
            throw IOException(
                tr(
                    "The file would exceed 4 MB. Review the whole file.",
                    "Файл превысит 4 МБ. Проверьте файл целиком.",
                )
            )
        val updated = TextFile.decode(next) ?: changed()
        if (accept) {
            val remaining = TabContent.remaining(tab.name, updated.text(), now.text())
            current()
            if (remaining != null) original.acceptBlock(next)
            return Result(remaining, true, null)
        }
        val remaining = TabContent.remaining(tab.name, old.text(), updated.text())
        return replace(disk, next, updated.text(), remaining)
    }

    /** Revert all still-pending blocks without discarding earlier decisions. */
    fun revertRemaining(): Result? {
        if (pending === original) return null
        val baseline = pending.before() ?: changed()
        val disk = current()
        return replace(disk, baseline, TextFile.decode(baseline)?.text() ?: changed(), null)
    }

    private fun current(): ByteArray {
        if (!storage.writable(scope.base, file)) changed()
        val bytes =
            Files.newInputStream(file, NOFOLLOW_LINKS).use {
                it.readNBytes(TabContent.MAX_TEXT.toInt() + 1)
            }
        if (bytes.size > TabContent.MAX_TEXT || !original.matches(bytes)) changed()
        return bytes
    }

    private fun replace(
        disk: ByteArray,
        replacement: ByteArray,
        text: String,
        remaining: TabContent?,
    ): Result {
        val sizes = Diff.of(original.beforeText(), text, 1)
        if (storage.replace(scope.base, scope.dataDir, file, disk, replacement) != null) changed()
        original.revertedBlock(directory, replacement)
        return Result(remaining, pending !== original, sizes)
    }

    private fun changed(): Nothing =
        throw IOException(
            tr(
                "The file changed. Check the refreshed comparison.",
                "Файл изменился. Проверьте обновлённое сравнение.",
            )
        )

    companion object {
        // Display rows expand tabs and normalize line endings. Slice the original bytes instead.
        internal fun splice(
            target: ByteArray,
            remove: IntRange,
            source: ByteArray,
            insert: IntRange,
        ): ByteArray {
            val targetEnd = start(target, remove.last + 1)
            val sourceEnd = start(source, insert.last + 1)
            val tail =
                targetEnd == target.size &&
                    sourceEnd == source.size &&
                    (remove.isEmpty() && target.lastOrNull() != '\n'.code.toByte() ||
                        insert.isEmpty() && source.lastOrNull() != '\n'.code.toByte())
            val from = start(target, remove.first, tail)
            val donor = start(source, insert.first, tail)
            val length = sourceEnd - donor
            val out = ByteArray(from + length + target.size - targetEnd)
            target.copyInto(out, 0, 0, from)
            source.copyInto(out, from, donor, sourceEnd)
            target.copyInto(out, from + length, targetEnd)
            return out
        }

        // Appending a line to an unterminated file also adds the preceding line break.
        private fun start(bytes: ByteArray, line: Int, includeBreak: Boolean = false): Int {
            var index =
                if (
                    bytes.size >= 3 &&
                        bytes[0] == 0xef.toByte() &&
                        bytes[1] == 0xbb.toByte() &&
                        bytes[2] == 0xbf.toByte()
                )
                    3
                else 0
            var number = 1
            while (number < line && index < bytes.size) {
                if (bytes[index++] == '\n'.code.toByte()) number++
            }
            if (includeBreak && index > 0 && bytes[index - 1] == '\n'.code.toByte()) {
                index--
                if (index > 0 && bytes[index - 1] == '\r'.code.toByte()) index--
            }
            return index
        }
    }
}
