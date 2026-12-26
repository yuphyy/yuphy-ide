// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.Gson
import com.google.gson.JsonArray
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import yuphy.desktop.application.AnswerChangeRecorder
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.ChangeRecorder
import yuphy.desktop.application.FolderRules
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.RemoteFile
import yuphy.engine.api.ProjectInfo
import yuphy.engine.common.Product

/**
 * Lets an agent on another computer work with the project that is open here.
 *
 * Before a question the files go to a folder there, after the answer the changes come back, through
 * [FileMirror] or [MirrorStore]. The files here are always the truth: the copy is made equal to
 * them, and a change comes back only when it does not fight with what the user has done meanwhile,
 * see [MirrorWriter].
 */
class ProjectMirror(private val app: AppServices, val project: ProjectInfo, server: BbServer) {
    private val base: Path = project.base()
    private val dir: Path = app.dataDir().resolve(project.key()).resolve("bb")
    private val store = MirrorStore(app, base, dir)
    private val files = FileMirror(base, dir.resolve("files"))

    /** What is known about the copies on one server. */
    private class Notes {
        /** The user has agreed that the project goes there. */
        var agreed = false
        /** The private folder of this program there. */
        var home = ""
        /** Id of the project in bb. */
        var project = ""
        /** Commits that are there already, the newest first. */
        var sent: MutableList<String> = ArrayList()
    }

    private val file = dir.resolve("${server.id}.json")
    private val notes: Notes =
        runCatching { Gson().fromJson(Files.readString(file), Notes::class.java) }.getOrNull()
            ?: Notes()

    private fun keep() = writeAtomically(file, Gson().toJson(notes))

    /** So many commits are remembered as sent. */
    private fun sent(commit: String) {
        notes.sent = (listOf(commit) + notes.sent).distinct().take(6).toMutableList()
        keep()
    }

    val agreed: Boolean
        get() = notes.agreed

    fun agree() {
        notes.agreed = true
        keep()
    }

    internal fun shot(filesOnly: Boolean): MirrorStore.Shot =
        if (filesOnly) files.snapshot() else store.shot()

    /** Where the copies of this project are there. */
    private val folder
        get() = notes.home + "/" + project.key()

    // ------------------------------------------------------------------ up --

    /** Makes the folder of a chat there equal to the files here. */
    internal fun up(
        client: BbClient,
        chat: String,
        task: BbTask,
        shot: MirrorStore.Shot,
        status: (String) -> Unit,
    ) {
        task.begun = shot.branch
        if (
            task.path.isNotEmpty() &&
                task.at.isNotEmpty() &&
                task.tree == shot.tree &&
                task.head == shot.head
        ) {
            // the files there are the same already, only their commit is another one
            task.now = task.at
            return
        }
        task.now = shot.commit
        if (notes.home.isEmpty()) {
            val out =
                client.script(
                    if (task.filesOnly) MirrorScripts.PRIVATE_HOME else MirrorScripts.HOME
                )
            if (!out.ok)
                throw BbException(
                    tr(
                        "The folder for the copy was not made on the server: ",
                        "На сервере не получилось сделать папку для копии: ",
                    ) + out.err.trim()
                )
            notes.home = out.text.trim().lines().first()
            keep()
        }
        if (task.filesOnly) {
            status(tr("Sending files to bb…", "Отправляю файлы в bb…"))
            val root = "$folder/copies"
            task.path = FileTransfer.send(client, notes.home, root, chat, files.payload(shot))
            task.environment = ""
            register(client, root, task)
            return
        }
        status(tr("Sending the changed files to bb…", "Отправляю изменённые файлы в bb…"))
        val answer =
            send(client, chat, shot)
                ?: run {
                    // the server has lost what was sent before
                    notes.sent.clear()
                    send(client, chat, shot)
                }
                ?: throw BbException(
                    tr("The files did not reach the server.", "Файлы не дошли до сервера.")
                )
        task.path = answer.second
        task.environment = ""
        task.head = shot.head
        task.tree = shot.tree
        task.at = shot.commit
        sent(shot.commit)
        register(client, answer.first, task)
    }

    /**
     * Returns the folder of the repository and the folder of the chat there, or null when older
     * commits are missing there.
     */
    private fun send(
        client: BbClient,
        chat: String,
        shot: MirrorStore.Shot,
    ): Pair<String, String>? {
        val bytes = store.pack(shot, notes.sent)
        if (bytes.size > HEAVY)
            throw BbException(
                tr(
                    "The project is too large to be copied: ${bytes.size / 1_000_000} MB when packed. Choose “With a project of bb” in the settings of bb.",
                    "Проект слишком большой, чтобы его копировать: ${bytes.size / 1_000_000} МБ в архиве. Выберите в настройках bb «С проектом bb».",
                )
            )
        val source =
            when {
                bytes.isEmpty() -> ""
                bytes.size <= SMALL -> "printf %s " + Base64.getEncoder().encodeToString(bytes)
                else ->
                    "cat " +
                        client
                            .put(bytes, notes.home + "/tmp")
                            .joinToString(" ", transform = ShellText::quote)
            }
        val name =
            project.name().replace(Regex("[^\\p{L}\\p{N}._-]+"), "_").trim('.').ifEmpty {
                "project"
            }
        val out =
            client.script(
                MirrorScripts.update(
                    folder,
                    name,
                    chat,
                    store.branchName(shot.branch),
                    shot,
                    source,
                )
            )
        val said = out.text.trim().lines()
        val at = said.indexOfLast { it.startsWith("OK ") }
        return when {
            !out.ok -> throw notMade(out.err.trim().ifEmpty { out.code.toString() })
            said.last() == "MISSING" -> null
            at < 0 || at + 1 >= said.size -> throw notMade(out.text.trim().take(300))
            else -> said[at].removePrefix("OK ") to said[at + 1]
        }
    }

    private fun notMade(why: String) =
        BbException(
            tr(
                "The copy of the project was not made on the server: ",
                "Копия проекта на сервере не получилась: ",
            ) + why
        )

    /** The project of bb that stands on this folder. */
    private fun register(client: BbClient, folder: String, task: BbTask) {
        val known = client.projects()
        if (client.here) {
            val matches = known.filter { samePlace(it.path, folder) && it.machine.isNotEmpty() }
            if (matches.isNotEmpty()) {
                val computer =
                    client.machine().getOrNull(1)
                        ?: client.machines().singleOrNull { it.server }?.id
                if (matches.any { it.machine != computer })
                    throw BbException(
                        tr(
                            "This folder is registered on another bb computer. Check the selected computer and folder.",
                            "Эта папка зарегистрирована на другом компьютере bb. Проверьте выбранный компьютер и папку.",
                        )
                    )
            }
        }
        if (
            notes.project.isEmpty() ||
                known.none {
                    it.id == notes.project && (it.path.isEmpty() || samePlace(it.path, folder))
                }
        ) {
            notes.project =
                known.firstOrNull { samePlace(it.path, folder) }?.id
                    ?: client
                        .ask(
                            "project",
                            "create",
                            "--name",
                            project.name() + " · " + Product.NAME,
                            "--root",
                            folder,
                            *client.machine().toTypedArray(),
                        )
                        .asJsonObject
                        .text("id")
            keep()
        }
        task.project = notes.project
    }

    /** The same folder, however the system of its computer writes it. */
    private fun samePlace(a: String, b: String): Boolean {
        fun plain(path: String) = path.replace('\\', '/').trimEnd('/')
        return plain(a).equals(plain(b), ignoreCase = WINDOWS)
    }

    // ---------------------------------------------------------------- down --

    /**
     * Takes the changes of the agent. With [apply] false it only looks whether there are any.
     *
     * @param history branches and commits are taken too
     */
    internal fun down(
        client: BbClient,
        chat: String,
        task: BbTask,
        apply: Boolean,
        history: Boolean,
        recorder: ChangeRecorder,
    ): MirrorWriter.Result {
        if (task.filesOnly) return files.collect(client, task, apply, recorder)
        val ref = "refs/down/$chat"
        val own = "refs/own/$chat"
        val out = client.script(MirrorScripts.collect(task.now, task.head, ref, own), task)
        if (!out.ok)
            throw BbException(
                tr(
                    "The changes were not read on the server: ",
                    "Не удалось прочитать изменения на сервере: ",
                ) + out.err.trim().ifEmpty { out.code.toString() }
            )
        var from = 0
        val (tree, branch, commit, made) =
            List(4) {
                val end = out.bytes.nextIndexOf('\n'.code.toByte(), from).coerceAtLeast(from)
                String(out.bytes, from, end - from).trim().also { from = end + 1 }
            }
        task.tree = tree
        val refs =
            listOfNotNull(ref.takeIf { made.isNotEmpty() }, own.takeIf { commit.isNotEmpty() })
        if (refs.isNotEmpty()) store.unpack(out.bytes.copyOfRange(from, out.bytes.size), refs)
        if (made.isNotEmpty()) {
            task.at = made
            sent(made)
        }
        val changes = if (made.isEmpty()) emptyList() else store.changes(task.now, made)
        if (!apply) return unchanged(changes.size)
        val here = store.shot()
        val taken =
            if (changes.isEmpty()) unchanged(0)
            else MirrorWriter(base, store, recorder).apply(changes, here.tree)
        if (!history) return taken
        val left =
            MirrorHistory.Left(
                branch.removePrefix("refs/heads/").removePrefix("chat-$chat/"),
                commit,
            )
        val kept = taken.held.mapTo(HashSet(taken.skipped)) { it.path }
        val repeated = MirrorHistory(app, base, store, dir).repeat(left, task, here, kept)
        // otherwise the copy begins anew with what is here
        if (!repeated.complete) task.tree = ""
        return MirrorWriter.Result(
            taken.edited,
            taken.held,
            taken.skipped,
            taken.changed,
            repeated.notes,
        )
    }

    private fun unchanged(changes: Int) =
        MirrorWriter.Result(JsonArray(), emptyList(), emptyList(), changes)

    // ------------------------------------------------- files that were held --

    /** Text of the file as the agent has left it. */
    fun theirs(f: RemoteFile): ByteArray =
        if (f.blob.isEmpty()) ByteArray(0)
        else if (f.blob.startsWith(FileMirror.PREFIX)) files.read(f.blob)
        else if (!app.gitEnabled(project))
            throw BbException(
                tr(
                    "Enable Git in Commit to read this old version.",
                    "Включите Git в разделе «Коммит», чтобы прочитать эту старую версию.",
                )
            )
        else
            store.blobs(listOf(f.blob))[f.blob]
                ?: throw BbException(
                    tr("This version is no longer kept.", "Эта версия уже не хранится.")
                )

    /** The user prefers the version of the agent. */
    fun prefer(chat: String, f: RemoteFile): JsonArray {
        val recorder = AnswerChangeRecorder(app, project, chat)
        val writer = MirrorWriter(base, store, recorder)
        val target =
            writer.target(f.path)?.takeIf {
                app.gitEnabled(project) || FolderRules(base).accept(it)
            }
                ?: throw BbException(
                    tr("This file cannot be changed: ", "Этот файл нельзя изменить: ") + f.path
                )
        if (f.deleted) {
            recorder.remember(target)
            Files.deleteIfExists(target)
        } else writer.write(target, theirs(f), MirrorWriter.PLAIN)
        return recorder.save()
    }

    // --------------------------------------------------- bb on this computer --

    /** bb works in the very folder of the user: only the difference between two looks is needed. */
    internal fun near(task: BbTask, recorder: ChangeRecorder): MirrorWriter.Result {
        if (task.filesOnly) return files.near(task, recorder)
        val changes = store.changes(task.now, store.shot().commit)
        val old = store.blobs(changes.map { it.old })
        val writer = MirrorWriter(base, store, recorder)
        for (e in changes) {
            val target = writer.target(e.path) ?: continue
            if (!e.existed) recorder.remember(target, null)
            else
                old[e.old]?.let {
                    recorder.remember(
                        target,
                        MirrorWriter.ends(
                            if (Files.isRegularFile(target)) Files.readAllBytes(target) else null,
                            it,
                        ),
                    )
                }
        }
        return MirrorWriter.Result(recorder.save(), emptyList(), emptyList(), changes.size)
    }

    fun openHere(client: BbClient, task: BbTask) {
        register(client, base.toString(), task)
        task.path = base.toString()
    }

    /** The chat is deleted: its folder there and the ones of its team are of no use. */
    fun forget(client: BbClient, chat: String) {
        if (notes.home.isEmpty()) return
        client.script(FileTransfer.forget("$folder/copies", chat))
        client.script(MirrorScripts.forget(folder, chat, app.gitEnabled(project)))
    }

    private companion object {
        /** A packed project larger than this is not sent. */
        const val HEAVY = 120_000_000
        /** So much fits into a command, also on Windows. */
        const val SMALL = 11_000
    }
}
