// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonObject
import java.io.IOException
import java.nio.file.Path
import yuphy.desktop.application.Abortable
import yuphy.desktop.application.AnswerChangeRecorder
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.ChangeRecorder
import yuphy.desktop.common.event
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbReply
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.ConnectionLostException
import yuphy.desktop.domain.bb.GitAddress
import yuphy.desktop.domain.bb.LocalProjectState
import yuphy.desktop.domain.bb.RemoteFile
import yuphy.engine.common.Cancel

/**
 * One question to bb: sends it, waits for the end and tells what happens in the events of a chat.
 */
class BbTaskRun(
    private val app: AppServices,
    private val server: BbServer,
    private val task: BbTask,
    /** Set when the agent works with what is open here. */
    private val mirror: ProjectMirror? = null,
    private val chat: String = "",
    /** Where files of the chat are. */
    folder: Path? = null,
    recorder: ChangeRecorder? = null,
    /**
     * Gets the last words of the agent when it has ended its turn well. What it returns goes to the
     * agent as the next message, and the answer goes on; null ends it.
     */
    private val more: ((String) -> String?)? = null,
) : Abortable {
    private val client = app.bb.connect(server)
    private val cancel = Cancel()
    private var listener: (JsonObject) -> Unit = {}
    private val log =
        BbEventTranslator({
            client.ask("thread", "interactions", "show", it, task.thread) as? JsonObject
        }) {
            listener(it)
        }
    internal var takeGuidance: (((String) -> Boolean) -> Unit)? = null
    internal val lastSequence: Long
        get() = maxOf(task.from, log.seq)

    private val watcher =
        BbTaskWatcher(client, task, log, cancel, server.machine) {
            takeGuidance?.invoke { words ->
                try {
                    val reply =
                        client.ask(
                            "thread",
                            "tell",
                            task.thread,
                            "--mode",
                            "steer-if-supported",
                            "--message-file",
                            "-",
                            input = words,
                        )
                    reply is JsonObject && reply.get("ok")?.toString() != "false"
                } catch (e: BbException) {
                    // Delivery may have succeeded. Keep the draft for manual review without
                    // retrying it.
                    log.status(
                        tr(
                            "bb did not confirm the clarification.",
                            "bb не подтвердил получение уточнения.",
                        )
                    )
                    false
                }
            }
        }
    internal var selected: List<yuphy.engine.material.SourceRef.Link> = emptyList()
    private val files = folder?.let { ChatFiles(client, task, it) }
    private val exchange =
        mirror?.let {
            MirrorExchange(
                client,
                it,
                task,
                server.title,
                chat,
                folder != null, // only the agent of the chat itself, not a member of its team
                recorder ?: AnswerChangeRecorder(app, it.project, chat),
            ) { e ->
                listener(e)
            }
        }

    /** The model bb has used. */
    val model: String
        get() = watcher.model

    /** Breaks the connection. The agent goes on in bb: to stop it there is [stop]. */
    override fun abort() {
        cancel.cancel()
        exchange?.agreed?.cancel(true)
        client.close()
    }

    private fun beforeAction(id: String? = null) {
        if (task.worktree.isNotEmpty()) checkNotNull(watcher.bound)
        watcher.bound?.let {
            it.verify(client, cancel)
            watcher.requireBound()
            if (id != null) check(BoundThread.validId(id) && id in log.waits)
            cancel.check()
        }
    }

    /** Asks bb to stop the agent. Its log then says that the work was interrupted. */
    fun stop() {
        if (task.thread.isEmpty()) return abort()
        beforeAction()
        val reply = client.ask("thread", "stop", task.thread)
        if (watcher.bound != null)
            check(reply.asJsonObject.text("threadId") == task.thread) { BoundThread.mismatch }
    }

    /** Answers a question of the agent. */
    fun decide(id: String, yes: Boolean, grant: Boolean, session: Boolean) {
        beforeAction(id)
        if (id == MirrorExchange.CONSENT && watcher.bound == null) exchange?.agreed?.complete(yes)
        else if (
            !yes ||
                task.mirror &&
                    (task.access == "read" || task.look || grant && task.access == "edit")
        )
            client.ask("thread", "interactions", "deny", id, task.thread)
        else if (grant)
            client.ask(
                "thread",
                "interactions",
                "grant",
                id,
                task.thread,
                "--scope",
                if (session && watcher.bound == null) "session" else "turn",
            )
        else client.ask("thread", "interactions", "approve", id, task.thread)
    }

    /**
     * @param plugin the question was asked by a plugin of bb and not by the program of the agent
     */
    fun reply(id: String, answers: List<BbReply>, plugin: Boolean) {
        beforeAction(id)
        if (plugin)
            client.ask(
                "thread",
                "interactions",
                "respond",
                id,
                task.thread,
                "--value",
                BbReplyJson.forPlugin(answers),
            )
        else {
            val said =
                answers.flatMap { a ->
                    a.chosen.flatMap { listOf("--choice", a.question + "=" + it) } +
                        if (a.words.isBlank()) emptyList()
                        else listOf("--text", a.question + "=" + a.words.trim())
                }
            client.ask("thread", "interactions", "answer", id, task.thread, *said.toTypedArray())
        }
    }

    /**
     * @param words the task; null looks after a task that was sent earlier
     * @param sent is called once bb has the task: from now on it lives without this program
     */
    fun run(
        words: String?,
        project: LocalProjectState,
        title: String,
        author: GitAuthor,
        sent: () -> Unit,
        events: (JsonObject) -> Unit,
    ) {
        listener = events
        log.continued = task.thread.isNotEmpty() && (words != null || task.from > 0)
        try {
            if (words == null && task.thread.isBlank())
                throw BbException(
                    tr(
                        "The saved bb task has no ID. Check the task in bb before starting again.",
                        "У сохранённой задачи нет ID. Проверьте её в bb перед повторным запуском.",
                    )
                )
            if (task.machine != null && task.machine != server.machine)
                throw BbException(
                    tr(
                        "The selected bb computer has changed. Select the original computer to continue.",
                        "Выбран другой компьютер bb. Чтобы продолжить, выберите исходный компьютер.",
                    )
                )
            exchange?.checkFolder()
            if (task.thread.isNotEmpty()) watcher.verify(resuming = words == null)
            task.machine = server.machine
            var next = words
            var status: String
            while (true) {
                if (next != null) {
                    log.status(tr("Connecting to bb…", "Подключаюсь к bb…"))
                    exchange?.send(log::status)
                    if (task.thread.isEmpty()) begin(next, project, title) else follow(next)
                    task.open = true
                    sent()
                } else {
                    log.status(tr("Asking bb how the work goes…", "Спрашиваю bb, как идёт работа…"))
                }
                status = watcher.watch()
                log.status(tr("Looking at what has changed…", "Смотрю, что изменилось…"))
                takeResult(project, title, author)
                task.last = log.seq
                task.open = false
                if (status != "idle" || log.outcome != "completed" || log.problem != null) break
                next = more?.invoke(log.words) ?: break
                cancel.check()
                log.again()
            }
            tellEnd(status)
        } catch (e: BbException) {
            val message = bbProblem(e.message.orEmpty())
            if (message == e.message || e is ConnectionLostException) throw e
            throw BbException(message, e.code)
        } finally {
            client.close()
        }
    }

    internal fun runBound(
        bound: BoundThread,
        words: String?,
        pending: () -> Unit,
        sent: (String) -> Unit,
        events: (JsonObject) -> Unit,
    ) {
        watcher.bound = bound
        listener = events
        log.root = task.path
        try {
            bound.verify(client, cancel)
            if (words != null) {
                bound.spawn(client, words) {
                    pending()
                    cancel.check()
                }
                sent(task.thread)
            }
            watcher.requireBound()
            val status = watcher.watch()
            bound.verify(client, cancel)
            bound.confirmEnd(watcher.requireBound(), status)
            check(log.seq >= task.last) { BoundThread.mismatch }
            tellEnd(status)
        } finally {
            client.close()
        }
    }

    private fun tellEnd(status: String) {
        val problem = log.problem
        val failed = status == "error" || log.outcome != "completed" || problem != null
        if (log.outcome == "interrupted" && problem == null) listener(event("stopped"))
        else if (failed)
            listener(
                event("error") {
                    addProperty(
                        "message",
                        problem?.ifEmpty { null }
                            ?: tr(
                                "The agent in bb has stopped with an error.",
                                "Агент в bb остановился с ошибкой.",
                            ),
                    )
                }
            )
        listener(event("done"))
    }

    // -------------------------------------------------------------- sending --

    private fun begin(words: String, project: LocalProjectState, title: String) {
        task.project =
            when {
                mirror != null -> task.project
                project.talk ->
                    if (server.mirror) BbServer.PERSONAL
                    else server.project.ifEmpty { BbServer.PERSONAL }
                else ->
                    server.project.ifEmpty {
                        GitAddress.findProject(client.projects(), project.addresses).id
                    }
            }
        val agent = if (server.agent.isEmpty()) emptyList() else listOf("--provider", server.agent)
        val args =
            listOf("thread", "spawn", "--project", task.project) +
                agent +
                mind() +
                rights() +
                environment(project, title) +
                (files?.toSend(selected, server.id, cancel) ?: emptyList())
        val made = client.tell(args, "--prompt-file", words, listOf("--prompt")).asJsonObject
        task.thread = (made.get("thread") as? JsonObject ?: made).text("id")
        if (task.thread.isEmpty())
            throw BbException(
                tr("bb did not say the number of the task.", "bb не назвал номер задачи.")
            )
        task.from = 0
    }

    /** Where the agent will work: arguments for bb. */
    private fun environment(project: LocalProjectState, title: String): List<String> {
        val machine = client.machine()
        if (mirror != null) return listOf("--environment", task.path, "--title", title) + machine
        if (task.project == BbServer.PERSONAL)
            return listOf("--new-environment", "personal", "--title", title) + machine
        val known = client.projects().firstOrNull { it.id == task.project }
        if (!project.talk) task.notice = project.invisibleToBb()
        // the code of a project may lie on another computer than the server
        val its =
            if (
                machine.isNotEmpty() &&
                    server.machine.isEmpty() &&
                    known != null &&
                    known.machine.isNotEmpty()
            )
                listOf("--machine", known.machine)
            else machine
        if (project.talk || !server.separate)
            return listOf("--environment-provider", "project-checkout") + its
        // the agent begins where the user is, not on the main branch
        val same =
            !project.talk &&
                project.upstream.isNotEmpty() &&
                known != null &&
                project.addresses.any { GitAddress.same(it, known.git) }
        return listOf("--new-environment", "worktree") +
            (if (same) listOf("--base-branch", "origin/" + project.upstream.substringAfter('/'))
            else emptyList()) +
            its
    }

    private fun follow(words: String) {
        // only what comes after this question belongs to the answer
        task.from = watcher.lastRecord()
        client
            .tell(
                listOf("thread", "tell", task.thread) +
                    mind() +
                    rights() +
                    (files?.toSend(selected, server.id, cancel) ?: emptyList()),
                "--message-file",
                words,
                listOf("--"),
            )
            .asJsonObject
            .get("messageSequence")
            ?.takeIf { it.isJsonPrimitive }
            ?.asLong
            ?.let { task.from = maxOf(task.from, it) }
    }

    /** Another model may answer from now on, the task stays. */
    private fun mind(): List<String> =
        (if (server.model.isBlank()) emptyList() else listOf("--model", server.model.trim())) +
            if (server.effort.isBlank()) emptyList() else listOf("--reasoning-level", server.effort)

    private fun rights(): List<String> =
        server.permissionMode(task.access, mirror != null).let {
            if (it.isEmpty()) emptyList() else listOf("--permission-mode", it)
        }

    // ------------------------------------------------------------ the result --

    private fun takeResult(project: LocalProjectState, title: String, author: GitAuthor) {
        if (exchange != null) exchange.takeBack()
        else if (task.project == BbServer.PERSONAL) takeFiles()
        else if (!project.talk && task.path.isNotEmpty()) collect(project, title, author)
    }

    /** In an ordinary chat the agent has a folder of its own: new files in it are for the user. */
    private fun takeFiles() {
        try {
            val made = files?.takeMade() ?: return
            if (!made.isEmpty) listener(event("files") { add("files", made) })
        } catch (e: ConnectionLostException) {
            throw e
        } catch (e: IOException) {
            // Keep the original task open. Continue can collect its files without a new turn.
            throw BbException(
                tr(
                    "Could not retrieve all the files. Check the task in bb, then choose Continue in this chat.",
                    "Не удалось получить все файлы. Проверьте задачу в bb и нажмите «Продолжить» в этом чате.",
                )
            )
        }
    }

    private fun collect(project: LocalProjectState, title: String, author: GitAuthor) {
        try {
            val addresses = BbWorkFiles.commitWork(client, task, watcher.mergeBase, title, author)
            task.same =
                !project.talk &&
                    addresses.any { a -> project.addresses.any { GitAddress.same(it, a) } }
        } catch (e: ConnectionLostException) {
            throw e
        } catch (e: BbException) {
            // the files are not in reach: at least their names are known from the log, and the
            // branch may come through the git server
            app.log("The work of bb was not read: ${e.message}", null)
            task.commit = ""
            task.files = log.files.mapTo(ArrayList()) { p -> RemoteFile().also { it.path = p } }
            task.same =
                !project.talk &&
                    client.projects().any { p ->
                        p.id == task.project && project.addresses.any { GitAddress.same(it, p.git) }
                    }
        }
    }
}
