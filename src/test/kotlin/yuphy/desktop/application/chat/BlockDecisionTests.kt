// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.EditedFile
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.testing.*
import yuphy.engine.AgentEngine
import yuphy.engine.change.FileJournal
import yuphy.engine.testing.FakeProvider

internal class ReviewExample(val bench: Bench) {
    val w = bench.ws
    val chat =
        Chat().apply {
            id = "block123"
            title = "Review"
        }
    val directory = AgentEngine.chatDir(bench.services, w.project.key(), chat.id)
    val file = bench.dir.resolve("Летний план.kt")
    val before = "\uFEFF\tfirst\r\nsame\r\nold\r\nsame\r\nend"
    val after = "\uFEFF\tnew\r\nsame\r\none\r\ntwo\r\nsame\r\nend\r\nextra"
    val change: EditedFile

    init {
        val journal = FileJournal()
        Files.writeString(file, before)
        journal.remember(file)
        Files.writeString(file, after)
        change = Gson().fromJson(journal.save(directory, bench.dir)[0], EditedFile::class.java)
        onUi {
            w.conversations.add(chat, Message(), Message().apply { edited.add(change) })
            w.openChat(chat)
            w.changes.compare(chat, change)
        }
        waitFor("three blocks") { w.editor.current?.let(w.editor::content)?.blocks?.size == 3 }
    }

    val tab
        get() = w.editor.current as Tab.Compare

    fun decide(index: Int, accept: Boolean) {
        val first = onUi {
            val current = tab
            val content = w.editor.content(current)!!
            yes(content.blocksAvailable)
            w.changes.decideBlock(current, content, index, accept)
            yes(w.changes.changing(change))
            current
        }
        waitFor("block decision") {
            !w.changes.changing(change) &&
                (w.editor.current == null ||
                    w.editor.current !== first && w.editor.content(tab) != null ||
                    w.scope.flash != null)
        }
        same(null, onUi { w.scope.flash })
    }
}

internal fun blockDecisionTests() {
    fun example(run: ReviewExample.() -> Unit) {
        val bench = Bench(FakeProvider(0))
        try {
            ReviewExample(bench).run()
        } finally {
            bench.close()
            bench.provider.close()
        }
    }

    test("review: accept the middle, undo the tail, reload and undo only the remaining block") {
        example {
            val stamp = FileTime.fromMillis(1_600_000_000_000)
            Files.setLastModifiedTime(file, stamp)
            decide(1, true)
            same(stamp, Files.getLastModifiedTime(file))
            same(after, Files.readString(file))
            onUi {
                same(2, w.editor.content(tab)!!.blocks.size)
                same(1, tab.selectedBlock)
                same(listOf(change), chat.pendingChanges)
            }
            decide(1, false)
            val interim = after.removeSuffix("\r\nextra")
            same(interim, Files.readString(file))
            val backup =
                FileJournal.previousEdit(w.scope.dataDir, file, interim.toByteArray(), 4000)
            yes(after.toByteArray().contentEquals(backup))
            onUi {
                same(1, w.editor.content(tab)!!.blocks.size)
                yes(!change.accepted && !change.undone)
                w.editor.close(tab)
                w.conversations.saveAtOnce()
            }
            val reopened = bench.workspace(bench.dir)
            try {
                val owner = onUi {
                    reopened.load()
                    reopened.chat!!
                }
                val entry = owner.pendingChanges.single()
                same(1, entry.revertedBlocks)
                onUi { reopened.changes.compare(owner, entry) }
                waitFor("one pending block") {
                    reopened.editor.current?.let(reopened.editor::content)?.blocks?.size == 1
                }
                onUi { reopened.changes.revert(owner, listOf(entry)) }
                waitFor("review complete") { owner.pendingChanges.isEmpty() }
                same(before.replace("old", "one\r\ntwo"), Files.readString(file))
                yes(entry.accepted && !entry.undone)
                same(2, entry.added)
                same(1, entry.removed)
                same(change.path, FileJournal.takeNotes(directory))
                onUi { reopened.changes.revert(owner, listOf(entry)) }
                waitFor("explicit whole-file undo after acceptance") { entry.undone }
                same(before, Files.readString(file))
            } finally {
                onUi { reopened.dispose() }
            }
        }
    }

    test("review: stale decisions refresh the comparison without writing or accepting anything") {
        example {
            val external = after.replace("one", "external")
            Files.writeString(file, external)
            onUi {
                val old = w.editor.content(tab)!!
                w.changes.decideBlock(tab, old, 1, false)
                w.changes.decideBlock(tab, old, 0, true)
                w.changes.accept(chat, change)
            }
            waitFor("updated file") { w.editor.content(tab)?.outdated == true }
            onUi {
                val current = w.editor.content(tab)!!
                yes(!current.blocksAvailable && "external" in current.text!!)
                w.changes.decideBlock(tab, current, 0, true)
                yes(!w.changes.changing(change))
                same(listOf(change), chat.pendingChanges)
            }
            same(external, Files.readString(file))
            same("", FileJournal.takeNotes(directory))
            same(0, change.revertedBlocks)
        }
    }

    test("review: switching tabs during rollback preserves the draft and focus") {
        example {
            val open = onUi {
                w.editor.open(file)
                w.editor.current as Tab.OpenFile
            }
            waitFor("editable file") { w.editor.content(open)?.editSource != null }
            onUi {
                w.editor.edit(open)
                open.draft!!.change("my draft")
                w.editor.activate(w.editor.tabs.filterIsInstance<Tab.Compare>().single())
                val snapshot = w.editor.content(tab)!!
                w.changes.decideBlock(tab, snapshot, 0, false)
                w.changes.decideBlock(tab, snapshot, 1, true)
                w.editor.activate(open)
            }
            waitFor("rollback") { !w.changes.changing(change) }
            same(after.replace("\tnew", "\tfirst"), Files.readString(file))
            onUi {
                same(open, w.editor.current)
                same("my draft", open.draft!!.text)
                val review = w.editor.tabs.filterIsInstance<Tab.Compare>().single()
                same(2, w.editor.content(review)!!.blocks.size)
            }
        }
    }

    test("review: accepting a block detects an external change to line endings alone") {
        example {
            val external = after.replace("\r\n", "\n")
            Files.writeString(file, external)
            onUi { w.changes.decideBlock(tab, w.editor.content(tab)!!, 1, true) }
            waitFor("outdated comparison") { w.editor.content(tab)?.outdated == true }
            onUi {
                same(listOf(change), chat.pendingChanges)
                yes(!w.editor.content(tab)!!.blocksAvailable)
            }
            same(external, Files.readString(file))
            val saved = FileJournal.find(directory, change.run, change.n)!!
            same(saved, saved.pending())
        }
    }

    test("review: discard all blocks separately and reject an action from an old comparison") {
        example {
            val old = onUi { tab }
            val content = onUi { w.editor.content(old)!! }
            decide(0, false)
            onUi {
                w.changes.decideBlock(old, content, 0, true)
                yes(!w.changes.changing(change))
                same(2, w.editor.content(tab)!!.blocks.size)
            }
            decide(0, false)
            decide(0, false)
            same(before, Files.readString(file))
            onUi {
                yes(change.undone && !change.accepted && chat.pendingChanges.isEmpty())
                yes(w.editor.current == null)
            }
        }
    }
}
