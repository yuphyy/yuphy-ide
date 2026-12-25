// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.Gson
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.security.MessageDigest
import java.util.Base64
import java.util.HexFormat
import yuphy.desktop.application.ChangeRecorder
import yuphy.desktop.application.FolderRules
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbTask
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy

/** A file-only exchange. The saved manifest lets a resumed answer detect concurrent edits. */
internal class FileMirror(private val base: Path, private val cache: Path) : MirrorContents {

    private fun blob(id: String): Path {
        if (!ID.matches(id)) throw invalid()
        return cache.resolve(id)
    }

    private fun keep(bytes: ByteArray): String {
        val id =
            PREFIX + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
        val file = blob(id)
        if (!Files.exists(file)) {
            Files.createDirectories(cache)
            val temp = Files.createTempFile(cache, "copy", ".tmp")
            try {
                Files.write(temp, bytes)
                Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temp)
            }
        }
        return id
    }

    fun read(id: String) = Files.readAllBytes(blob(id))

    override fun contents(tree: String): Map<String, String> =
        Gson()
            .fromJson(String(read(tree), Charsets.UTF_8), com.google.gson.JsonObject::class.java)
            .entrySet()
            .associate { it.key to it.value.asString }

    override fun blobs(ids: List<String>) =
        ids.distinct().filter { it.startsWith(PREFIX) }.associateWith(::read)

    // Keep both versions for review when local edits overlap. Git merge-file is off too.
    override fun join(mine: ByteArray, old: ByteArray, theirs: ByteArray): ByteArray? = null

    fun snapshot(): MirrorStore.Shot {
        val left = ArrayList<String>()
        val files = sortedMapOf<String, String>()
        var total = 0L
        val root = base.toRealPath()
        for (file in FolderRules(base).files(Cancel())) {
            val name = base.relativize(file).joinToString("/")
            if (!safe(name) || Files.size(file) > MAX_FILE) {
                left.add(name)
                continue
            }
            if (!file.toRealPath().startsWith(root)) continue
            val bytes =
                Files.newInputStream(file, NOFOLLOW_LINKS).use { it.readNBytes(MAX_FILE + 1) }
            if (bytes.size > MAX_FILE) throw tooLarge()
            total += bytes.size
            if (total > MAX_TOTAL || files.size >= MAX_FILES) throw tooLarge()
            files[name] = keep(bytes)
        }
        val tree = keep(Gson().toJson(files).toByteArray())
        return MirrorStore.Shot(tree, tree, "", "", left, files.size, total)
    }

    fun payload(shot: MirrorStore.Shot): ByteArray {
        val output = ByteArrayOutputStream()
        val encoder = Base64.getEncoder()
        val current = FolderRules(base)
        for ((name, id) in contents(shot.tree)) {
            if (!safe(name) || !current.accept(base.resolve(name))) throw invalid()
            output.write(encoder.encode(name.toByteArray()))
            output.write(':'.code)
            output.write(if (Files.isExecutable(base.resolve(name))) 'x'.code else 'f'.code)
            output.write(':'.code)
            output.write(encoder.encode(read(id)))
            output.write('\n'.code)
        }
        return output.toByteArray()
    }

    private fun safe(path: String) =
        path.isNotEmpty() &&
            '\\' !in path &&
            ':' !in path &&
            path.none { it.isISOControl() } &&
            !Secrecy.isSecretFile(path) &&
            path.split('/').none {
                it.isEmpty() ||
                    it == "." ||
                    it == ".." ||
                    it.trimEnd(' ', '.').equals(".git", true) ||
                    it.lowercase().startsWith("git~")
            }

    fun collect(
        client: BbClient,
        task: BbTask,
        apply: Boolean,
        recorder: ChangeRecorder,
    ): MirrorWriter.Result {
        val out = client.script(FileTransfer.collect, task)
        if (!out.ok) throw invalid()
        val previous = contents(task.now)
        val rules = FolderRules(base)
        val remote = mutableMapOf<String, String>()
        val modes = mutableMapOf<String, String>()
        var total = 0L
        var offset = 0
        fun field(): String {
            val end = out.bytes.nextIndexOf(0, offset)
            if (end < 0) throw invalid()
            val value = String(out.bytes, offset, end - offset, Charsets.UTF_8)
            offset = end + 1
            return value
        }
        while (true) {
            val path = field()
            if (path.isEmpty()) break
            if (!path.startsWith("./") || remote.size >= MAX_FILES) throw invalid()
            val name = path.removePrefix("./")
            val mode = field()
            val data = field()
            if (!safe(name) || !rules.accept(base.resolve(name))) continue
            if (name in remote || '\uFFFD' in name) throw invalid()
            if (mode !in listOf("x", "f") || data.length > MAX_FILE * 2) throw invalid()
            val bytes =
                try {
                    Base64.getDecoder().decode(data.replace("\n", "").replace("\r", ""))
                } catch (e: IllegalArgumentException) {
                    throw invalid()
                }
            total += bytes.size
            if (bytes.size > MAX_FILE || total > MAX_TOTAL) throw tooLarge()
            remote[name] = keep(bytes)
            modes[name] = if (mode == "x") "100755" else MirrorWriter.PLAIN
        }
        if (offset != out.bytes.size) throw invalid()
        val changes =
            (previous.keys + remote.keys).mapNotNull { name ->
                val old = previous[name]
                val new = remote[name]
                if (old == new || !safe(name) || !rules.accept(base.resolve(name))) null
                else
                    MirrorStore.Entry(
                        name,
                        old ?: "",
                        new ?: "",
                        modes[name] ?: MirrorWriter.PLAIN,
                        if (new == null) 'D' else if (old == null) 'A' else 'M',
                    )
            }
        if (!apply || changes.isEmpty())
            return MirrorWriter.Result(
                com.google.gson.JsonArray(),
                emptyList(),
                emptyList(),
                changes.size,
            )
        return MirrorWriter(base, this, recorder).apply(changes, snapshot().tree)
    }

    fun near(task: BbTask, recorder: ChangeRecorder): MirrorWriter.Result {
        val before = contents(task.now)
        val after = contents(snapshot().tree)
        val changed = (before.keys + after.keys).filter { before[it] != after[it] }
        val writer = MirrorWriter(base, this, recorder)
        for (name in changed) {
            val file = writer.target(name) ?: continue
            recorder.remember(file, before[name]?.let(::read))
        }
        return MirrorWriter.Result(recorder.save(), emptyList(), emptyList(), changed.size)
    }

    private fun tooLarge() =
        BbException(
            tr(
                "This folder is too large for a file copy. Open a smaller subfolder or exclude generated files in .gitignore.",
                "Папка слишком велика для копии. Откройте подпапку проекта или исключите результаты сборки в .gitignore.",
            )
        )

    private fun invalid() =
        BbException(
            tr(
                "Could not verify the files returned by bb. Check the task in bb and free space on both computers before retrying.",
                "Не удалось проверить файлы из bb. Откройте задачу в bb и проверьте свободное место на обоих компьютерах перед повтором.",
            )
        )

    companion object {
        const val PREFIX = "file-"
        private val ID = Regex("file-[0-9a-f]{64}")
        const val MAX_FILE = 20_000_000
        private const val MAX_TOTAL = 60_000_000
        private const val MAX_FILES = 60_000
    }
}
