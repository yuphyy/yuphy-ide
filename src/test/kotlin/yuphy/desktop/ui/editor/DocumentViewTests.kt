// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.*
import java.nio.file.Files
import java.util.concurrent.FutureTask
import javax.swing.SwingUtilities
import yuphy.desktop.application.editor.DocumentViewMode
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.testing.*
import yuphy.desktop.ui.chat.chatNodes
import yuphy.desktop.ui.chat.clickChatControl
import yuphy.desktop.ui.state.App
import yuphy.engine.document.Documents
import yuphy.engine.testing.FakeProvider

@OptIn(ExperimentalComposeUiApi::class)
internal fun documentViewTests() {
    test("preview: page and zoom per tab, text search, sheet navigation and failed reload") {
        val bench = Bench(FakeProvider(0))
        val app = App(bench.services, bench.engine)
        fun file(name: String, text: String) =
            Files.write(
                bench.dir.resolve(name),
                Documents.create(name, text, { null }, arrayListOf()),
            )
        val deck = file("Two slides.PPTX", "# Introduction\n\n---\n\n# Results\n\nUp 20%")
        val book =
            file(
                "Book.xlsx",
                "## Spring\n| A | B |\n|---|---|\n|1|2|\n\n## Winter\n| A | B |\n|---|---|\n|3|4|",
            )
        val editor = window {
            app.openProject(bench.dir)
            app.workspace!!.editor.also { it.open(deck) }
        }
        val scene = window {
            ImageComposeScene(280, 400) {
                Box(Modifier.focusRequester(app.workFocus).focusGroup()) {
                    EditorPanel(app, app.workspace!!, Modifier)
                }
            }
        }
        fun expect(vararg labels: String) =
            waitFor(labels.joinToString()) {
                window {
                    val observed =
                        scene.chatNodes().flatMap { node ->
                            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map {
                                it.text
                            }
                        }
                    observed.containsAll(labels.toList())
                }
            }
        fun click(label: String) = window { scene.clickChatControl(label) }
        fun chooseSimplified() {
            expect(
                "Preview",
                "Simplified",
                "Text",
                window { editor.current!!.title.substringAfterLast('.').uppercase() },
            )
            window { same(DocumentViewMode.ORIGINAL, (editor.current as Tab.OpenFile).view) }
            click("Simplified")
            window { same(DocumentViewMode.SIMPLIFIED, (editor.current as Tab.OpenFile).view) }
        }
        try {
            chooseSimplified()
            expect("Slide 1 / 2", "100%")
            val slides = window { editor.current as Tab.OpenFile }
            click("Next")
            expect("Slide 2 / 2")
            click("Zoom in")
            expect("125%")
            window { editor.open(book) }
            chooseSimplified()
            expect("Sheet 1 / 2", "Spring", "100%")
            click("Next")
            expect("Sheet 2 / 2", "Winter")
            window { editor.activate(slides) }
            expect("Slide 2 / 2", "125%")
            window { yes(editor.find()) }
            waitFor("document search field") {
                window { scene.chatNodes().any { SemanticsActions.SetText in it.config } }
            }
            click("Preview")
            chooseSimplified()
            expect("Slide 2 / 2", "125%")
            window { same(0, editor.findRequest) }
            click("125%")
            expect("100%")
            click("Previous")
            expect("Slide 1 / 2")
            click("Text")
            expect("Introduction", "Results")
            window { yes(!slides.preview) }
            Files.delete(deck)
            click("Preview")
            expect("Preview unavailable. Open the file externally.")
            chooseSimplified()
            expect("Preview unavailable. Try Text or open the original file.")
            click("Text")
            expect("Results")
            window { yes(!slides.preview && editor.content(slides)!!.text!!.contains("Results")) }
            val pdf = bench.dir.resolve("Pages.pdf")
            yuphy.engine.agent.PdfAnalysisTest.sample(pdf, 3)
            fun jump(page: Int) = window {
                editor.open(pdf)
                val tab = editor.current as Tab.OpenFile
                tab.page = page
                editor.preview(tab, DocumentViewMode.ORIGINAL)
            }
            jump(3)
            expect("Page 3 / 3")
            jump(2)
            expect("Page 2 / 3")
            yes(bench.provider.requests.isEmpty())
        } finally {
            window {
                scene.close()
                app.closeProject(app.workspace!!)
            }
            bench.close()
            bench.provider.close()
        }
    }
}

private fun <T> window(work: () -> T): T {
    val task = FutureTask { work() }
    SwingUtilities.invokeAndWait(task)
    return task.get()
}
