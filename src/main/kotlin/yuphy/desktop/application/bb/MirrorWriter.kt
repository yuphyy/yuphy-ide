// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonArray
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import yuphy.desktop.application.ChangeRecorder
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.domain.bb.RemoteFile
import yuphy.engine.common.Secrecy

internal interface MirrorContents {
    fun contents(tree: String): Map<String, String>

    fun blobs(ids: List<String>): Map<String, ByteArray>

    fun join(mine: ByteArray, old: ByteArray, theirs: ByteArray): ByteArray?
}

/**
 * Puts the changes of the agent into the files of the project, past the ones the user has changed
 * meanwhile.
 */
internal class MirrorWriter(
    private val base: Path,
    private val store: MirrorContents,
    private val recorder: ChangeRecorder,
) {
    private val held = ArrayList<RemoteFile>()
    private val skipped = ArrayList<String>()

    /**
     * What came back. [held] are files that were changed on both sides, [skipped] are the ones that
     * were not taken for another reason, [notes] tell what was done with git.
     */
    class Result(
        val edited: JsonArray,
        val held: List<RemoteFile>,
        val skipped: List<String>,
        val changed: Int,
        val notes: List<String> = emptyList(),
    )

    /** @param now the tree of the files as they are here now */
    fun apply(changes: List<MirrorStore.Entry>, now: String): Result {
        val mine = store.contents(now)
        val blobs =
            store.blobs(
                changes.filter { !it.deleted }.map { it.new } +
                    changes.mapNotNull { mine[it.path] } +
                    changes.map { it.old }
            )
        for (e in changes) {
            val target = target(e.path)
            if (
                target == null || e.mode == LINK || e.mode == MODULE || Secrecy.isSecretFile(e.path)
            )
                skipped.add(e.path)
            else if (e.deleted) delete(e, target, mine[e.path])
            else change(e, target, mine[e.path], blobs)
        }
        return Result(recorder.save(), held, skipped, changes.size)
    }

    private fun hold(e: MirrorStore.Entry) {
        held.add(
            RemoteFile().also {
                it.path = e.path
                it.blob = if (e.deleted) "" else e.new
                it.deleted = e.deleted
            }
        )
    }

    private fun delete(e: MirrorStore.Entry, target: Path, mine: String?) {
        if (mine == null && !Files.isRegularFile(target)) return
        if (mine != e.old) return hold(e)
        recorder.remember(target)
        Files.delete(target)
    }

    private fun change(
        e: MirrorStore.Entry,
        target: Path,
        mine: String?,
        blobs: Map<String, ByteArray>,
    ) {
        if (mine == e.new) return
        val new = blobs[e.new] ?: return
        when {
            // git here does not look at this file: it may be somebody's secret
            mine == null && Files.isRegularFile(target) -> skipped.add(e.path)
            // the user has deleted what the agent was changing
            mine == null && e.existed -> hold(e)
            mine == null || mine == e.old -> write(target, new, e.mode)
            else -> {
                val both =
                    store.join(
                        blobs[mine] ?: ByteArray(0),
                        if (e.existed) blobs[e.old] ?: ByteArray(0) else ByteArray(0),
                        new,
                    )
                if (both == null) hold(e) else write(target, both, e.mode)
            }
        }
    }

    /** Where a file of the copy belongs here, or null when it must not be written at all. */
    fun target(path: String): Path? {
        val parts = path.split('/')
        if (
            parts.any {
                it.isEmpty() ||
                    it == "." ||
                    it == ".." ||
                    it.trimEnd(' ', '.').equals(".git", true) ||
                    it.lowercase().startsWith("git~") ||
                    '\\' in it ||
                    ':' in it && WINDOWS
            }
        )
            return null
        val target = runCatching { base.resolve(path).normalize() }.getOrNull() ?: return null
        if (!target.startsWith(base) || Files.isSymbolicLink(target) || Files.isDirectory(target))
            return null
        // a folder may be a link that leads out of the project
        var up = target.parent
        while (!Files.exists(up)) up = up.parent ?: return null
        return if (up.toRealPath().startsWith(base.toRealPath())) target else null
    }

    fun write(target: Path, new: ByteArray, mode: String) {
        recorder.remember(target)
        val old = if (Files.isRegularFile(target)) Files.readAllBytes(target) else null
        Files.createDirectories(target.parent)
        val temp = target.resolveSibling(target.fileName.toString() + ".yuphy.tmp")
        Files.write(temp, ends(old, new))
        try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: IOException) {
            Files.deleteIfExists(temp)
            Files.write(target, ends(old, new)) // another program holds the file open
        }
        if (!WINDOWS) target.toFile().setExecutable(mode == EXECUTABLE)
    }

    companion object {
        const val PLAIN = "100644"
        private const val EXECUTABLE = "100755"
        private const val LINK = "120000"
        private const val MODULE = "160000"

        /** Git gives lines without \r; a file that had them here keeps them. */
        fun ends(old: ByteArray?, new: ByteArray): ByteArray {
            val cr = '\r'.code.toByte()
            val lf = '\n'.code.toByte()
            if (old == null || new.contains(cr) || new.contains(0) || old.contains(0)) return new
            val lines = old.count { it == lf }
            val windows = old.indices.count { old[it] == lf && it > 0 && old[it - 1] == cr }
            if (lines == 0 || windows * 2 < lines) return new
            val out = ByteArrayOutputStream(new.size + lines)
            for (b in new) {
                if (b == lf) out.write('\r'.code)
                out.write(b.toInt())
            }
            return out.toByteArray()
        }
    }
}
