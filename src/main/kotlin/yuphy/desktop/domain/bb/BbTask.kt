// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.bb

import com.google.gson.annotations.SerializedName
import yuphy.desktop.common.tr
import yuphy.engine.common.Product

/** A file the task has changed on the computer of bb. */
class RemoteFile {
    var path = ""
    var added = 0
    var removed = 0
    var created = false
    var deleted = false
    var binary = false
    /** The content the agent has left, when it was not written here. */
    var blob = ""
}

/** A task of bb and what it has left on its computer. Belongs to an answer and is saved with it. */
class BbTask {
    /** Id of the server in the settings. */
    @SerializedName("place") var server = ""
    /** The selection when the task started. Null for chats saved before 1.5.2. */
    var machine: String? = null
    var project = ""
    var thread = ""
    /** Number of the last record of the log before this question. */
    var from = 0L
    /** Number of the last record that was read. */
    var last = 0L
    /** The answer is not finished: the agent may still be working there. */
    var open = false
    /** Empty in ordinary chats. A worktree turn has exactly one dispatch and one thread. */
    var worktree = ""
    var execution = ""
    var evidence = ""
    var revision = 0
    var checked = ""
    var dispatched = false
    /** What the user should know about the start. */
    var notice = ""

    /**
     * The agent works with a copy of what is open here, see
     * [yuphy.desktop.application.bb.ProjectMirror]; [files] are then the ones that could not be
     * written here.
     */
    var mirror = false
    var filesOnly = false
    /** Access to the open project, or the native permission mode for bb's own workspace. */
    var access = ""
    /** Only used to display an ongoing task after a restart. Never copied to a new turn. */
    var fullOnce = false
    /** The last non-full mode reported by bb, to restore when it chooses the default. */
    var normalMode = ""
    /**
     * What the agent began with, the last commit of the user, the files there after the answer and
     * a commit that holds them.
     */
    var now = ""
    var at = ""
    var head = ""
    /** The branch that was open here when the question was asked. */
    var begun = ""
    var tree = ""
    /** Which agent of bb has the task; empty when the settings of the server decided it. */
    var agent = ""
    /** The agent and the model the chat has chosen, see [BbServer.with], and how much it thinks. */
    var pick = ""
    var effort = ""
    /**
     * What the agent has been told about the team it leads, in short: another team is told anew.
     */
    var team = ""
    /**
     * So many parts of the answer were there before the last message to the agent: they are not in
     * its log any more.
     */
    var kept = 0
    /** Changes of files at the agent's place are not taken: it only checks or looks. */
    var look = false
    /** So many messages of the chat the agent knows. */
    var seen = 0
    /** Files of the chat the agent has got, and files of its own that were taken: name and size. */
    var handed: MutableList<String> = ArrayList()

    /** Folder of the task there, and its id in bb. */
    var path = ""
    var environment = ""
    var branch = ""
    /** Where the work began and a commit with everything that is done. */
    var base = ""
    var commit = ""
    var files: MutableList<RemoteFile> = ArrayList()
    /** The project here and there are one repository: the work can be taken. */
    var same = false
    /** The branch here that has the work of [taken]. */
    var local = ""
    var taken = ""

    val ref
        get() = "$REFS$thread"

    /** The next question to the same agent: it goes on where this one has ended. */
    fun continued() =
        BbTask().also {
            it.machine = machine
            it.filesOnly = filesOnly
            it.thread = thread
            it.normalMode = normalMode
            it.project = project
            it.path = path
            it.environment = environment
            it.head = head
            it.tree = tree
            it.at = at
            it.last = last
            it.from = from
            it.local = local
            it.taken = taken
            it.handed = ArrayList(handed)
            it.team = team
        }

    companion object {
        /** Commits for this program stand apart from the branches of bb. */
        const val REFS = "refs/${Product.OLD_ID}/"
    }
}

/** What the user has answered: values of the chosen options, own words, or both. */
class BbReply(val question: String, val chosen: List<String>, val words: String)

internal fun BbTask.uncertainty() =
    if (thread.isEmpty())
        tr(
            "Delivery unknown. bb returned no confirmed ID. Check bb before releasing this task. Nothing will be resent.",
            "Доставка неизвестна. Нет подтверждённого ID. Проверьте задачу в bb перед разблокировкой. Повторной отправки не будет.",
        )
    else
        tr(
            "The outcome is unknown. Continue checks the original task only. bb may still be working.",
            "Итог неизвестен. «Продолжить» проверит только исходную задачу. Работа в bb может продолжаться.",
        )
