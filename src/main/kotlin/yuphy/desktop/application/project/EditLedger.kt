// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.util.UUID
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.engine.api.Access
import yuphy.engine.change.FileJournal
import yuphy.engine.common.Cancel
import yuphy.engine.file.TaskFiles

internal enum class EditState {
    UNTOUCHED,
    CHANGED,
    RESTORED,
    CONFLICT;

    fun label() =
        when (this) {
            UNTOUCHED -> tr("Unchanged", "Без изменений")
            CHANGED -> tr("Applied", "Записано")
            RESTORED -> tr("Restored", "Восстановлено")
            CONFLICT -> tr("Check current version", "Нужна проверка")
        }
}

internal data class EditRecord(
    val original: FileStamp,
    val expected: String,
    val installed: String = "",
    val restored: String = "",
)

internal data class EditReceipt(
    val id: String,
    val base: EditBase,
    val criterion: String,
    val records: List<EditRecord>,
)

internal class EditReport(
    val receipt: EditReceipt,
    val states: Map<String, EditState>,
    val message: String? = null,
) {
    val canUndo
        get() = EditState.CHANGED in states.values
}

internal class EditPiece(val source: SourceImage, val result: ByteArray, val diff: String)

internal enum class EditBoundary {
    BACKUP,
    PREPARED,
    INSTALL,
    WRITTEN,
    UNDO,
}

/**
 * An attempt is recoverable before its first rename. Never infer success from the manifest alone.
 */
internal class EditLedger(
    private val app: AppServices,
    private val task: WorkTask,
    private val cancel: Cancel,
    private val current: () -> Boolean,
    private val observe: (EditBoundary, Int) -> Unit = { _, _ -> },
) {
    private val tree = EditTree(app, task, cancel)
    // DesktopServices pins the real home when it creates the worktree root. Resolve only
    // that prefix (macOS /var, Windows short names), never a link inside private storage.
    private val home = app.taskRoot.parent
    private val privateRoot =
        home
            .resolve(app.home.relativize(app.dataDir()))
            .resolve(app.projects.describe(task.origin).key())
    private val folder = privateRoot.resolve("code-undo").resolve(task.id)
    private val latest = folder.resolve("latest.json")
    private val gson = Gson()
    private val busy
        get() =
            tr(
                "Another edit is active. Check again.",
                "Выполняется другая правка. Повторите проверку.",
            )

    private val interrupted
        get() =
            tr(
                "Stopped. Check each file before undoing. Nothing will retry automatically.",
                "Остановлено. Проверьте каждый файл перед откатом. Автоматического повтора не будет.",
            )

    private fun checkFolder() {
        check(
            app.home.toRealPath() == home &&
                TaskFiles.safe(home, privateRoot) &&
                UUID.fromString(task.id).toString() == task.id &&
                TaskFiles.safe(privateRoot, folder) &&
                TaskFiles.safe(privateRoot, latest)
        ) {
            staleEdit
        }
    }

    private fun checkCurrent() {
        cancel.check()
        check(current()) { staleEdit }
    }

    internal fun <T> exclusive(action: () -> T): T {
        checkCurrent()
        checkFolder()
        Files.createDirectories(folder)
        checkFolder()
        val lock = folder.resolve("edit.lock")
        FileChannel.open(lock, CREATE, WRITE, NOFOLLOW_LINKS).use { channel ->
            val acquired =
                try {
                    channel.tryLock()
                } catch (_: java.nio.channels.OverlappingFileLockException) {
                    null
                }
            checkNotNull(acquired) { busy }
                .use {
                    return action()
                }
        }
    }

    private fun attempt(id: String): Path {
        check(UUID.fromString(id).toString() == id) { staleEdit }
        val destination = folder.resolve(id)
        check(TaskFiles.safe(privateRoot, destination)) { staleEdit }
        return destination
    }

    private fun checkpoint(receipt: EditReceipt) {
        checkFolder()
        // A hard stop may leave a partial file. Never reuse a previous writer's temporary name.
        val pending = Files.createTempFile(folder, "receipt-", ".tmp")
        try {
            Files.writeString(pending, gson.toJson(receipt), WRITE, NOFOLLOW_LINKS)
            Files.move(pending, latest, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(pending)
        }
    }

    fun inspect(): EditReport? {
        checkFolder()
        if (Files.notExists(latest, NOFOLLOW_LINKS)) return null
        check(Files.isRegularFile(latest, NOFOLLOW_LINKS) && Files.size(latest) <= 64000) {
            staleEdit
        }
        val value = gson.fromJson(Files.readString(latest), EditReceipt::class.java)
        check(
            value.base.task == task.id &&
                value.records.size in 1..3 &&
                value.records.map { it.original.path }.distinct().size == value.records.size
        ) {
            staleEdit
        }
        return report(value)
    }

    private fun report(receipt: EditReceipt, problem: String? = null): EditReport {
        val fresh = EditTree(app, task, Cancel())
        val states =
            receipt.records.associate { record ->
                val old = record.original
                val now = runCatching { fresh.image(old.path).stamp }.getOrNull()
                val state =
                    when {
                        now == null || now.parent != old.parent -> EditState.CONFLICT
                        now == old -> EditState.UNTOUCHED
                        now.id == record.installed && now.digest == record.expected ->
                            EditState.CHANGED
                        now.id == record.restored && now.digest == old.digest -> EditState.RESTORED
                        else -> EditState.CONFLICT
                    }
                old.path to state
            }
        return EditReport(receipt, states, problem)
    }

    fun install(
        base: EditBase,
        criterion: String,
        pieces: List<EditPiece>,
        access: Access,
        previous: EditReceipt? = null,
    ): EditReport = exclusive {
        check(
            pieces.size in 1..3 && pieces.map { it.source.stamp.id }.distinct().size == pieces.size
        ) {
            outsideBlock
        }
        // Only the exact version installed by the immediately preceding single-file step may be
        // dirty.
        val continuing = previous != null
        if (previous != null) {
            val before = previous.records.single()
            val current = inspect()
            check(
                previous.base == base &&
                    previous.criterion == criterion &&
                    current?.receipt == previous &&
                    current.states.values.single() == EditState.CHANGED &&
                    pieces.single().source.stamp ==
                        before.original.copy(id = before.installed, digest = before.expected)
            ) {
                staleEdit
            }
        }
        fun verifySet(receipt: EditReceipt, access: Access, count: Int) =
            verifySet(receipt, access, count, continuing)
        val id = UUID.randomUUID().toString()
        val directory = attempt(id)
        val rows = pieces.map { EditRecord(it.source.stamp, byteVersion(it.result)) }
        var receipt = EditReceipt(id, base, criterion, rows)
        checkCurrent()
        verifySet(receipt, access, 0)
        Files.createDirectory(directory)
        for ((i, piece) in pieces.withIndex()) {
            checkCurrent()
            observe(EditBoundary.BACKUP, i)
            val file = task.dir.resolve(piece.source.stamp.path)
            FileJournal.rememberEdit(directory, file, piece.source.bytes, piece.result)
            check(original(receipt, rows[i], piece.result).contentEquals(piece.source.bytes)) {
                staleEdit
            }
        }
        fun backups() {
            for ((i, piece) in pieces.withIndex()) {
                check(
                    byteVersion(piece.result) == rows[i].expected &&
                        byteVersion(piece.source.bytes) == rows[i].original.digest
                ) {
                    staleEdit
                }
                check(original(receipt, rows[i], piece.result).contentEquals(piece.source.bytes)) {
                    staleEdit
                }
            }
        }
        observe(EditBoundary.PREPARED, 0)
        backups()
        verifySet(receipt, access, 0)
        checkpoint(receipt)
        try {
            for ((i, piece) in pieces.withIndex()) {
                val old = piece.source
                verifySet(receipt, access, i)
                val changed =
                    tree.storage.replaceChecked(
                        task.dir,
                        task.dir.resolve(old.stamp.path),
                        old.bytes,
                        piece.result,
                        attempt(id),
                    ) { temporary ->
                        val ready = tree.identity(temporary)
                        receipt = receipt.updated(i, rows[i].copy(installed = ready))
                        checkpoint(receipt)
                        observe(EditBoundary.INSTALL, i)
                        verifySet(receipt, access, i)
                        backups()
                        check(
                            ready == tree.identity(temporary) &&
                                byteVersion(tree.read(temporary)) == rows[i].expected
                        ) {
                            staleEdit
                        }
                        checkCurrent()
                    }
                check(changed == null) { staleEdit }
                observe(EditBoundary.WRITTEN, i)
                verifySet(receipt, access, i + 1)
            }
            report(receipt)
        } catch (_: Exception) {
            report(receipt, interrupted)
        }
    }

    private fun EditReceipt.updated(index: Int, record: EditRecord) =
        copy(records = records.toMutableList().also { it[index] = record })

    private fun verifySet(receipt: EditReceipt, access: Access, count: Int, continuing: Boolean) {
        checkCurrent()
        val paths = receipt.records.map { it.original.path }
        tree.verify(receipt.base, access, paths.take(if (continuing) 1 else count).toSet())
        tree.tracked(paths)
        for ((i, record) in receipt.records.withIndex()) {
            val old = record.original
            val expected =
                if (i < count) old.copy(id = record.installed, digest = record.expected) else old
            check(tree.image(old.path).stamp == expected) { staleEdit }
        }
        checkCurrent()
    }

    private fun original(receipt: EditReceipt, record: EditRecord, after: ByteArray): ByteArray {
        val file = task.dir.resolve(record.original.path)
        val directory = attempt(receipt.id)
        check(TaskFiles.safe(privateRoot, directory.resolve("editor-undo"))) { staleEdit }
        val bytes = FileJournal.previousEdit(directory, file, after, TabContent.MAX_TEXT.toInt())
        check(bytes != null && byteVersion(bytes) == record.original.digest) { staleEdit }
        return bytes
    }

    /** Explicit, one-attempt compensation in reverse order. Foreign versions are never restored. */
    fun undo(shown: EditReport, access: Access): EditReport = exclusive {
        check(access.mayEdit()) { cannotWrite }
        var receipt = shown.receipt
        val actual = inspect()
        check(actual?.receipt == receipt && actual.states == shown.states && shown.canUndo) {
            staleEdit
        }
        try {
            for (i in receipt.records.indices.reversed()) {
                val row = receipt.records[i]
                val path = row.original.path
                if (shown.states[path] != EditState.CHANGED) continue
                val expected = row.original.copy(id = row.installed, digest = row.expected)
                fun verify(): ByteArray {
                    checkCurrent()
                    tree.verify(receipt.base, access, shown.states.keys)
                    tree.tracked(listOf(path))
                    val now = tree.image(path)
                    check(now.stamp == expected) { staleEdit }
                    return now.bytes
                }
                val now = verify()
                val before = original(receipt, row, now)
                val change =
                    tree.storage.replaceChecked(
                        task.dir,
                        task.dir.resolve(path),
                        now,
                        before,
                        attempt(receipt.id),
                    ) { temp ->
                        val ready = tree.identity(temp)
                        receipt = receipt.updated(i, row.copy(restored = ready))
                        checkpoint(receipt)
                        observe(EditBoundary.UNDO, i)
                        verify()
                        check(
                            tree.identity(temp) == ready &&
                                byteVersion(tree.read(temp)) == row.original.digest
                        ) {
                            staleEdit
                        }
                        checkCurrent()
                    }
                check(change == null && report(receipt).states[path] == EditState.RESTORED) {
                    staleEdit
                }
            }
            report(receipt)
        } catch (_: Exception) {
            report(receipt, interrupted)
        }
    }
}
