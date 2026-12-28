// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.git.*
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.testing.*
import yuphy.engine.testing.FakeProvider

internal fun workspaceSessionTests() {
    test("task draft changes survive two restarts without being sent or replaced by the goal") {
        val b = Bench(FakeProvider(0))
        try {
            val task = TaskTrees(b.services).create(b.taskRepo(), "main", "Title", "Goal")
            val first = b.workspace(task.dir)
            onUi {
                first.load(task)
                first.draft.replace("Goal\nПроверка QA-03")
                first.dispose()
            }
            for (expected in listOf("Goal\nПроверка QA-03", "")) {
                val restored = b.workspace(task.dir)
                onUi {
                    restored.load(task, TaskCatalog(b.services).history(task))
                    same(expected, restored.draft.text)
                    yes(restored.chat!!.messages.isEmpty() && !restored.answers.busy)
                    restored.draft.replace("")
                    restored.dispose()
                }
            }
        } finally {
            b.close()
        }
    }
    test("draft text belongs to one project and chat without carrying attachments or keys") {
        val b = Bench(FakeProvider(0))
        try {
            val w = b.ws
            val file = Files.writeString(b.dir.resolve("report.md"), "private")
            onUi {
                w.draft.replace("new")
                val a = Chat().apply { id = "a" }
                w.conversations.bind(a)
                w.draft.replace("alpha")
                w.draft.attach(listOf(file))
                w.openChat(null)
                w.draft.replace("new")
                w.dispose()
            }
            val other = b.workspace(Files.createTempDirectory("separate"))
            val restored = b.workspace(b.dir)
            onUi {
                other.load()
                same("", other.draft.text)
                other.dispose()
                restored.load()
                same("new", restored.draft.text)
                restored.openChat(restored.conversations.all.single())
                same("alpha", restored.draft.text)
                yes(restored.draft.files.isEmpty())
                restored.draft.replace("do not store test-key")
                restored.dispose()
            }
            val reopened = b.workspace(b.dir)
            onUi {
                reopened.load()
                yes(!reopened.draft.text.contains("test-key"))
                reopened.dispose()
            }
        } finally {
            b.close()
        }
    }
    test("a failed draft save blocks closing and supports retry") {
        val b = Bench(FakeProvider(0))
        try {
            val file = b.ws.scope.dataDir.resolve("session.json")
            Files.createDirectories(file)
            val keep = Files.writeString(file.resolve("keep"), "keep")
            onUi {
                b.ws.draft.replace("not sent")
                yes(!b.ws.readyToClose())
                same("not sent", b.ws.draft.text)
            }
            Files.delete(keep)
            Files.delete(file)
            onUi { yes(b.ws.readyToClose()) }
            yes(Files.readString(file).contains("not sent"))
        } finally {
            b.close()
        }
    }
    test(
        "reopening the editor keeps ordered local tabs and active file, skips removed and outside files"
    ) {
        val b = Bench(FakeProvider(0))
        try {
            val dir = Files.createDirectory(b.dir.resolve("Мой проект"))
            val files =
                listOf("B.java", "A.java", "C.java").map {
                    Files.writeString(dir.resolve(it), "// test")
                }
            val external = Files.writeString(b.home.resolve("outside.txt"), "outside")
            onUi {
                for (file in files + listOf(external)) b.ws.editor.open(file)
                b.ws.editor.open(files.first())
                (b.ws.editor.current as Tab.OpenFile).apply {
                    firstRow = 12
                    rowOffset = 3
                    caret = 6
                    editScroll = 23
                }
                b.ws.dispose()
            }
            Files.delete(files.last())
            val restored = b.workspace(b.dir)
            onUi { restored.load() }
            waitFor("restore first tab", 4) { restored.editor.tabs.size == 2 }
            onUi {
                same(listOf("B.java", "A.java"), restored.editor.tabs.map { it.title })
                same("B.java", restored.editor.current?.title)
                yes(restored.editor.visible)
                val current = restored.editor.current as Tab.OpenFile
                same(
                    listOf(12, 3, 6, 23),
                    listOf(current.firstRow, current.rowOffset, current.caret, current.editScroll),
                )
                restored.dispose()
            }
        } finally {
            b.close()
        }
    }
}
