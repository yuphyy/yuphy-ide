// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import yuphy.desktop.application.git.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.testing.*
import yuphy.engine.testing.FakeProvider

private fun brief(item: Criterion = Criterion(expected = "works")) =
    Specification(title = "List", goal = "Filter tickets")
        .addRequirement(Requirement(text = "Filter by state"))
        .addCriterion(item.copy(links = listOf("REQ-01")))

internal fun specificationTests() {
    test(
        "TASK.md round trips Cyrillic, code, unknown sections, links, priority and monotonic IDs"
    ) {
        val spec =
            brief(
                    Criterion(
                        expected = "line 1\nline 2",
                        given = "entry",
                        action = "edit",
                        verify = "C:\\new",
                        method = Method.COMBINED,
                        command = "git status",
                    )
                )
                .copy(
                    description = "Пример\n~~~kt\n## Goal\n~~~",
                    extra = "## Notes\n| A | B |",
                    limits = "Safe",
                )
                .addRequirement(
                    Requirement(text = "Отчёт", group = "Экспорт", priority = Priority.COULD)
                )
                .addCriterion(
                    Criterion(
                        expected = "OK",
                        links = listOf("REQ-02", "REQ-01"),
                        integration = true,
                    )
                )
        same(spec, TaskMarkdown.parse(TaskMarkdown.render(spec)))
        val deleted = spec.removeRequirement("REQ-02").copy(criteria = spec.criteria.take(1))
        val restored = TaskMarkdown.parse(TaskMarkdown.render(deleted))
        same("REQ-03", restored.addRequirement().requirements.last().id)
        same("AC-03", restored.addCriterion().criteria.last().id)
        val applied = restored.withTemplate(spec)
        same(listOf("REQ-04", "REQ-03"), applied.criteria.last().links)
        same(null, applied.issue(true))
        yes(applied.copy(criteria = emptyList()).issue(true) != null)
        yes(
            applied
                .copy(criteria = applied.criteria.map { it.copy(required = false) })
                .issue(true) != null
        )
    }

    test(
        "Markdown imports numbered checkboxes and tabular cases without proof and rejects ambiguous input"
    ) {
        val text =
            "# Test\n## Goal\nStart\n## Requirements\n- Row\n## Acceptance criteria\n- [x] AC-04 — Done\n  links: REQ-01\n## Verification\n- AC-04 — Read"
        val spec = TaskMarkdown.parse(text)
        same("Read", spec.criteria.single().verify)
        same("AC-04", spec.criteria.single().id)
        same(Status.MANUAL, assess(spec.criteria.single(), emptyList(), "v").status)
        same(spec, TaskMarkdown.parse(TaskMarkdown.render(spec)))
        val table =
            TaskMarkdown.parse(
                "# Table\n## Acceptance criteria\n|ID|Expected|\n|---|---|\n|AC-03|Rows|"
            )
        same("Rows", table.criteria.single().expected)
        blocked { TaskMarkdown.parse(text.replace("REQ-01", "REQ-34")) }
        blocked { TaskMarkdown.parse(text + "\n## Goal\nOverwrite") }
        blocked { TaskMarkdown.parse(text + "\n~~~\nbroken") }
        blocked {
            TaskMarkdown.parse(
                "# Duplicates\n## Acceptance criteria\n- AC-01: First\n- AC-01: Next"
            )
        }
    }

    test(
        "A combined criterion needs all evidence, worker claims, missing exits and older revisions never pass"
    ) {
        val item = brief(Criterion(expected = "event", method = Method.COMBINED)).criteria.single()
        fun proof(kind: String) = Proof("job", item.id, "stamp", kind, Status.PASS, "reason")
        val history = listOf(proof("worker"), proof("human"), proof("review"))
        yes(assess(item, history, "stamp").blocks)
        val all = history + proof("test")
        same(Status.PASS, assess(item, all, "stamp").status)
        same(Status.STALE, assess(item, all, "new").status)
        same(
            Status.FAIL,
            assess(item, all + proof("review").copy(status = Status.FAIL), "stamp").status,
        )
        same(Status.BLOCKED, assess(item, all, "stamp", true).status)
        for (state in TrialCheckState.entries) yes(
            CommandCheck("git", state).status() != Status.PASS
        )
    }

    test(
        "Project drafts, versions, skills and resources stay local, filtered and bound to the correct task"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val books = SpecStore(app, repo)
                val materials = Materials(app, repo)
                val file = repo.resolve("Статус заявки.md")
                Files.writeString(file, "project contract")
                val context = materials.file(file).copy(audience = Audience.WORK)
                val skill = materials.skills().first().copy(audience = Audience.REVIEW)
                val outline = Outline(brief(), listOf(context, skill))
                val draft = SpecDraft(outline, request = "initial")
                books.draft(a, draft)
                same(draft, SpecStore(app, repo).read(a).draft)
                same(null, books.current(a))
                same(null, books.read(b).draft)
                blocked { books.approve(a, outline, null, false) }
                val first = books.approve(a, outline, null, true)
                yes(
                    "project contract" in first.brief(false) &&
                        "project contract" !in first.brief(true)
                )
                yes(skill.name in first.brief(true) && skill.name !in first.brief(false))
                same(first, SpecStore(app, repo).current(a))
                blocked { books.approve(a, outline, null, true) }
                books.template("basic", outline.spec)
                books.profile("project", listOf(skill))
                same("project", books.presets().profiles.getValue("project").single().inherited)
                same(outline.spec, books.presets().templates.getValue("basic"))
                val exported = repo.resolve("TASK.md")
                materials.export(exported, TaskMarkdown.render(outline.spec))
                blocked { materials.export(exported, "another") }
                same(outline.spec, TaskMarkdown.parse(materials.importTask(exported)))
                for (path in listOf(".env", "ignored.local", "leak.txt")) {
                    val p = repo.resolve(path)
                    Files.writeString(p, if (path == "leak.txt") "password=private" else "internal")
                    blocked { materials.file(p) }
                }
                blocked { materials.file(a.dir.resolve("Example.kt")) }
                blocked { books.draft(b, draft.copy(request = "test-key")) }
                Files.writeString(file, "different")
                blocked { books.current(a) }
                val second =
                    books.approve(a, outline.copy(resources = emptyList()), first.key, true)
                same(listOf(first, second), books.read(a).versions)
            }
        }
    }

    test(
        "Only an approved role snapshot reaches the worker, never a later draft or reviewer materials"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val books = SpecStore(app, repo)
                val outline =
                    Outline(
                        brief(),
                        listOf(
                            Resource("worksheet", "work-example", Audience.WORK),
                            Resource("review", "review-example", Audience.REVIEW),
                        ),
                    )
                books.approve(a, outline, null, true)
                books.draft(
                    a,
                    SpecDraft(outline.copy(spec = brief().copy(goal = "future-example"))),
                )
                val workspace = bench.workspace(a.dir)
                try {
                    bench.provider.then(FakeProvider.text("done"))
                    onUi {
                        workspace.load(a)
                        workspace.answers.submit(workspace.draft.text)
                    }
                    waitFor("worker received specification", 40) {
                        bench.provider.requests.isNotEmpty() && !workspace.answers.anyBusy
                    }
                    val body = bench.provider.last().toString()
                    yes(
                        "AC-01" in body &&
                            "work-example" in body &&
                            "future-example" !in body &&
                            "review-example" !in body
                    )
                } finally {
                    onUi { workspace.dispose() }
                }
            }
        }
    }

    test("Manual proof cannot follow a new revision, branch tip or dirty workspace") {
        TrialFixture().use { f ->
            with(f) {
                independent()
                val books = SpecStore(app, repo)
                val revision = books.approve(a, Outline(brief()), null, true)
                val checks = SpecificationChecks(app, git)
                val matrix = checkNotNull(checks.matrix(a))
                blocked { build() }
                blocked { decide(a, true) }
                val item = matrix.rows.single().criterion
                checks.manual(matrix, item, true, "saw result")
                decide(a, true)
                same(revision.key, store.read().decisions[a.id]?.specification)
                Files.writeString(a.dir.resolve("Example.kt"), "updated")
                same(Status.BLOCKED, checks.matrix(a)!!.rows.single().status)
                sh(a.dir, "git", "add", ".")
                sh(a.dir, "git", "commit", "-qm", "next")
                same(Status.STALE, checks.matrix(a)!!.rows.single().status)
                blocked { checks.manual(matrix, item, true, "stale") }
                books.approve(a, Outline(brief().copy(goal = "New")), revision.key, true)
                blocked { decide(a, true) }
                same(1, books.read(a).proofs.size)
            }
        }
    }

    test(
        "Test commands require confirmation and access, and exit codes are bound to the source commit"
    ) {
        TrialFixture().use { f ->
            with(f) {
                enableChecks()
                val spec = brief(Criterion(expected = "correct exit", method = Method.TEST))
                SpecStore(app, repo).approve(a, Outline(spec), null, true)
                val checks = SpecificationChecks(app, git)
                val first = checks.matrix(a)!!
                val item = spec.criteria.single()
                blocked { checks.test(first, item, "git status", "ask", false) }
                blocked { checks.test(first, item, "git status", "read", true) }
                val failure =
                    checks.test(first, item, "git rev-parse --verify missing-branch", "ask", true)
                yes(failure.exitCode != 0)
                val next = checks.matrix(a)!!
                same(Status.FAIL, next.rows.single().status)
                same(0, checks.test(next, item, "git status", "ask", true).exitCode)
                same(Status.PASS, checks.matrix(a)!!.rows.single().status)
            }
        }
    }
    specProviderTests()
}
