// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.bb.BoundThread
import yuphy.desktop.application.git.*
import yuphy.desktop.application.port.BbConnector
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.chat.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.infrastructure.bb.*
import yuphy.desktop.testing.*
import yuphy.engine.api.Access
import yuphy.engine.common.Cancel
import yuphy.engine.testing.FakeProvider

internal class DirectBench(val two: Boolean = false) : AutoCloseable {
    val b = Bench(FakeProvider(0))
    val root = b.taskRepo()
    val trees = TaskTrees(b.services)
    val a = BoundCli(trees.create(root, "main", "A", "Implement A", "agent/A"), "A")
    val all =
        if (two) listOf(a, BoundCli(trees.create(root, "main", "B", "Implement B", "agent/B"), "B"))
        else listOf(a)
    val home = Files.createTempDirectory("host")
    val local = BbConnections(b.services, BbCredentials(b.services.keys) { error("no HTTP") }, home)
    val app =
        object : AppServices by b.services {
            override val bb =
                object : BbConnector by local {
                    override fun connect(server: BbServer) =
                        all.single { it.server == server }.client()
                }
        }
    private val workspaces = mutableListOf<Workspace>()
    val store = SpecStore(app, root)

    init {
        b.settings.update { it.copy(bb = all.map { cli -> cli.server }) }
        for (cli in all) {
            val job = cli.job
            Files.writeString(
                Files.createDirectories(home.resolve(".bb-machines/" + cli.name))
                    .resolve("host-id"),
                cli.server.machine,
            )
            val spec =
                Specification(title = job.title, goal = job.goal)
                    .addCriterion(Criterion(expected = "works"))
            store.approve(
                job,
                Outline(
                    spec,
                    listOf(
                        Resource("Worker", "for-" + cli.name, Audience.WORK),
                        Resource("Reviewer", "review-only", Audience.REVIEW),
                    ),
                ),
                null,
                true,
            )
            BbWorkspace(app).verify(job, cli.server, "", Cancel())
        }
    }

    fun plan(cli: BoundCli = a, access: Access = Access.ASK) =
        BbDispatch.preview(
            app,
            cli.job,
            cli.server,
            checkNotNull(BbWorkspace(app).previous(cli.job)),
            access,
        )

    fun open(cli: BoundCli = a): Workspace {
        val w = Workspace(app, b.engine, app.projects.open(cli.job.dir), ::runOnUi, {})
        val history = TaskCatalog(app).history(cli.job)
        onUi { w.load(cli.job, history) }
        workspaces.add(w)
        return w
    }

    override fun close() {
        onUi { workspaces.forEach { it.dispose() } }
        b.close()
    }
}

private fun Workspace.result(): Message {
    waitFor("bb ending", 60) { !answers.anyBusy }
    return onUi { chat!!.messages.last() }
}

internal fun bbExecutionTests() {
    test(
        "bb worktrees: concurrent A and B, same file, separate permissions, cancellation and replies"
    ) {
        DirectBench(true).use { bench ->
            val a = bench.a
            val b = bench.all.last()
            val first = bench.open(a)
            val second = bench.open(b)
            a.running = true
            b.running = true
            val left = bench.plan()
            val right = bench.plan(b, Access.FULL)
            val main = bench.root.resolve("Example.kt")
            Files.writeString(main, "uncommitted")
            onUi {
                first.chat!!
                    .messages
                    .add(
                        Message().apply {
                            role = Message.USER
                            text = "private-history"
                        }
                    )
                second.selection.choose(access = "full")
                yes(first.bbExecution.start(left, left.mode))
                yes(!first.bbExecution.start(left, left.mode))
                yes(second.bbExecution.start(right, right.mode))
            }
            waitFor("both bb threads", 60) { a.shown && b.shown }
            onUi { first.answers.stop() }
            waitFor("only A stopped", 30) { a.stopped }
            yes(!b.stopped)
            b.running = false
            val cancelled = first.result()
            val success = second.result()
            yes(cancelled.stopped && !cancelled.bbTask!!.open, cancelled.error.orEmpty())
            yes(success.done && !success.stopped && success.error == null, success.error.orEmpty())
            same("reply-B", success.plain)
            same(null, success.usage)
            same("uncommitted", Files.readString(main))
            for (cli in bench.all) {
                same("result-" + cli.name, Files.readString(cli.job.dir.resolve("Example.kt")))
                same(1, cli.spawn)
                val prompt = cli.prompts.single()
                yes("for-" + cli.name in prompt && cli.job.id in prompt)
                yes("private-history" !in prompt && "review-only" !in prompt)
                yes(
                    cli.calls
                        .single { "spawn" in it }
                        .contains(if (cli == a) "accept-edits" else "full")
                )
            }
            onUi {
                second.answers.retry()
                yes(!second.answers.busy)
            }
            yes(bench.b.provider.requests.isEmpty())
        }
    }
    test("bb worktrees: interrupted log, restart, previous ID and no duplicated history") {
        DirectBench().use { bench ->
            val w = bench.open()
            val plan = bench.plan()
            val cli = bench.a
            cli.issue = "disconnect"
            onUi { yes(w.bbExecution.start(plan, plan.mode)) }
            val first = w.result()
            yes(first.bbTask!!.open && first.error != null && !first.stopped)
            same("reply-A", first.plain)
            val thread = first.bbTask!!.thread
            onUi {
                yes(w.conversations.saveAtOnce())
                w.dispose()
            }
            val next = bench.open()
            same(thread, onUi { next.chat!!.messages.last().bbTask!!.thread })
            cli.issue = ""
            val calls = cli.calls.size
            onUi {
                next.selection.choose(access = "full")
                next.answers.retry()
            }
            yes(next.result().bbTask!!.open)
            same(calls, cli.calls.size)
            onUi {
                next.selection.choose(access = "ask")
                next.answers.retry()
            }
            val answer = next.result()
            yes(!answer.bbTask!!.open && answer.error == null, answer.error.orEmpty())
            same("reply-A", answer.plain)
            same(1, cli.spawn)
            same(2, onUi { next.chat!!.messages.size })
            onUi {
                next.answers.retry()
                yes(!next.answers.anyBusy)
            }
        }
    }
    test(
        "bb worktrees: ambiguous send has no second attempt or chat fallback, unlock requires the exact run"
    ) {
        DirectBench().use { bench ->
            val w = bench.open()
            val plan = bench.plan()
            bench.a.issue = "unknown"
            onUi { yes(w.bbExecution.start(plan, plan.mode)) }
            val answer = w.result()
            val task = answer.bbTask!!
            yes(task.open && task.thread.isEmpty() && !answer.stopped)
            same(TaskStatus.WAITING, taskStatus(w.chat, false, false, null))
            val another = bench.plan()
            onUi {
                w.answers.retry()
                w.answers.submit("new")
                yes(!w.bbExecution.start(another, another.mode))
                yes(!w.bbExecution.release("other"))
                yes(w.bbExecution.release(task.execution))
                yes(!w.bbExecution.start(plan, plan.mode))
                yes(!w.answers.anyBusy)
            }
            same(1, bench.a.spawn)
            yes(bench.b.provider.requests.isEmpty())
        }
    }
    test("bb worktrees: a spawn receipt for a different environment never unlocks a log or retry") {
        DirectBench().use { bench ->
            val w = bench.open()
            val plan = bench.plan()
            bench.a.issue = "foreign-spawn"
            onUi { yes(w.bbExecution.start(plan, plan.mode)) }
            val answer = w.result()
            val task = answer.bbTask!!
            yes(task.open && task.thread.isEmpty() && answer.error != null)
            onUi { yes(!w.bbExecution.resume()) }
            same(1, bench.a.spawn)
            yes(!bench.a.shown && answer.parts.isEmpty())
        }
    }
    test(
        "bb worktrees: stale approval, new HEAD, revoked registration, read only and attachments never send"
    ) {
        DirectBench().use { bench ->
            val w = bench.open()
            blocked { bench.plan(access = Access.READ) }
            blocked { bench.plan(access = Access.EDIT) }
            val initial = bench.plan()
            val job = bench.a.job
            val attachment = Files.writeString(bench.root.resolve("note.txt"), "local only")
            onUi {
                yes(!w.bbExecution.start(initial, "full"))
                w.draft.attach(listOf(attachment))
                yes(!w.bbExecution.start(initial, initial.mode))
                w.draft.detach(w.draft.files.single())
            }
            val old = initial.revision
            bench.store.approve(
                job,
                old.outline.copy(spec = old.outline.spec.copy(title = "changed")),
                old.key,
                true,
            )
            onUi { yes(w.bbExecution.start(initial, initial.mode)) }
            yes(w.result().error != null)
            val plan = bench.plan()
            val registration = bench.home.resolve(".bb-machines/A/host-id")
            Files.writeString(registration, "other")
            onUi { yes(w.bbExecution.start(plan, plan.mode)) }
            yes(w.result().error != null)
            Files.writeString(registration, bench.a.server.machine)
            val beforeCommit = bench.plan()
            sh(job.dir, "git", "commit", "-q", "--allow-empty", "-m", "move")
            onUi { yes(w.bbExecution.start(beforeCommit, beforeCommit.mode)) }
            yes(w.result().error != null)
            same(0, bench.a.spawn)
            yes(bench.b.provider.requests.isEmpty())
        }
    }
    test("bb worktrees: ready does not allow a spawn during host or folder removal") {
        DirectBench().use { bench ->
            val w = bench.open()
            for (issue in listOf("before-removal", "before-teardown")) {
                bench.a.issue = issue
                val plan = bench.plan()
                onUi { yes(w.bbExecution.start(plan, plan.mode)) }
                val answer = w.result()
                yes(answer.error != null && !answer.bbTask!!.open, issue)
                same(0, bench.a.spawn)
            }
        }
    }
    test(
        "bb worktrees: show must confirm Git and worktree flags before reading the first or resumed log"
    ) {
        DirectBench().use { bench ->
            val cli = bench.a
            val w = bench.open()
            val plan = bench.plan()
            val issues =
                listOf("isWorktree", "isGitRepo").flatMap { listOf(it, "absent-$it", "text-$it") } +
                    listOf("host-removal", "teardown")
            for ((index, issue) in issues.withIndex()) {
                cli.issue = issue
                onUi {
                    if (index == 0) yes(w.bbExecution.start(plan, plan.mode))
                    else yes(w.bbExecution.resume())
                }
                val answer = w.result()
                yes(answer.error != null && answer.bbTask!!.open && answer.parts.isEmpty(), issue)
                same("thread-A", answer.bbTask!!.thread)
                yes(cli.calls.none { it.take(2) == listOf("thread", "log") }, issue)
                same(1, cli.spawn)
            }
            cli.issue = ""
            onUi { yes(w.bbExecution.resume()) }
            same("reply-A", w.result().plain)
            same(1, cli.spawn)
        }
    }
    test(
        "bb worktrees: idle does not confirm completion while work remains or counts are unknown"
    ) {
        DirectBench().use { bench ->
            val cli = bench.a
            val w = bench.open()
            val plan = bench.plan()
            val issues =
                listOf("queuedMessageCount", "activeBackgroundAgentCount").flatMap {
                    listOf(it, "absent-$it", "text-$it")
                }
            for ((index, issue) in issues.withIndex()) {
                cli.issue = issue
                onUi {
                    if (index == 0) yes(w.bbExecution.start(plan, plan.mode))
                    else yes(w.bbExecution.resume())
                }
                val answer = w.result()
                yes(answer.error != null && answer.bbTask!!.open && !answer.stopped, issue)
                same("reply-A", answer.plain)
                same(1, cli.spawn)
            }
            cli.issue = ""
            onUi { yes(w.bbExecution.resume()) }
            val done = w.result()
            yes(done.done && done.error == null && !done.bbTask!!.open)
            same("reply-A", done.plain)
            same(1, cli.spawn)
        }
    }
    test("bb worktrees: incomplete, foreign or more privileged threads cannot contribute events") {
        DirectBench().use { bench ->
            val cli = bench.a
            val w = bench.open()
            val plan = bench.plan()
            cli.issue = "hostId"
            onUi { yes(w.bbExecution.start(plan, plan.mode)) }
            yes(w.result().bbTask!!.open)
            for (issue in
                listOf(
                    "id",
                    "path",
                    "branchName",
                    "missing",
                    "permissions",
                    "missing-mode",
                    "archivedAt",
                    "deletedAt",
                    "threadId",
                    "extra",
                    "other-model",
                    "foreign-event",
                    "repeated",
                )) {
                cli.issue = issue
                onUi { yes(w.bbExecution.resume()) }
                val m = w.result()
                yes(m.error != null && m.bbTask!!.open && m.parts.isEmpty(), issue)
            }
            cli.issue = ""
            cli.dropLog.set(true)
            onUi { yes(w.bbExecution.resume()) }
            same("reply-A", w.result().plain)
            same(1, cli.spawn)
            yes(!BoundThread.validId("C:folder"))
            yes(!BoundThread.validId("--derived"))
        }
    }
}
