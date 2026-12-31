// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.io.IOException
import java.nio.file.Files
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.git.*
import yuphy.desktop.application.port.*
import yuphy.desktop.domain.git.*
import yuphy.desktop.testing.*
import yuphy.engine.common.Cancel
import yuphy.engine.testing.FakeProvider

private class ReviewServer(var pull: PullRequest) : PullRequests {
    var count = 0
    var duplicate: Int? = null
    var failAfterCreate = false
    var failRead = false
    var merged: MergeMethod? = null
    var comment: PullNote? = null
    var source: String? = pull.revision.head

    override fun page(repo: String, after: String?, cancel: Cancel) =
        if (failRead) throw PullProblem("offline") else PullPage(listOf(pull), null)

    override fun details(repo: String, number: Int, cancel: Cancel) =
        PullDetails(pull, "", emptyList(), emptyList())

    override fun files(revision: PullRevision, cancel: Cancel) =
        listOf(PullFile("Example.kt", "modified", "@@ -1 +1 @@\n-base\n+next"))

    override fun branch(repo: String, branch: String, cancel: Cancel) =
        if (branch == "main") pull.revision.base else source

    override fun existing(draft: PullDraft, cancel: Cancel) = duplicate

    override fun create(draft: PullDraft, cancel: Cancel): Int {
        count++
        duplicate = pull.revision.number
        if (failAfterCreate) throw IOException()
        return pull.revision.number
    }

    override fun comment(revision: PullRevision, note: PullNote, cancel: Cancel) {
        comment = note
    }

    override fun merge(revision: PullRevision, method: MergeMethod, cancel: Cancel) {
        merged = method
        pull = pull.copy(state = PullState.MERGED)
    }
}

private fun refused(action: () -> Unit) {
    val failure = runCatching { action() }.exceptionOrNull()
    yes(failure is PullProblem || failure is Cancel.Cancelled, "expected refusal, got $failure")
}

fun pullActionTests() {
    val bench = Bench(FakeProvider(0))
    try {
        val app = bench.services
        val root = bench.taskRepo()
        val cancel = Cancel()
        val work = PullWorkspace(app, root, cancel)
        val trees = work.trees
        val task = trees.create(root, "main", "A", "private instructions", "feature/new")
        val file = Files.writeString(task.dir.resolve("Example.kt"), "next\n")
        sh(task.dir, "git", "commit", "-qam", "change")
        sh(root, "git", "remote", "add", "origin", "git@github.com:Fork/Demo.git")
        sh(root, "git", "remote", "add", "upstream", "https://github.com/Owner/Demo.git")
        val sample = pullSample()
        val revision = sample.revision.copy(head = trees.head(task.dir), base = task.base)
        val pull = sample.copy(revision = revision)
        val api = ReviewServer(pull)
        val actions = PullActions(work, api, cancel)
        val (source, target) = work.remotes()
        test(
            "Pulls: separate fetch and push destinations and multiple remotes are not interchangeable"
        ) {
            same("fork/demo", source.repo)
            same("owner/demo", target.repo)
            sh(
                root,
                "git",
                "remote",
                "set-url",
                "--push",
                "origin",
                "https://github.com/other/demo.git",
            )
            yes(!work.remotes().first().writable)
            refused { work.requireRemote(source) }
            sh(root, "git", "remote", "set-url", "--push", "origin", "git@github.com:Fork/Demo.git")
            work.requireRemote(source)
        }
        test("Pulls: bind only verified repository, task, fork, branch, base and exact SHA") {
            for (wrong in
                listOf(
                    revision.copy(head = task.base),
                    revision.copy(source = "other/demo"),
                    revision.copy(branch = "other"),
                    revision.copy(repo = "else/demo"),
                )) {
                same(null, work.snapshot(listOf(pull.copy(revision = wrong))).link(pull))
            }
            val snapshot = work.snapshot(listOf(pull))
            same(task, snapshot.job(pull)?.job)
            same(snapshot.links, PullWorkspace(app, task.dir, cancel).links.read())
            same(emptyList<PullLink>(), PullLinks(app, bench.dir).read())
            val after = pull.copy(revision = revision.copy(head = task.base))
            same(revision, work.snapshot(listOf(after)).link(after)?.revision)
            same(null, work.snapshot(listOf(after)).job(after))
            val second = pull.copy(revision = revision.copy(id = "PR_7", number = 7))
            same(2, work.snapshot(listOf(second)).links.size)
            fun shown() = TaskCatalog(app).rows(trees, root).single().pulls.map { it.revision }
            same(listOf(second.revision), shown())
            same(task, work.snapshot(listOf(pull)).job(pull)?.job)
            same(setOf(revision, second.revision), shown().toSet())
        }
        test("Pull center: remote selection, offline cache, blocked stale writes and recovery") {
            val services =
                object : AppServices by app {
                    override val pulls: PullRequests = api
                }
            val project = app.projects.describe(root)
            app.settings.update { it.copy(gitProjects = it.gitProjects + project.key()) }
            val scope = ProjectScope(services, project, ::runOnUi) {}
            val center = PullCenter(scope)
            try {
                onUi { center.reload() }
                waitFor("choose remote") { !center.busy }
                same(null, center.remote)
                same(2, center.remotes.size)
                onUi { center.reload(target) }
                waitFor("read PR") { !center.busy }
                same(pull, center.selected?.pull)
                api.failRead = true
                onUi { center.reload() }
                waitFor("offline") { !center.busy }
                same("offline", center.problem)
                same(pull, center.selected?.pull)
                onUi { center.merge(pull, MergeMethod.MERGE) }
                yes(!center.busy && !center.available && api.merged == null)
                api.failRead = false
                onUi {
                    center.reload()
                    center.stop()
                }
                yes(!center.available)
                onUi { center.reload() }
                waitFor("recover") { !center.busy }
                yes(center.available)
            } finally {
                onUi { scope.dispose() }
            }
        }
        test(
            "Pulls: dirty checkouts, unpublished commits and a missing confirmation block publication"
        ) {
            Files.writeString(file, "keep")
            refused { actions.prepare(task, source, target) }
            same("keep", Files.readString(file))
            Files.writeString(file, "next\n")
            api.source = null
            val plan = actions.prepare(task, source, target)
            yes(!plan.pushed && plan.commits.size == 1)
            refused { actions.push(plan, false) }
            refused { actions.publish(plan, plan.draft(), true) }
            api.source = revision.head
            same(0, api.count)
        }
        test(
            "Pulls: draft excludes private chat, rechecks head and recovers an accepted request without another POST"
        ) {
            val plan = actions.prepare(task, source, target)
            val draft = plan.draft()
            yes(plan.pushed && draft.draft && "private instructions" !in draft.body)
            refused { actions.publish(plan, draft, false) }
            refused { actions.publish(plan, draft.copy(repo = "else/demo"), true) }
            refused { actions.publish(plan, draft.copy(body = "ghp_" + "a".repeat(34)), true) }
            api.source = null
            refused { actions.publish(plan, draft, true) }
            same(0, api.count)
            api.source = revision.head
            api.failAfterCreate = true
            same(9, actions.publish(plan, draft, true))
            same(9, actions.publish(plan, draft, true))
            same(1, api.count)
        }
        test("Pulls: comments require confirmation, exact patch line and unchanged revision") {
            val note = PullNote("review", "Example.kt", 1)
            refused { actions.comment(pull, note, false) }
            refused { actions.comment(pull, note.copy(line = 2), true) }
            refused { actions.comment(pull, note.copy(text = "ghp_" + "a".repeat(34)), true) }
            api.pull = pull.copy(revision = revision.copy(head = task.base))
            refused { actions.comment(pull, note, true) }
            refused { actions.files(pull) }
            same(null, api.comment)
            api.pull = pull
            actions.comment(pull, note, true)
            same(note, api.comment)
        }
        test(
            "Pulls: no merge after base or head moved, new blocker, loss of rights or cancellation"
        ) {
            val method = MergeMethod.MERGE
            refused { actions.merge(pull, method, false) }
            for (changed in
                listOf(
                    pull.copy(revision = revision.copy(base = revision.head)),
                    pull.copy(revision = revision.copy(head = task.base)),
                    pull.copy(review = "CHANGES_REQUESTED"),
                    pull.copy(gate = "BLOCKED"),
                    pull.copy(queued = true),
                    pull.copy(methods = listOf(MergeMethod.REBASE)),
                    pull.copy(checksComplete = false),
                )) {
                api.pull = changed
                refused { actions.merge(pull, method, true) }
            }
            api.pull = pull
            refused {
                PullActions(work, api, Cancel().apply { cancel() }).merge(pull, method, true)
            }
            same(null, api.merged)
            actions.merge(pull, method, true)
            same(method, api.merged)
            same(
                PullState.MERGED,
                TaskCatalog(app).rows(trees, root).single().pulls.single { it.matches(pull) }.state,
            )
            same("base\n", Files.readString(root.resolve("Example.kt")))
            trees.verify(task)
        }
        test(
            "Pulls: removing a task folder leaves a historical receipt without access to the old chat"
        ) {
            trees.remove(task, true)
            val snapshot = work.snapshot(listOf(api.pull))
            same(task.id, snapshot.link(pull)?.task)
            same(null, snapshot.job(pull))
        }
    } finally {
        bench.close()
    }
}
