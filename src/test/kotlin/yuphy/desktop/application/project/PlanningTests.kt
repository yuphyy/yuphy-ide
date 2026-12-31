// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import yuphy.desktop.application.git.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.settings.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.testing.*
import yuphy.engine.llm.Provider
import yuphy.engine.testing.FakeProvider

internal fun planningTests() {
    test(
        "Plans use model and connection IDs and pin role-specific versions without granting access"
    ) {
        val first = Connection("main", "Same", Provider.CODEX, "default")
        val second = first.copy(id = "other")
        val settings = Settings().withConnections(listOf(first, second))
        val choices = settings.reviewersForTrial().filter { it.team == null }
        val worker = choices.first { it.connection.id == "main" }
        val reviewer = choices.first { it.connection.id == "other" }
        val picks = Recipients("main/default", reviewer.key)
        val assigned = settings.staffing(picks)
        yes(assigned.current(settings))
        yes(
            assigned.permits(
                settings,
                Outline(),
                picks.worker,
                "alone",
                reviewer.key,
                Automation(review = true),
                false,
            )
        )
        yes(
            !assigned.permits(
                settings,
                Outline(),
                picks.worker,
                "alone",
                worker.key,
                Automation(review = true),
                false,
            )
        )
        yes(!assigned.current(settings.withConnections(listOf(first))))
        yes(!assigned.fits(Outline(worker = "other/default")))
        val source = InputVersion("profile", "backend", "v1", "team", "read", "worker")
        val pinned = settings.staffing(picks, listOf(source))
        yes(pinned.current(settings, listOf(source)))
        yes(!pinned.current(settings))
        for (changed in
            listOf(
                source.copy(acl = "deny"),
                source.copy(owner = "else"),
                source.copy(version = "v2"),
                source.copy(role = "reviewer"),
            )) {
            yes(!pinned.current(settings, listOf(changed)))
        }
    }
    test("A running task cannot roll back later recipients or re-enable automatic review") {
        TrialFixture().use { f ->
            val store = SpecStore(f.app, f.repo)
            val old = Recipients("old/model")
            val next = Recipients("new/model")
            val start =
                Development(
                    "rev",
                    Automation(review = true),
                    listOf(Turn(Stage.WORK, 0, f.a.base, "start")),
                )
            store.journal(f.a, null, start, old)
            store.options(f.a, Automation(), next)
            val end = start.copy(turns = start.turns + Turn(Stage.CHECK, 0, f.a.base, "end"))
            store.journal(f.a, start, end, old)
            val saved = SpecStore(f.app, f.repo).runs(f.a)
            same(next, saved.recipients)
            same(false, saved.options?.review)
            same(end, saved.sessions.single())
        }
    }

    test("A late dispatch cannot borrow the next assignee or bypass an unresolved dependency") {
        TrialFixture().use { f ->
            val settings = f.app.settings.value
            val worker = settings.reviewersForTrial().first { it.team == null }
            val target = worker.connection.id + "/" + worker.model
            val roles = settings.staffing(Recipients(target))
            val plan = f.store.assign(f.a, null, roles).plans.getValue(f.a.id)
            val guard = PlanGuard(f.app)
            guard.verify(f.a, null, target, "alone", true, plan.assignmentStamp)
            blocked { guard.verify(f.a, null, "other/model", "alone", false, null) }
            f.store.add(f.git, f.a, f.b)
            blocked { guard.verify(f.a, null, target, "alone", false, null) }
            f.store.remove(f.a, f.store.read().links.single())
            blocked { f.store.assign(f.a, plan, null) }
            val next =
                f.store.assign(f.a, f.store.read().plans[f.a.id], null).plans.getValue(f.a.id)
            blocked { guard.verify(f.a, null, target, "alone", true, plan.assignmentStamp) }
            guard.verify(f.a, null, target, "alone", true, next.assignmentStamp)
            yes(f.bench.provider.requests.isEmpty())
        }
    }
    test("Clearing an assignment cannot give the previous worker private review materials") {
        TrialFixture().use { f ->
            val settings = f.app.settings.value
            val actor = settings.reviewersForTrial().first { it.team == null }
            val worker = actor.connection.id + "/" + actor.model
            val picks = Recipients(worker)
            val plan = f.store.assign(f.a, null, settings.staffing(picks)).plans.getValue(f.a.id)
            val store = SpecStore(f.app, f.repo)
            val task =
                Specification("Review", "Test")
                    .addCriterion(Criterion(expected = "15%", method = Method.REVIEW))
            val note = Resource("Private", "For reviewers", Audience.REVIEW)
            val version = store.approve(f.a, Outline(task, resources = listOf(note)), null, true)
            val matrix = checkNotNull(SpecificationChecks(f.app, f.git).matrix(f.a))
            val client = SpecAssistant(f.app, f.git)
            val preview = client.review(actor, matrix, worker = true)
            yes(!preview.data.contains(note.text))
            val execution =
                Development(
                    version.key,
                    Automation(),
                    listOf(Turn(Stage.WORK, 0, f.a.base, "time")),
                    RunAssignment(worker, "alone", "", "ask", "", "", plan.assignmentStamp),
                )
            store.journal(f.a, null, execution, picks)
            f.store.assign(f.a, plan, null)
            blocked { client.send(preview) }
            blocked { client.review(actor, matrix) }
            yes(f.bench.provider.requests.isEmpty())
        }
    }
    test("Plan records check actual values before JSON escaping") {
        val b = Bench(FakeProvider(0))
        try {
            for (value in listOf("sample-credential=", "sample-quote\"here")) {
                val app =
                    object : yuphy.desktop.application.AppServices by b.services {
                        override val providerKeys =
                            yuphy.desktop.application.settings.ProviderKeys(
                                object : yuphy.desktop.application.port.KeyStore {
                                    override fun get(name: String) = value

                                    override fun set(name: String, value: String) =
                                        error("No writes")
                                }
                            )
                    }
                val store = DependencyStore(app, b.dir)
                blocked { store.createPlan("Private", "Test $value", PlanPriority.NORMAL, "") }
                yes(store.read().plans.isEmpty())
            }
        } finally {
            b.close()
            b.provider.close()
        }
    }
    test("Local plans survive restart and binding without a synthetic repository, model or chat") {
        val b = Bench(FakeProvider(0))
        try {
            val app = b.services
            val root = Files.createDirectory(b.dir.resolve("План работ"))
            val store = DependencyStore(app, root)
            val a =
                store
                    .createPlan("Итого", "15%", PlanPriority.HIGH, "2028-02-29")
                    .plans
                    .values
                    .single()
            val both = store.createPlan("Итого", "20%", PlanPriority.NORMAL, "")
            val next = both.plans.values.single { it.id != a.id }
            val trees = TaskTrees(app)
            val foreign =
                DependencyStore(app, b.dir)
                    .createPlan("Also", "Local", PlanPriority.NORMAL, "")
                    .plans
                    .values
                    .single()
            blocked { store.createPlan("Bad", "Date", PlanPriority.LOW, "2027-02-29") }
            blocked { store.link(trees, next.ref, foreign.ref) }
            blocked { store.link(trees, a.ref, a.ref) }
            store.link(trees, next.ref, a.ref)
            blocked { store.link(trees, a.ref, next.ref) }
            blocked { store.link(trees, next.ref, a.ref) }
            val draft = SpecDraft(Outline(Specification("Итого", "15%")))
            SpecStore(app, root, a.id).draft(null, draft)
            same(null, SpecStore(app, root, next.id).read(null).draft)
            same(null, SpecStore(app, root).read(null).draft)
            val reopened = DependencyStore(app, root)
            val data = reopened.archivePlan(a, true)
            yes(next.id in data.evaluate(data.planningProgress(), emptyMap()).blocked)
            same(
                TaskOutcome.ARCHIVED,
                data.evaluate(data.planningProgress(), emptyMap()).outcome(a.id),
            )
            val restored =
                reopened.archivePlan(data.plans.getValue(a.id), false).plans.getValue(a.id)
            blocked { reopened.bind(trees, restored, "main", "", "", false) }
            yes(Files.list(root).use { it.findAny().isEmpty })
            sh(root, "git", "init", "-q", "-b", "main")
            sh(root, "git", "commit", "--allow-empty", "-qm", "base")
            blocked { reopened.bind(trees, restored, "main", "main", "", true) }
            sh(root, "git", "branch", "qa")
            blocked { reopened.bind(trees, restored, "main", "qa/one", "", true) }
            yes(trees.list(root).isEmpty())
            same(restored, reopened.read().plans[a.id])
            val (task, changed) = reopened.bind(trees, restored, "main", "feature/total", "", true)
            trees.verify(task)
            same(a.id, task.id)
            same(a.id, changed.forTask(next.id).single().predecessor)
            same(draft, SpecStore(app, root).read(task).draft)
            yes(changed.plans.getValue(task.id).bound)
            blocked { reopened.bind(trees, restored, "main", "other", "", true) }
            yes(b.provider.requests.isEmpty())
        } finally {
            b.close()
            b.provider.close()
        }
    }
    test("Board priority and deadline do not change approved requirements or evidence") {
        TrialFixture().use { f ->
            val store = DependencyStore(f.app, f.repo)
            val specs = SpecStore(f.app, f.repo)
            val base = Specification("VAT", "15%").addCriterion(Criterion(expected = "correct"))
            val first = specs.approve(f.a, Outline(base), null, true)
            val checks = SpecificationChecks(f.app, TaskTrees(f.app))
            val m = checkNotNull(checks.matrix(f.a))
            checks.manual(m, base.criteria.single(), true, "15%")
            val id = f.a.id
            val plan = store.schedule(f.a, null, PlanPriority.HIGH, "2029-03-01").plans.getValue(id)
            val updated = store.schedule(f.a, plan, PlanPriority.LOW, "").plans.getValue(id)
            blocked { store.schedule(f.a, plan, PlanPriority.NORMAL, "") }
            yes(updated.events.size > plan.events.size)
            val change = Outline(base.copy(goal = "20%"))
            specs.draft(f.a, SpecDraft(change))
            same(first, specs.current(f.a))
            same(Status.PASS, checks.matrix(f.a)!!.rows.single().status)
            specs.approve(f.a, change, first.key, true)
            same(Status.STALE, checks.matrix(f.a)!!.rows.single().status)
            blocked { specs.read(f.a.copy(goal = "20%")) }
            yes(f.bench.provider.requests.isEmpty())
        }
    }
}
