// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import yuphy.desktop.application.git.*
import yuphy.desktop.domain.chat.*
import yuphy.desktop.testing.*
import yuphy.engine.common.Lang
import yuphy.engine.testing.FakeProvider

fun taskCatalogTests() {
    test("No exit code cannot count as success on the board") {
        val step =
            AnswerPart().apply {
                tool = "Bash"
                state = "err"
            }
        yes(step.failedCommand())
    }
    test(
        "Board reads original chats after restart, marks interruptions and failed tests honestly"
    ) {
        val b = Bench(FakeProvider(0))
        val owner = b.taskRepo()
        val trees = TaskTrees(b.services)
        val a = trees.create(owner, "main", "A", "first")
        val z = trees.create(owner, "main", "B", "second")
        val catalog = TaskCatalog(b.services)
        try {
            val w = b.workspace(a.dir)
            onUi {
                w.load(a)
                same("first", w.draft.text)
                same("A", w.displayName)
                yes(w.chat!!.updated > 0, "task chat needs its creation time")
                w.chat!!.messages.add(Message().apply { role = Message.ASSISTANT })
                w.conversations.saveAtOnce()
            }
            val (one, two) = catalog.rows(trees, owner)
            same(a, one.task)
            same(z, two.task)
            same(TaskStatus.READY, two.status(null, false, false))
            same(TaskStatus.RUNNING, one.status(one.saved, true, false))
            same(TaskStatus.WAITING, one.status(one.saved, true, true))
            same(TaskStatus.STOPPED, one.status(one.saved, false, false))
            val saved = catalog.history(a)
            onUi { w.dispose() }
            val restored = b.workspace(a.dir)
            onUi {
                restored.load(a, saved)
                val last = restored.chat!!.messages.single()
                yes(last.stopped && last.done && !restored.answers.busy)
                last.stopped = false
                val step =
                    AnswerPart().apply {
                        tool = "Bash"
                        state = "ok"
                        exitCode = 1
                    }
                last.parts.add(step)
                same(TaskStatus.FAILED, one.status(restored.chat, false, false))
                step.exitCode = null
                same(TaskStatus.FAILED, one.status(restored.chat, false, false))
                step.exitCode = 0
                same(TaskStatus.DONE, one.status(restored.chat, false, false))
                restored.dispose()
            }
            yes(b.provider.requests.isEmpty())
            Lang.set("ru")
            same("Ожидает решения", TaskStatus.WAITING.label())
            Lang.set("en")
            same("Needs a decision", TaskStatus.WAITING.label())
        } finally {
            Lang.set("en")
            b.close()
            b.provider.close()
        }
    }
}
