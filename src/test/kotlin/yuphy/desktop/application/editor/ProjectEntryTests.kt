// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).

package yuphy.desktop.application.editor

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.DosFileAttributeView
import yuphy.desktop.application.port.EditRestriction
import yuphy.desktop.infrastructure.system.LocalEditorStorage
import yuphy.desktop.testing.*
import yuphy.engine.testing.FakeProvider

internal fun projectEntryTests() {
    test("viewer copy stays in this project and never overwrites an existing path") {
        val b = Bench(FakeProvider(0))
        try {
            val scope = b.ws.scope
            val file = Files.writeString(scope.base.resolve("Исходник.java"), "class A {}")
            val target = scope.base.resolve("Копия.java")
            scope.copyInProject(file, target)
            same("class A {}", Files.readString(target))
            Files.writeString(file, "new")
            for (bad in
                listOf(
                    target,
                    scope.base.resolve(".env"),
                    scope.base.parent.resolve("outside.java"),
                )) {
                yes(runCatching { scope.copyInProject(file, bad) }.isFailure)
            }
            same("class A {}", Files.readString(target))
        } finally {
            b.close()
        }
    }

    test("Windows edit check opens existing files without truncation and respects DOS read-only") {
        val b = Bench(FakeProvider(0))
        try {
            val storage = LocalEditorStorage()
            val path = b.dir.resolve("Пример с пробелом.java")
            Files.writeString(path, "class Example {}")
            same(EditRestriction.ACCESS, storage.existingAccess(path, false, false))
            val dos = Files.getFileAttributeView(path, DosFileAttributeView::class.java)
            if (dos != null) {
                same(null, storage.existingAccess(path, true, false))
                same("class Example {}", Files.readString(path))
                try {
                    dos.setReadOnly(true)
                    same(EditRestriction.READ_ONLY, storage.existingAccess(path, true, true))
                } finally {
                    dos.setReadOnly(false)
                }
                Files.delete(path)
                yes(runCatching { storage.existingAccess(path, true, false) }.isFailure)
                yes(Files.notExists(path))
            }
        } finally {
            b.close()
        }
    }

    test("a cancelled picker follows two moves by identity and preserves an orphaned draft") {
        val b = Bench(FakeProvider(0))
        try {
            val editor = b.ws.editor
            val file = Files.writeString(b.dir.resolve("A.md"), "saved")
            val id = b.services.editorStorage.fileIdentity(file)
            val other = Files.writeString(b.dir.resolve("B.md"), "saved")
            val next = b.dir.resolve("Новое имя.md")
            onUi { editor.open(file) }
            waitFor("read") {
                (editor.current as? Tab.OpenFile)?.let { editor.content(it) != null } == true
            }
            val tab = onUi { editor.current as Tab.OpenFile }
            var refreshed = false
            onUi {
                editor.edit(tab)
                tab.draft!!.change("unsaved")
                editor.aroundPicker({ Files.move(Files.move(file, b.dir.resolve("C.md")), next) }) {
                    b.ws.filesChanged()
                    refreshed = true
                }
            }
            waitFor("picker closed") { refreshed }
            onUi {
                if (id != null) same(next, tab.file) else yes(tab.missing)
                same(id, b.services.editorStorage.fileIdentity(next))
                same("unsaved", tab.draft!!.text)
                if (tab.missing) editor.recover(tab, next, false)
            }
            waitFor("relocated") { tab.file == next && !tab.missing }
            Files.delete(next)
            onUi { b.ws.filesChanged() }
            waitFor("orphan") { tab.missing }
            onUi {
                editor.save(tab)
                same("unsaved", tab.draft!!.text)
                yes(tab.draft!!.dirty && !tab.draft!!.saving)
            }
            yes(!Files.exists(file) && !Files.exists(next))
            same("saved", Files.readString(other))
        } finally {
            b.close()
        }
    }
    test("create and rename folders and files without replacing a name or crossing the root") {
        val base = Files.createTempDirectory("project").toRealPath()
        val dir = ProjectEntry(base, true).apply(base, "Проект Java")
        val file = ProjectEntry(dir, false).apply(base, "Main.java")
        Files.writeString(file, "saved")
        val original = ProjectEntry(dir, false, file)
        val existing = Files.writeString(dir.resolve("Other.java"), "keep")
        for (name in
            listOf(
                "Other.java",
                "",
                "CON",
                "COM2.txt",
                ".git",
                "..",
                "../bad",
                "C:\\bad",
                "bad.",
                "a/b",
            )) {
            yes(runCatching { original.apply(base, name) }.isFailure)
            yes(runCatching { ProjectEntry(dir, false).apply(base, name) }.isFailure)
        }
        same("keep", Files.readString(existing))
        val moved = original.apply(base, "Первый.java")
        val next = ProjectEntry(base, true, dir).apply(base, "Код")
        same("saved", Files.readString(next.resolve(moved.fileName)))
        yes(runCatching { ProjectEntry(base.parent, true).apply(base, "outside") }.isFailure)
        val external = Files.createTempDirectory("other")
        runCatching { Files.createSymbolicLink(base.resolve("link"), external) }
            .onSuccess {
                yes(runCatching { ProjectEntry(it, false).apply(base, "escaped") }.isFailure)
                yes(!Files.exists(external.resolve("escaped")))
            }
    }
    test("new Java file opens for editing, dirty tabs prevent rename and clean tabs follow it") {
        val b = Bench(FakeProvider(0))
        try {
            val dir = Files.createDirectory(b.dir.resolve("Код"))
            val editor = b.ws.editor
            var failure: String? = null
            var result: Path? = null
            onUi {
                editor.changeEntry(ProjectEntry(dir, false), "Main.java", { failure = it }) {
                    result = it
                }
            }
            waitFor("edit empty file", 5) {
                (editor.current as? Tab.OpenFile)?.draft != null || failure != null
            }
            onUi {
                same(null, failure)
                same(dir.resolve("Main.java"), result)
                val tab = editor.current as Tab.OpenFile
                tab.draft!!.change("test")
                val rename = ProjectEntry(b.dir, true, dir)
                editor.changeEntry(rename, "Проект", { failure = it }) { result = it }
                yes(failure != null && Files.exists(tab.file))
                tab.draft!!.change("")
                failure = null
                editor.changeEntry(rename, "Проект", { failure = it }) { result = it }
            }
            waitFor("renamed", 5) { result == b.dir.resolve("Проект") || failure != null }
            onUi {
                same(null, failure)
                same(b.dir.resolve("Проект/Main.java"), (editor.current as Tab.OpenFile).file)
                yes((editor.current as Tab.OpenFile).draft != null)
            }
        } finally {
            b.close()
        }
    }
}
