// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.pulls

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import yuphy.desktop.application.project.*
import yuphy.desktop.domain.git.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.frame.CloneWindow
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.*
import yuphy.engine.common.Lang

@OptIn(ExperimentalComposeUiApi::class)
internal fun platformWindowTests() {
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
