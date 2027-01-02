// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.GsonBuilder
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.time.Instant
import java.util.UUID
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.spec.fingerprint
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.desktop.domain.spec.*
import yuphy.engine.file.TaskFiles

internal val flowChanged
    get() =
        tr(
            "Workflow changed. Reopen it and check the history.",
            "Процесс изменился. Откройте его заново и сверьте историю.",
        )

// Compare and replace under a cross-process lock before handing any effect to an executor.
internal class FlowStore(app: AppServices, owner: Path) {
    private val home = app.taskRoot.parent
    val project = app.projects.describe(owner.toRealPath()).key()
    private val dir =
        home.resolve(app.home.relativize(app.dataDir())).resolve(project).resolve("workflows")
    private val current = dir.resolve("current.json")
    private val gson = GsonBuilder().serializeNulls().create()

    private data class Record(val run: FlowRun, val digest: String)

    init {
        check(app.home.toRealPath() == home && TaskFiles.safe(home, dir)) { flowChanged }
    }

    private fun <T> locked(work: () -> T): T {
        check(TaskFiles.safe(home, dir)) { flowChanged }
        Files.createDirectories(dir)
        val name = dir.resolve("writing.lock")
        check(TaskFiles.safe(home, name)) { flowChanged }
        return FileChannel.open(name, CREATE, WRITE, NOFOLLOW_LINKS).use { file ->
            checkNotNull(file.tryLock()) { flowChanged }.use { work() }
        }
    }

    private fun read(): FlowRun? {
        if (Files.notExists(current, NOFOLLOW_LINKS)) return null
        check(TaskFiles.safe(home, current) && Files.size(current) <= 1_048_576) { flowChanged }
        return try {
            val entry = gson.fromJson(Files.readString(current), Record::class.java)
            check(fingerprint(entry.run) == entry.digest)
            entry.run.also { validate(it) }
        } catch (error: Exception) {
            throw IllegalStateException(
                tr(
                    "Cannot read the workflow journal. Check the file.",
                    "Не удалось прочитать журнал процесса. Проверьте файл.",
                ),
                error,
            )
        }
    }

    private fun validate(run: FlowRun) {
        run.graph.validate()
        require(run.graph.project == project && UUID.fromString(run.id).toString() == run.id)
        require(run.events.size <= 500)
        for (event in run.events) {
            if (event.step != 0) run.graph.step(event.step)
            require(event.reason in FlowReason.entries && event.phase in FlowPhase.entries)
            Instant.parse(event.time)
        }
    }

    private fun write(path: Path, run: FlowRun) {
        validate(run)
        check(TaskFiles.safe(home, path)) { flowChanged }
        writeAtomically(path, gson.toJson(Record(run, fingerprint(run))))
    }

    fun load(): FlowRun? = if (Files.notExists(current, NOFOLLOW_LINKS)) null else locked { read() }

    fun save(before: FlowRun?, next: FlowRun): FlowRun = locked {
        check(read() == before) { flowChanged }
        if (before != null && next.id != before.id) {
            check(before.closed && next.events.isEmpty()) { flowChanged }
            write(dir.resolve(before.id + ".json"), before)
        } else if (before != null) {
            check(
                before.graph == next.graph && next.events.take(before.events.size) == before.events
            ) {
                flowChanged
            }
        }
        write(current, next)
        next
    }
}
