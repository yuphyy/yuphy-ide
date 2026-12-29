// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.time.Instant
import java.util.Timer
import java.util.TimerTask
import java.util.UUID
import java.util.concurrent.Semaphore
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.bb.BbIdentity
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.port.BbConnector
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.desktop.domain.bb.BbServer
import yuphy.engine.common.Cancel

/** A record of an observation. A stored record alone never authorizes execution. */
internal data class BbBinding(
    val schema: Int,
    val task: String,
    val repository: String,
    val common: String,
    val path: String,
    val branch: String,
    val base: String,
    val head: String,
    val connection: String,
    val server: String,
    val host: String,
    val project: String,
    val environment: String,
    val folder: String,
    val distro: String,
    val source: String,
    val cli: String,
    val version: String,
    val checked: String,
)

internal class ChangedBinding(val candidate: BbBinding) :
    IllegalStateException(
        tr(
            "The previous workspace identity changed. Check the selection again.",
            "Привязка изменилась. Проверьте выбор компьютера и папки заново.",
        )
    )

internal class BbWorkspace(
    private val app: AppServices,
    private val connector: BbConnector = app.bb,
) {
    private companion object {
        val available = Semaphore(1)
        const val TIMEOUT_MS = 45000L
        const val SCHEMA = 1
    }

    private fun file(task: WorkTask): java.nio.file.Path {
        check(UUID.fromString(task.id).toString() == task.id)
        val folder = app.home.toRealPath().resolve("bb-workspaces")
        if (Files.exists(folder, NOFOLLOW_LINKS)) check(folder.toRealPath() == folder)
        return folder.resolve(task.id + ".json")
    }

    fun previous(task: WorkTask): BbBinding? {
        val path = file(task)
        if (Files.notExists(path, NOFOLLOW_LINKS)) return null
        check(Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) <= 65536)
        val saved = Gson().fromJson(Files.readString(path), BbBinding::class.java)
        check(
            saved.schema == SCHEMA &&
                saved.task == task.id &&
                saved.repository == task.repository &&
                saved.path == task.path &&
                saved.common == task.common
        )
        return saved
    }

    fun verify(
        task: WorkTask,
        server: BbServer,
        distro: String,
        cancel: Cancel,
        replacement: BbBinding? = null,
    ): BbBinding {
        cancel.check()
        check(
            server.id.isNotBlank() && server.ready && server.mirror && server.machine.isNotBlank()
        ) {
            tr(
                "In bb settings select a machine and the open project folder.",
                "В настройках bb выберите компьютер и режим «С тем, что открыто здесь».",
            )
        }
        check(available.tryAcquire()) {
            tr("Another bb folder check is running.", "Уже идёт проверка другой папки bb.")
        }
        val timer = Timer(true)
        try {
            timer.schedule(
                object : TimerTask() {
                    override fun run() = cancel.cancel()
                },
                TIMEOUT_MS,
            )
            val old = previous(task)
            val current = inspect(task, server, distro, cancel)
            cancel.check()
            if (
                old != null &&
                    current != replacement?.copy(checked = current.checked) &&
                    current !=
                        old.copy(
                            checked = current.checked,
                            cli = current.cli,
                            version = current.version,
                        )
            )
                throw ChangedBinding(current)
            val file = file(task)
            check(
                Files.notExists(
                    file.resolveSibling(file.fileName.toString() + ".tmp"),
                    NOFOLLOW_LINKS,
                )
            )
            cancel.check()
            writeAtomically(file, Gson().toJson(current))
            return current
        } finally {
            timer.cancel()
            available.release()
        }
    }

    /** Revalidation cannot replace a changed binding, even when both registrations are valid. */
    fun requireCurrent(task: WorkTask, server: BbServer, expected: BbBinding, cancel: Cancel) {
        fun same(value: BbBinding?) = value?.copy(checked = expected.checked) == expected
        check(
            server.ready &&
                server.mirror &&
                server.id == expected.connection &&
                server.machine == expected.host &&
                same(previous(task))
        ) {
            changedFolder
        }
        val actual = inspect(task, server, expected.distro, cancel)
        check(same(actual) && same(previous(task))) { changedFolder }
        cancel.check()
    }

    private val changedFolder
        get() =
            tr(
                "The bb workspace changed. Check the original folder.",
                "Привязка bb изменилась. Проверьте исходную папку.",
            )

    private fun inspect(
        task: WorkTask,
        server: BbServer,
        distro: String,
        cancel: Cancel,
    ): BbBinding {
        val trees = TaskTrees(app, cancel, localOnly = true)
        trees.verify(task)
        val head = trees.head(task.dir)
        fun locate() =
            connector.localWorkspace(
                server.machine,
                task.path,
                task.common,
                task.branch,
                head,
                distro,
                cancel,
            )
        val path =
            checkNotNull(locate()) {
                if (distro.isEmpty())
                    tr(
                        "Cannot verify local registration. Check the selected machine in bb settings.",
                        "Не удалось подтвердить регистрацию. Проверьте выбор компьютера в настройках bb.",
                    )
                else
                    tr(
                        "Cannot verify registration or the WSL2 path. Check the machine and distribution.",
                        "Не удалось проверить регистрацию или путь WSL2. Проверьте компьютер и дистрибутив.",
                    )
            }
        cancel.check()
        connector.connect(server).use { client ->
            val close = Runnable { client.close() }
            cancel.onCancel(close)
            try {
                val probe = BbIdentity(client, cancel)
                val instance = probe.instance()
                probe.connected(server.machine)
                val folder = probe.folder(server.machine, server.project, path, task.branch)
                probe.verifyRoot(folder, path)
                check(probe.folder(server.machine, server.project, path, task.branch) == folder) {
                    tr(
                        "The bb environment changed. Check again.",
                        "Окружение bb изменилось. Проверьте его заново.",
                    )
                }
                probe.connected(server.machine)
                check(probe.serverId() == instance.server) {
                    tr(
                        "The bb server changed. Check the connection.",
                        "Сервер bb изменился. Проверьте подключение.",
                    )
                }
                check(locate() == path) {
                    tr(
                        "Registration or the folder changed. Check the machine again.",
                        "Регистрация или папка изменилась. Проверьте компьютер заново.",
                    )
                }
                trees.verify(task)
                check(trees.head(task.dir) == head) {
                    tr("The commit changed. Check again.", "Коммит изменился. Повторите проверку.")
                }
                return BbBinding(
                    SCHEMA,
                    task.id,
                    task.repository,
                    task.common,
                    task.path,
                    task.branch,
                    task.base,
                    head,
                    server.id,
                    instance.server,
                    server.machine,
                    folder.project,
                    folder.id,
                    path,
                    distro,
                    "host-id + Git + bb environment repos",
                    instance.cli,
                    instance.version,
                    Instant.now().toString(),
                )
            } finally {
                cancel.remove(close)
            }
        }
    }
}
