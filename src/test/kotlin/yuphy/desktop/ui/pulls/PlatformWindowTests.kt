// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.pulls

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import java.nio.file.Files
import javax.swing.SwingUtilities
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.port.*
import yuphy.desktop.application.project.*
import yuphy.desktop.domain.git.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.frame.CloneWindow
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.*
import yuphy.engine.common.Cancel
import yuphy.engine.common.Lang

private fun TrialFixture.pullWorkspace(): Workspace {
    app.settings.update { it.copy(gitProjects = setOf(app.projects.describe(repo).key())) }
    return bench.workspace(repo)
}

private fun PlatformDesk.runAndWait(action: PlatformDesk.() -> Unit) {
    onUi { action() }
    waitFor("local PR data") { !busy }
    onUi { same("", issue) }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun stopInNarrowPanel(desk: PlatformDesk) {
    val scene = ImageComposeScene(340, 580) { PlatformPanel(desk) }
    try {
        scene.render().close()
        fun SemanticsNode.all(): List<SemanticsNode> = listOf(this) + children.flatMap { it.all() }
        val stop =
            scene.semanticsOwners
                .flatMap { it.rootSemanticsNode.all() }
                .single { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any {
                        it.text in listOf("Stop", "Остановить")
                    } == true
                }
        yes(stop.boundsInRoot.width > 0 && stop.boundsInRoot.right <= 340)
        yes(stop.config[SemanticsActions.OnClick].action!!.invoke())
    } finally {
        scene.close()
    }
}

@OptIn(ExperimentalComposeUiApi::class)
internal fun platformWindowTests() {
    test("Opening GitHub PRs updates the list, error and details without changing tabs") {
        TrialFixture().use { f ->
            sh(f.repo, "git", "remote", "add", "origin", "git@github.com:owner/demo.git")
            f.app.settings.update {
                it.copy(gitProjects = setOf(f.app.projects.describe(f.repo).key()))
            }
            val source = PlatformRepository(f.app, f.repo)
            val before = source.snapshot()
            val state =
                source.configure(
                    before,
                    before.profile.copy(mode = PlatformMode.GITHUB, target = "main"),
                    before.server!!,
                )
            val sample = pullSample()
            var failure = false
            val api =
                object : PullRequests by f.app.pulls {
                    override fun page(repo: String, after: String?, cancel: Cancel): PullPage {
                        if (failure) throw PullProblem("offline")
                        return PullPage(listOf(sample), null)
                    }

                    override fun details(repo: String, number: Int, cancel: Cancel) =
                        PullDetails(sample, "", emptyList(), emptyList())
                }
            val service =
                object : AppServices by f.app {
                    override val pulls: PullRequests = api
                }
            val app = App(service, f.bench.engine)
            lateinit var view: PullView
            lateinit var scene: ImageComposeScene
            fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
            fun SemanticsNode.words(): List<String> =
                config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                    children.flatMap { it.words() }
            fun displayed(text: String): Boolean {
                var visible = false
                ui {
                    scene.render().close()
                    visible =
                        scene.semanticsOwners
                            .flatMap { it.rootSemanticsNode.words() }
                            .any { text in it }
                }
                return visible
            }
            ui {
                app.openProject(f.repo)
                val w = app.workspace!!
                view = PullView(app, w)
                view.desk.reset(state)
                scene =
                    ImageComposeScene(1110, 780) {
                        CompositionLocalProvider(
                            LocalPullView provides view,
                            LocalPalette provides LIGHT,
                        ) {
                            PullTab(app, w)
                        }
                    }
                scene.render().close()
            }
            try {
                waitFor("PR header") { displayed("owner/demo") }
                waitFor("PR content after first load", 5) { displayed(sample.title) }
                ui {
                    failure = true
                    view.center.reload()
                }
                waitFor("PR failure after refresh", 5) { displayed("offline") }
                ui {
                    failure = false
                    view.center.reload()
                }
                waitFor("PR recovery", 5) { displayed(sample.title) && !displayed("offline") }
            } finally {
                ui {
                    scene.close()
                    view.workspace.dispose()
                }
            }
        }
    }

    test("Refreshing Pull Requests updates the header after a branch switch outside the IDE") {
        TrialFixture().use { f ->
            val workspace = f.pullWorkspace()
            try {
                val app = App(f.app, f.bench.engine)
                val desk = onUi {
                    workspace.commits.refresh()
                    PullView(app, workspace).desk
                }
                waitFor("initial header") { workspace.commits.tree?.branch == "main" }
                sh(f.repo, "git", "switch", "-c", "feature/monthly-report")
                desk.runAndWait { load() }
                same("feature/monthly-report", desk.state!!.current)
                waitFor("branch in the header matches Pull Requests") {
                    workspace.commits.tree?.branch == desk.state!!.current
                }
            } finally {
                onUi { workspace.dispose() }
            }
        }
    }

    test("Git + Web retains only local edits, scoped to this workspace, task, target and site") {
        TrialFixture().use { f ->
            sh(f.repo, "git", "remote", "add", "origin", "git@internal.example:team/repo.git")
            f.independent()
            val repo = PlatformRepository(f.app, f.repo)
            val initial = repo.snapshot()
            val profile =
                initial.profile.copy(mode = PlatformMode.WEB, origin = "https://web.example")
            val state = repo.configure(initial, profile, initial.server!!)
            val app = App(f.app, f.bench.engine)
            val workspace = f.pullWorkspace()
            try {
                val first = onUi {
                    workspace.showPulls(f.a)
                    PullView(app, workspace).desk.also { it.reset(state) }
                }
                first.runAndWait { prepare(state) }
                val plan = first.proposal!!
                onUi {
                    first.edit("Local headline", "Unsent description")
                    first.observed = PublicationFacts(plan.head, plan.base, "", false, 0, 0)
                    first.transfer = Transfer(state.server!!, plan.target, plan.base, plan.head)
                    first.view.ask("old action") { error("stale action") }
                    first.select(f.b)
                    yes(first.proposal == null && first.previous == null && first.body.isEmpty())
                    yes(
                        first.observed == null &&
                            first.transfer == null &&
                            first.view.confirm == null
                    )
                }
                first.runAndWait { select(f.a) }
                same("Local headline", first.title)
                first.runAndWait { load() }
                same("Unsent description", first.body)
                val next = repo.configure(state, profile.copy(name = "Team"), state.server!!)
                first.runAndWait { reset(next) }
                same("Unsent description", first.body)
                val tab = onUi {
                    workspace.showPulls()
                    PullView(app, workspace).desk
                }
                tab.runAndWait { load() }
                same(f.a, tab.task)
                same(plan, tab.proposal)
                same("Local headline", tab.title)
                same("Unsent description", tab.body)
                yes(tab.observed == null && tab.transfer == null && tab.view.confirm == null)
                onUi {
                    for (other in
                        listOf(
                            next.profile.copy(target = f.b.branch),
                            next.profile.copy(origin = "https://internal.example"),
                        )) {
                        tab.reset(next.copy(book = next.book.copy(profile = other)))
                        yes(tab.proposal == null && tab.previous == null && tab.body.isEmpty())
                    }
                }
                f.change(f.a, "another.txt" to "more")
                tab.runAndWait { load() }
                same(null, tab.proposal)
                same("Unsent description", tab.previous?.body)
                onUi {
                    tab.prepare(next)
                    yes(tab.view.confirm != null && !tab.busy)
                    tab.view.confirm = null
                    same("Local headline", tab.previous?.title)
                }
                tab.runAndWait {
                    prepare(next)
                    val confirm = view.confirm!!
                    view.confirm = null
                    confirm()
                }
                yes(tab.proposal!!.head != plan.head && tab.previous == null && !tab.edited)
                val file = workspace.scope.dataDir.resolve("git-platform.json")
                yes("Unsent description" !in Files.readString(file))
                yes(f.bench.provider.requests.isEmpty())
            } finally {
                onUi { workspace.dispose() }
            }
        }
    }
    test(
        "Git drafts stay on the selected branch and a stopped or failed check clears old actions"
    ) {
        TrialFixture().use { f ->
            sh(f.repo, "git", "remote", "add", "origin", "git@internal.example:team/repo.git")
            sh(f.repo, "git", "checkout", "-qb", "feature")
            sh(f.repo, "git", "commit", "-qm", "feature", "--allow-empty")
            val workspace = f.pullWorkspace()
            val app = App(f.app, f.bench.engine)
            try {
                val desk = onUi { PullView(app, workspace).desk }
                desk.runAndWait { load() }
                val snapshot = desk.state!!
                same(PlatformMode.GIT, snapshot.profile.mode)
                desk.runAndWait { prepare(snapshot) }
                val plan = desk.proposal!!
                val transfer = Transfer(snapshot.server!!, plan.target, plan.base, plan.head)
                val facts = PublicationFacts(plan.head, plan.base, "", false, 0, 0)
                onUi {
                    desk.edit(body = "Only on feature")
                    desk.transfer = transfer
                    desk.observed = facts
                    desk.work({ transfer }) { desk.transfer = it }
                    stopInNarrowPanel(desk)
                    yes(!desk.busy && desk.observed == null && desk.transfer == null)
                }
                onUi {
                    desk.transfer = transfer
                    desk.observed = facts
                    desk.work({ error("private failure") }) { error("unexpected result") }
                }
                waitFor("failed Git check") { !desk.busy }
                yes(desk.issue.isNotBlank() && "private failure" !in desk.issue)
                yes(desk.transfer == null && desk.observed == null)
                sh(f.repo, "git", "checkout", "-q", "main")
                desk.runAndWait { load() }
                yes(desk.proposal == null && desk.previous == null && desk.body.isEmpty())
                sh(f.repo, "git", "checkout", "-q", "feature")
                desk.runAndWait { load() }
                same("Only on feature", desk.body)
                yes(f.bench.provider.requests.isEmpty())
            } finally {
                onUi { workspace.dispose() }
            }
        }
    }
    test(
        "The platform, PR draft and clone form render in both themes and languages without a model call"
    ) {
        TrialFixture().use { f ->
            sh(f.repo, "git", "remote", "add", "origin", "git@internal.example:team/repo.git")
            f.change(f.a, "Мой файл.txt" to "A")
            val service = PlatformRepository(f.app, f.repo)
            val original = service.snapshot()
            val profile =
                original.profile.copy(
                    mode = PlatformMode.WEB,
                    name = "Team",
                    origin = "https://web.example",
                )
            val state = service.configure(original, profile, original.server!!)
            val plan = service.prepare(state, f.a)
            val linked =
                service.link(state, plan, 22, "https://web.example/pull/22", PullState.DRAFT)
            val app = App(f.app, f.bench.engine)
            onUi {
                app.openProject(f.repo)
                val d = PullView(app, app.workspace!!).desk
                d.reset(linked)
                d.task = f.a
                d.proposal = plan
                d.title = plan.title
                d.body = plan.description
                try {
                    for (ru in listOf(false, true)) {
                        Lang.set(if (ru) "ru" else "en")
                        for (page in 0..2) {
                            d.editing = page == 1
                            val scene =
                                ImageComposeScene(if (ru) 610 else 945, 1140) {
                                    CompositionLocalProvider(
                                        LocalPalette provides if (ru) DARK else LIGHT
                                    ) {
                                        if (page == 2) CloneWindow(app) else PlatformPanel(d)
                                    }
                                }
                            try {
                                scene.render().close()
                                fun SemanticsNode.words(): List<String> =
                                    config.getOrNull(SemanticsProperties.Text).orEmpty().map {
                                        it.text
                                    } + children.flatMap { it.words() }
                                val text =
                                    scene.semanticsOwners
                                        .flatMap { it.rootSemanticsNode.words() }
                                        .joinToString("\n")
                                val word =
                                    if (ru)
                                        listOf(
                                            "Связанные запросы",
                                            "Ссылки на сайт",
                                            "Клонировать репозиторий",
                                        )
                                    else listOf("Linked requests", "Web links", "Clone repository")
                                yes(word[page] in text, word[page])
                                if (page == 0) yes("agent/a" in text && "#22" in text)
                            } finally {
                                scene.close()
                            }
                        }
                    }
                } finally {
                    Lang.set("en")
                }
            }
            yes(f.bench.provider.requests.isEmpty())
            same(linked, service.snapshot())
        }
    }
}
