// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.*
import yuphy.engine.common.Lang

@OptIn(ExperimentalComposeUiApi::class)
internal fun specWindowTests() {
    test(
        "Task builder and acceptance show the same IDs in English and Russian, with no implicit requests"
    ) {
        TrialFixture().use { f ->
            val doc =
                Specification("Export", "Monthly sales")
                    .addRequirement(Requirement(text = "CSV"))
                    .addCriterion(Criterion(expected = "Two rows", links = listOf("REQ-01")))
            val store = SpecStore(f.app, f.repo)
            val outline = Outline(doc)
            val approved = store.approve(f.a, outline, null, true)
            val book = store.read(f.a)
            val matrix = SpecificationChecks(f.app, f.git).matrix(f.a)
            val app = App(f.app, f.bench.engine)
            onUi {
                val editor =
                    SpecEditor(
                        app.tasks.specs,
                        f.a,
                        f.repo,
                        book,
                        SpecDraft(outline),
                        Presets(),
                        emptyList(),
                        null,
                    )
                editor.matrix = matrix
                try {
                    for (ru in listOf(false, true)) {
                        Lang.set(if (ru) "ru" else "en")
                        for (page in
                            listOf(SpecTab.EDITOR, SpecTab.OVERVIEW, SpecTab.CHECKS, SpecTab.RUN)) {
                            editor.tab = page
                            val scene =
                                ImageComposeScene(800, 1550) {
                                    CompositionLocalProvider(
                                        LocalPalette provides if (ru) DARK else LIGHT
                                    ) {
                                        Column { SpecificationWindow(editor) }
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
                                if (page == SpecTab.RUN) {
                                    yes(
                                        (if (ru) "Автоматическое ревью" else "Automatic review") in
                                            text
                                    )
                                    yes(
                                        (if (ru) "Запустить разработку" else "Start development") in
                                            text
                                    )
                                    yes(!editor.runSettings.options.review)
                                    continue
                                }
                                for (word in
                                    listOf(
                                        "REQ-01",
                                        "AC-01",
                                        page.label(),
                                        if (ru) "Навыки" else "Skills",
                                    )) yes(word in text, word)
                            } finally {
                                scene.close()
                            }
                        }
                    }
                } finally {
                    Lang.set("en")
                }
            }
            same(approved, store.current(f.a))
            yes(f.bench.provider.requests.isEmpty())
        }
    }
}
