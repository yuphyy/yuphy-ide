// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.util.UUID
import yuphy.desktop.application.git.*
import yuphy.desktop.domain.chat.*
import yuphy.desktop.testing.*
import yuphy.engine.common.Lang
import yuphy.engine.testing.FakeProvider

private fun task(id: String) =
    WorkTask(id, "project", "common", "sha", "branch-$id", "dir-$id", "Title", "goal")

internal fun taskDependencyTests() {
    val a = task("A")
    val b = task("B")
    val c = task("C")
    val d = task("D")
    val chain = TaskDependencies().add(b, a).add(c, b)
    val answer =
        Message().apply {
            role = Message.ASSISTANT
            done = true
            started = 234
        }
    val chat = Chat().apply { messages.add(answer) }
    val finished = TaskRow(a, chat).progress(chat, false, false)
    val accepted = TaskDecision(true, "head", finished.reply)
    val verified = mapOf(a.id to true, b.id to true)
    val progress = listOf(a, b, c, d).associate { it.id to finished }
    test(
        "Dependencies use IDs, refuse duplicates, self, foreign projects and cycles of any depth"
    ) {
        blocked { chain.add(a, a) }
        blocked { chain.add(b, a) }
        blocked { chain.add(a, b) }
        blocked { chain.add(a, c) }
        blocked { chain.add(b, d.copy(repository = "somewhere")) }
        blocked { chain.add(b, d.copy(common = "different")) }
        val longChain = TaskDependencies((1..12000).map { Dependency("$it", "${it-1}", "task") })
        blocked { longChain.add(task("0"), task("12000")) }
        same(12000, longChain.evaluate(emptyMap(), emptyMap()).blocked.size)
        same(listOf("A"), chain.forTask("B").map { it.predecessor })
        same(1, chain.remove(chain.forTask("B").single()).links.size)
        same(2, chain.links.size)
    }
    test("Only accepted results release direct and transitive dependencies, including a join") {
        val data = chain.copy(decisions = mapOf("B" to accepted))
        val before = data.evaluate(progress, verified)
        same(TaskOutcome.REVIEW, before.outcome("A"))
        same(setOf("B", "C"), before.blocked)
        same(TaskOutcome.BLOCKED, before.outcome("B"))
        same(TaskOutcome.REVIEW, before.outcome("D"))
        val ready = data.copy(decisions = data.decisions + ("A" to accepted))
        same(emptySet(), ready.evaluate(progress, verified).blocked)
        same(setOf("C"), ready.add(c, d).evaluate(progress, verified).blocked)
        same(setOf("B", "C"), ready.evaluate(progress, verified - "A").blocked)
        same(setOf("B", "C"), ready.evaluate(progress - "A", verified).blocked)
        same(setOf("B", "C"), ready.evaluate(progress, verified + ("A" to false)).blocked)
        val changed = finished.copy(reply = finished.reply.copy(started = 567))
        same(setOf("B", "C"), ready.evaluate(progress + ("A" to changed), verified).blocked)
        val rejected =
            ready.copy(decisions = ready.decisions + ("A" to accepted.copy(accepted = false)))
        same(TaskOutcome.REJECTED, rejected.evaluate(progress, verified).outcome("A"))
        same(setOf("B", "C"), rejected.evaluate(progress, verified).blocked)
    }
    test(
        "Agent failure, cancellation, requests for approval and archive override an old decision"
    ) {
        val data = chain.copy(decisions = mapOf("A" to accepted))
        fun checkOutcome(expected: TaskOutcome, busy: Boolean = false, waiting: Boolean = false) {
            val state = TaskRow(a, chat).progress(chat, busy, waiting)
            val report = data.evaluate(progress + ("A" to state), verified)
            same(expected, report.outcome("A"))
            yes("B" in report.blocked)
        }
        checkOutcome(TaskOutcome.ACTIVE, true)
        checkOutcome(TaskOutcome.WAITING, true, true)
        answer.error = "failure"
        checkOutcome(TaskOutcome.FAILED)
        answer.error = null
        answer.stopped = true
        checkOutcome(TaskOutcome.STOPPED)
        answer.stopped = false
        answer.done = false
        checkOutcome(TaskOutcome.STOPPED)
        answer.done = true
        answer.parts.add(
            AnswerPart().apply {
                tool = "Bash"
                state = "ok"
                exitCode = 1
            }
        )
        checkOutcome(TaskOutcome.FAILED)
        answer.parts.clear()
        chat.archived = true
        checkOutcome(TaskOutcome.ARCHIVED)
        chat.archived = false
        same(setOf("C"), data.evaluate(progress, verified).blocked)
        try {
            Lang.set("ru")
            same("Результат не проверен", TaskOutcome.REVIEW.label())
            Lang.set("en")
            same("Result rejected", TaskOutcome.REJECTED.label())
        } finally {
            Lang.set("en")
        }
    }
    test(
        "Project dependencies survive restart, removal and a missing receipt without changing 1.6 chat history"
    ) {
        val bench = Bench(FakeProvider(0))
        try {
            val repo = bench.taskRepo()
            val trees = TaskTrees(bench.services)
            val first = trees.create(repo, "main", "Бронь", "first")
            val next = trees.create(repo, "main", "Бронь", "next")
            val store = DependencyStore(bench.services, repo)
            val other = Files.createDirectory(bench.dir.resolve("other"))
            sh(other, "git", "init", "-q", "-b", "main")
            sh(other, "git", "commit", "-qm", "base", "--allow-empty")
            val foreign = trees.create(other, "main", "A", "foreign")
            val legacy =
                bench.services
                    .dataDir()
                    .resolve(bench.services.projects.describe(first.dir).key())
                    .resolve("state.json")
            Files.createDirectories(legacy.parent)
            val json =
                """{"chats":[{"id":"${first.id}","title":"Старый чат","messages":[{"role":"assistant","text":"ok","done":true}]}]}"""
            Files.writeString(legacy, json)
            same(TaskDependencies(), store.read())
            val linked = store.add(trees, next, first)
            same(linked, DependencyStore(bench.services, repo).read())
            same(TaskDependencies(), DependencyStore(bench.services, other).read())
            blocked { store.add(trees, next, foreign) }
            blocked { store.add(trees, next, first.copy(id = UUID.randomUUID().toString())) }
            blocked { store.add(trees, first, next) }
            blocked { store.add(trees, next, first) }
            same(linked, store.read())
            val review = TaskReview(trees)
            val view = review.inspect(first)
            val row = TaskCatalog(bench.services).rows(trees, repo).first { it.task == first }
            val done = row.progress(row.saved, false, false)
            same(TaskStatus.DONE, done.status)
            val approved = store.decide(trees, view, done, true)
            val report = TaskOverlaps(review).scan(repo, listOf(first, next))
            same(mapOf(first.id to true), approved.verifyDecisions(trees, report, emptyMap()))
            val edit = Files.writeString(first.dir.resolve("Example.kt"), "changed")
            blocked { store.decide(trees, view, done, true) }
            blocked { store.decide(trees, review.inspect(first), done, true) }
            same(mapOf(first.id to false), approved.verifyDecisions(trees, report, emptyMap()))
            sh(first.dir, "git", "add", edit.fileName.toString())
            sh(first.dir, "git", "commit", "-qm", "work")
            same(mapOf(first.id to false), approved.verifyDecisions(trees, report, emptyMap()))
            same(approved, store.read())
            trees.remove(first, true)
            val again = DependencyStore(bench.services, repo).read()
            val link = again.forTask(next.id).single()
            same("Бронь", link.title)
            val broken = again.evaluate(mapOf(next.id to done), emptyMap())
            same(TaskOutcome.BROKEN, broken.outcome(link.predecessor))
            yes(next.id in broken.blocked)
            blocked { store.add(trees, next, first) }
            yes(store.remove(next, link).links.isEmpty())
            same(json, Files.readString(legacy))
            same("Старый чат", TaskCatalog(bench.services).history(first).chats.single().title)
            same("", sh(repo, "git", "status", "--porcelain"))
            same(first.base, trees.head(repo))
            yes(bench.provider.requests.isEmpty())
        } finally {
            bench.close()
            bench.provider.close()
        }
    }
}
