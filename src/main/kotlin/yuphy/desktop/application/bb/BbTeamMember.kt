// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.function.BiConsumer
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.ChangeRecorder
import yuphy.desktop.common.event
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.LocalProjectState
import yuphy.engine.api.Access
import yuphy.engine.api.AgentEvents
import yuphy.engine.api.OutsideAgent
import yuphy.engine.api.ProjectInfo
import yuphy.engine.api.Role
import yuphy.engine.common.Cancel
import yuphy.engine.common.Product

/**
 * An agent of bb in the team of this program: it gets a task like any other member, works with a
 * copy of the project, and its changes come back before the next one begins. A returned task goes
 * on in the same conversation of bb.
 */
class BbTeamMember(
    private val app: AppServices,
    private val project: ProjectInfo,
    private val server: BbServer,
    private val role: Role,
    private val access: Access,
    private val title: String,
    private val rules: String,
    /** The agent and its model, for the user. */
    private val label: String,
    /** Id of the chat; every member has a folder of its own on the server. */
    chat: String,
    memory: Path?,
) : OutsideAgent {
    private val file = memory?.resolve(FILE)
    /** The agent works right in the folder of the user. */
    private val here = app.bb.worksHere(server)
    private val task: BbTask =
        file?.let(::readTask)?.takeIf {
            it.server == server.id &&
                it.filesOnly == !app.gitEnabled(project) &&
                (it.agent == server.agent || server.agent.isEmpty()) &&
                here == (it.path == project.base().toString())
        } ?: BbTask()
    private val folder =
        chat + "-" + role.id().replace(Regex("[^A-Za-z0-9_-]"), "_").ifEmpty { "agent" }

    override fun label() = label

    override fun remembers() = task.thread.isNotEmpty()

    override fun page() =
        if (task.thread.isEmpty()) "" else server.page(task.project, task.thread) ?: ""

    override fun work(
        prompt: String,
        before: BiConsumer<Path, ByteArray?>,
        talk: AgentEvents,
        cancel: Cancel,
    ): String {
        val first = task.thread.isEmpty()
        task.server = server.id
        task.agent = server.agent
        task.mirror = true
        task.filesOnly = !app.gitEnabled(project)
        task.access = access.id()
        task.look = !role.works()
        val run =
            BbTaskRun(
                app,
                server,
                task,
                ProjectMirror(app, project, server),
                folder,
                null,
                Forward(before),
            )
        val questions = MemberQuestions(run, talk, access, cancel)
        val words = LastWords()
        // bb must stop its agent, not only this program its waiting
        val stop = Runnable {
            daemon("stop") {
                runCatching { run.stop() }
                Thread.sleep(8000)
                run.abort()
            }
        }
        cancel.onCancel(stop)
        try {
            run.run(
                (if (first) "(${BbQuestionCard.GUIDANCE})\n" else "") +
                    (if (task.filesOnly)
                        "(Git is disabled. Use files only. Never run Git. ${if(first) rules else ""})\n\n"
                    else if (first) "(${if (here) ABOUT_FOLDER else ABOUT_COPY}$rules)\n\n"
                    else "") +
                    prompt,
                LocalProjectState.unknown(talk = false),
                role.name() + ": " + title.trim().take(80),
                GitAuthor.PROGRAM,
                ::keep,
            ) { e ->
                words.take(e)
                when (e.text("type")) {
                    "step" ->
                        if (e.text("state") == "wait")
                            questions.ask(e.apply { addProperty("page", page()) })
                        else {
                            questions.answered(e.text("id"))
                            talk.send(e)
                        }
                    "status",
                    "notice",
                    "usage" -> talk.send(e)
                }
            }
        } finally {
            cancel.remove(stop)
            questions.forget()
            keep()
        }
        cancel.check()
        if (words.stopped)
            throw BbException(
                tr("The work was stopped on the page of bb.", "Работу остановили на странице bb.")
            )
        words.problem?.let { throw BbException(it) }
        // a scout is asked only once: its conversation would only take room in the list of bb
        if (file == null)
            runCatching { app.bb.connect(server).use { it.ask("thread", "archive", task.thread) } }
        return words.text.trim() + heldFiles()
    }

    /** Files the user has changed meanwhile were not taken: the lead must know. */
    private fun heldFiles(): String {
        val held = task.files.map { it.path }
        task.files.clear()
        return if (held.isEmpty()) ""
        else
            "\n\n" +
                tr(
                    "(The program did not take these files, because the user has changed the same lines meanwhile: ",
                    "(Программа не взяла эти файлы: пользователь тем временем поменял те же строки: ",
                ) +
                held.joinToString(", ") +
                ")"
    }

    private fun keep() {
        val f = file ?: return
        Files.createDirectories(f.parent)
        writeAtomically(f, Gson().toJson(task))
    }

    /** The engine keeps the old contents of the files. */
    private class Forward(private val before: BiConsumer<Path, ByteArray?>) : ChangeRecorder {
        override fun remember(file: Path, old: ByteArray?) = before.accept(file, old)

        override fun save() = JsonArray()
    }

    companion object {
        const val FILE = "bb.json"
        private const val ABOUT_FOLDER =
            "You work right in the project folder on the user's computer. Do not make branches or commits and do not push.\n"
        private const val ABOUT_COPY =
            "You work with a copy of a project from the user's computer. The files you change go back there by themselves when you finish: do not commit or push. The uncommitted changes are here, the history of git is not.\n"

        private fun readTask(file: Path): BbTask? =
            runCatching { Gson().fromJson(Files.readString(file), BbTask::class.java) }.getOrNull()

        /**
         * Tasks of bb that members of a chat have left: they are put away together with the chat.
         */
        fun leftIn(chat: Path): List<BbTask> =
            runCatching {
                    Files.walk(chat.resolve(".agent").resolve("team"), 4)
                        .use { s -> s.filter { it.fileName.toString() == FILE }.toList() }
                        .mapNotNull(::readTask)
                        .filter { it.thread.isNotEmpty() }
                }
                .getOrDefault(emptyList())
    }
}

internal fun daemon(what: String, task: () -> Unit) =
    Thread(task, "${Product.ID} $what").apply { isDaemon = true }.start()

/**
 * Questions of a member: the user may answer here or on the page of bb, nobody waits for the other.
 */
private class MemberQuestions(
    private val run: BbTaskRun,
    private val talk: AgentEvents,
    private val access: Access,
    private val cancel: Cancel,
) {
    private val open = Collections.synchronizedSet(HashSet<String>())

    fun ask(question: JsonObject) {
        val id = question.text("id")
        val kind = question.text("kind")
        if (!open.add(id)) return
        // "edits, no commands" holds for bb too
        if (kind == "bb-run" && !access.mayRun())
            return daemon("answer") {
                runCatching { run.decide(id, yes = false, grant = false, session = false) }
            }
        daemon("question") {
            val answer = talk.ask(id, question)
            // after a stop bb ends the turn itself: a refusal would only let the agent go on
            if (open.remove(id) && !cancel.isCancelled)
                try {
                    pass(id, kind, answer)
                } catch (e: IOException) {
                    talk.send(
                        event("notice") {
                            addProperty(
                                "text",
                                tr("The answer did not reach bb: ", "Ответ не дошёл до bb: ") +
                                    e.message,
                            )
                        }
                    )
                }
        }
    }

    private fun pass(id: String, kind: String, answer: String) {
        if (answer.startsWith("value:"))
            run.reply(id, BbReplyJson.read(answer.removePrefix("value:")), kind == "bb-answer")
        else if (kind !in BbOneShot.ASKS_FOR_WORDS)
            run.decide(id, answer != "no", kind == "bb-grant", answer == "always")
    }

    fun answered(id: String) {
        open.remove(id)
    }

    fun forget() = open.clear()
}
