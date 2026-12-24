// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
@file:OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)

package yuphy.desktop.ui.chat

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.pointer.PointerEventType
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.GeneratedFile
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.App
import yuphy.engine.AgentEngine
import yuphy.engine.document.Documents
import yuphy.engine.testing.FakeProvider

internal fun answerFileTests() {
    test("answer: bb download links save the chat copy, PDF and gallery links open it in the IDE") {
        val bench = Bench(FakeProvider(0))
        try {
            val app = App(bench.services, bench.engine)
            val chat = Chat().apply { id = "bb-sample" }
            val answer = Message().apply { bbTask = BbTask() }
            val w = bench.ws
            val folder =
                Files.createDirectories(
                    AgentEngine.chatDir(bench.services, w.project.key(), chat.id)
                )
            val deck = "Любовь.pptx"
            val report = "Доклад_Наиль_Мухамедьяров.docx"
            val pdf = "Любовь.pdf"
            for (name in listOf(deck, report, pdf)) {
                answer.made.add(GeneratedFile().apply { this.name = name })
                Files.write(
                    folder.resolve(name),
                    Documents.create(name, "# Test", { null }, arrayListOf()),
                )
                Files.writeString(bench.dir.resolve(name), "another file")
            }
            val text =
                "- [Скачать презентацию PowerPoint]($deck)\n" +
                    "- [Скачать **PDF**]($pdf)\n" +
                    "- [Скачать доклад Word]($report)\n\n" +
                    "Для просмотра — [презентация PDF]($pdf).\n\n" +
                    "```ui\nCard(\"Slides\", [Gallery([\"\$BB_THREAD_STORAGE/slides/slide-1.png\"], columns: 2)])\n```"
            val chosen = mutableListOf<String>()
            val saved = Files.createDirectory(bench.dir.resolve("Saved copies"))
            val scene = onUi {
                ImageComposeScene(565, 365) {
                    AnswerSelection({ error(it) }) {
                        AnswerText(app, w, chat, answer, text) { name ->
                            chosen.add(name)
                            saved.resolve(name)
                        }
                    }
                }
            }
            try {
                for ((label, name) in
                    listOf(
                        "Скачать презентацию PowerPoint" to deck,
                        "Скачать PDF" to pdf,
                        "Скачать доклад Word" to report,
                    )) {
                    onUi { scene.clickLink(label, label.length - 2) }
                    same(name, chosen.last())
                    waitFor("saved copy") { Files.isRegularFile(saved.resolve(name)) }
                    same(-1L, Files.mismatch(folder.resolve(name), saved.resolve(name)))
                }
                same(null, onUi { w.editor.current })
                onUi { scene.clickLink("Для просмотра — презентация PDF.", 20) }
                same(folder.resolve(pdf), onUi { (w.editor.current as Tab.OpenFile).file })
                onUi { scene.clickLink("Preview presentation") }
                same(folder.resolve(deck), onUi { (w.editor.current as Tab.OpenFile).file })
                same(3, chosen.size)
            } finally {
                onUi { scene.close() }
            }
        } finally {
            bench.close()
            bench.provider.close()
        }
    }
    test("answer: a missing bb attachment in chat cannot open a different file") {
        val bench = Bench(FakeProvider(0))
        val talk = bench.talk()
        try {
            val answer =
                Message().apply {
                    bbTask = BbTask()
                    done = true
                }
            Files.writeString(talk.base.resolve("Notes.txt"), "unrelated")
            onUi {
                talk.answerFiles.follow(
                    Chat().apply { id = "bb-chat" },
                    answer,
                    "Notes.txt",
                    "Download",
                ) {
                    error(it)
                }
            }
            same("This file is missing from the bb reply.", onUi { talk.scope.flash })
            same(null, onUi { talk.editor.current })
        } finally {
            onUi { talk.dispose() }
            bench.close()
            bench.provider.close()
        }
    }
    test("answer: cancel, a different chat, an encoded name, a name collision and a project link") {
        val bench = Bench(FakeProvider(0))
        try {
            val w = bench.ws
            val first = Chat().apply { id = "first-chat" }
            val second = Chat().apply { id = "second-chat" }
            val file = GeneratedFile().apply { name = "A + B (2).pdf" }
            val answer =
                Message().apply {
                    made.add(file)
                    bbTask = BbTask()
                }
            val encoded = "./files/A%20+%20B%20(2).pdf"
            val dest = Files.writeString(bench.dir.resolve("copy.pdf"), "keep")
            fun follow(chat: Chat, choose: (String) -> Path?) = onUi {
                w.answerFiles.follow(chat, answer, encoded, "Download", choose)
            }
            for (chat in listOf(first, second)) {
                val path = checkNotNull(w.answerFiles.path(chat, file))
                Files.createDirectories(path.parent)
                Files.writeString(path, chat.id)
            }
            follow(first) {
                same(file.name, it)
                null
            }
            same(null, onUi { w.editor.current })
            follow(first) { dest }
            waitFor("existing file") { w.scope.flash?.contains("already exists") == true }
            same("keep", Files.readString(dest))
            val next = bench.dir.resolve("new.pdf")
            follow(second) { next }
            waitFor("other chat") { Files.exists(next) }
            same(second.id, Files.readString(next))
            same(null, w.answerFiles.path(first, GeneratedFile().apply { name = "../outside.txt" }))
            val code = Files.writeString(bench.dir.resolve("App.kt"), "one\ntwo")
            onUi { w.answerFiles.follow(first, answer, "App.kt:2", "Source") { error(it) } }
            waitFor("project source") { (w.editor.current as? Tab.OpenFile)?.file == code }
            same(2, onUi { (w.editor.current as Tab.OpenFile).line })
        } finally {
            bench.close()
            bench.provider.close()
        }
    }
}

private fun ImageComposeScene.clickLink(line: String, offset: Int = 3) {
    val position = cursor(line, offset)
    mouse(PointerEventType.Press, position)
    mouse(PointerEventType.Release, position)
}
