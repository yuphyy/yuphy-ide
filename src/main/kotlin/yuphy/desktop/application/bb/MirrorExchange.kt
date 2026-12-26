// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonObject
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import yuphy.desktop.application.ChangeRecorder
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.count
import yuphy.desktop.common.event
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.ConnectionLostException

/** Sends the files that are open here to the agent of bb and brings its changes back. */
internal class MirrorExchange(
    private val client: BbClient,
    private val mirror: ProjectMirror,
    private val task: BbTask,
    private val title: String,
    /** The folder of the copy there belongs to this chat. */
    private val chat: String,
    /** A new branch and commits of the agent are repeated here. */
    private val history: Boolean,
    private val recorder: ChangeRecorder,
    private val events: (JsonObject) -> Unit,
) {
    /** The answer to the question whether the project may leave this computer. */
    val agreed = CompletableFuture<Boolean>()

    fun checkFolder() {
        if (
            task.thread.isNotEmpty() &&
                task.path.isNotEmpty() &&
                client.here != (task.path == mirror.project.base().toString())
        )
            throw BbException(
                tr(
                    "The bb computer or project folder has changed. Restore the original settings to continue.",
                    "Компьютер или папка проекта bb изменились. Для продолжения верните прежние настройки.",
                )
            )
    }

    /** The first time the user is asked: a whole project leaves this computer. */
    fun send(status: (String) -> Unit) {
        // bb 0.51 and 0.52 allow edits even in their least permissive execution mode.
        if (client.here && (task.access == "read" || task.look))
            throw BbException(
                tr(
                    "bb cannot enforce read-only access in the open folder. Choose a local read-only model.",
                    "bb не может запретить изменения в открытой папке. Выберите локальную модель с доступом только для чтения.",
                )
            )
        task.mirror = true
        status(tr("Looking at the files of the project…", "Смотрю файлы проекта…"))
        val shot = mirror.shot(task.filesOnly)
        if (client.here) {
            task.now = shot.commit
            mirror.openHere(client, task)
            return
        }
        if (!mirror.agreed) askUser(shot)
        mirror.up(client, chat, task, shot, status)
    }

    private fun askUser(shot: MirrorStore.Shot) {
        val card =
            event("step") {
                addProperty("id", CONSENT)
                addProperty("tool", "Bb")
                addProperty("kind", "bb-copy")
                addProperty("label", tr("Copy", "Копия"))
                addProperty(
                    "description",
                    tr("Send a copy of the project to $title?", "Отправить копию проекта в $title?"),
                )
                addProperty(
                    "target",
                    count(shot.files, "file", "files", "файл", "файла", "файлов") +
                        ", " +
                        size(shot.bytes),
                )
                addProperty("args", shot.left.joinToString("\n"))
                addProperty("state", "wait")
            }
        events(card.deepCopy())
        val yes =
            try {
                agreed.get()
            } catch (e: CancellationException) {
                throw ConnectionLostException("stopped")
            }
        events(card.deepCopy().apply { addProperty("state", if (yes) "ok" else "denied") })
        if (!yes)
            throw BbException(
                tr(
                    "Without a copy of the files the agent of bb cannot work with this project. Choose another model, or a project of bb in the settings.",
                    "Без копии файлов агент bb не может работать с этим проектом. Выберите другую модель или проект bb в настройках.",
                )
            )
        mirror.agree()
    }

    private fun size(bytes: Long): String =
        if (bytes == 0L) tr("0 B", "0 Б")
        else if (bytes < 1_000_000) "${maxOf(1, bytes / 1000)} " + tr("KB", "КБ")
        else "${bytes / 100_000 / 10.0} " + tr("MB", "МБ")

    /** Takes the changes of the agent into the files that are open here. */
    fun takeBack() {
        val read = task.access == "read" || task.look
        val b =
            try {
                if (client.here) mirror.near(task, recorder)
                else mirror.down(client, chat, task, !read, history, recorder)
            } catch (e: ConnectionLostException) {
                throw e
            } catch (e: BbException) {
                return notice(e.message ?: "")
            }
        if (!b.edited.isEmpty) events(event("edited") { add("files", b.edited) })
        task.files = b.held.toMutableList()
        for (n in b.notes) notice(n)
        if (read && b.changed > 0 && !task.look && !client.here)
            notice(
                tr(
                    "The agent has changed files at its place, but this chat may only read: nothing was taken here.",
                    "Агент изменил файлы у себя, но этому чату можно только читать: сюда ничего не перенесено.",
                )
            )
        if (b.skipped.isNotEmpty())
            notice(
                tr("Not taken from bb: ", "Не взято из bb: ") +
                    b.skipped.take(5).joinToString(", ") +
                    if (b.skipped.size > 5) "…" else ""
            )
    }

    private fun notice(text: String) = events(event("notice") { addProperty("text", text) })

    companion object {
        /** Id of the question in the chat. */
        const val CONSENT = "copy"
    }
}
