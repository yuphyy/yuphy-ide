// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.testing.*
import yuphy.engine.common.Secrecy

internal fun fileDraftTests(bench: Bench) {
    test("manual edit: pasted and typed line endings survive saving a file without a final LF") {
        val root = Files.createTempDirectory("Проект Java ").toRealPath()
        val workspace = onUi { bench.workspace(root) }
        val editor = workspace.editor
        try {
            for ((index, initial) in listOf("", "first", "\uFEFFfirst\r\nlast").withIndex()) {
                val file = Files.writeString(root.resolve("Example$index.java"), initial)
                val bom = if (initial.startsWith('\uFEFF')) "\uFEFF" else ""
                val end = if ("\r\n" in initial) "\r\n" else "\n"
                for (count in listOf(1, 2)) {
                    val tab = begin(workspace, file)
                    val text =
                        if (initial.isEmpty() && count == 1) "\n"
                        else "first\n\n  \nпоследняя" + "\n".repeat(count)
                    onUi {
                        val draft = tab.draft!!
                        val version = draft.revision
                        draft.change(text)
                        draft.change(draft.source.format.text())
                        yes(!draft.dirty && draft.revision > version)
                        draft.change(text)
                    }
                    yes(inBackground<Boolean> { editor.save(tab, done = it) })
                    same(bom + text.replace("\n", end), Files.readString(file))
                    onUi { editor.close(tab) }
                    val reopened = begin(workspace, file)
                    onUi { same(text, reopened.draft!!.text) }
                    yes(inBackground<Boolean> { editor.save(reopened, undo = true, done = it) })
                    same(initial, Files.readString(file))
                    onUi { editor.close(reopened) }
                }
            }
        } finally {
            onUi { workspace.dispose() }
        }
    }

    test("manual edit: UTF-8, BOM, tabs, CRLF, LF and final newline survive save and undo") {
        val root = Files.createTempDirectory("правки проекта ").toRealPath()
        val workspace = onUi { bench.workspace(root) }
        val editor = workspace.editor
        try {
            for ((i, format) in
                listOf(
                        Triple("\uFEFF", "\r\n", true),
                        Triple("", "\n", false),
                        Triple("", "\r\n", false),
                        Triple("\uFEFF", "\n", true),
                    )
                    .withIndex()) {
                val (bom, end, last) = format
                val file = root.resolve("Мой файл $i.kt")
                val before = bom + "старый" + end + "\tтекст" + if (last) end else ""
                Files.writeString(file, before)
                val tab = begin(workspace, file)
                val after = bom + "новый" + end + "\tтекст" + if (last) end else ""
                onUi {
                    val draft = tab.draft!!
                    same("старый\n\tтекст" + if (last) "\n" else "", draft.text)
                    draft.change("новый\n\tтекст")
                    yes(draft.dirty)
                }
                yes(inBackground<Boolean> { editor.save(tab, done = it) })
                same(after, Files.readString(file))
                onUi {
                    yes(!tab.draft!!.dirty)
                    editor.close(tab)
                }
                val reopened = begin(workspace, file)
                yes(inBackground<Boolean> { editor.save(reopened, undo = true, done = it) })
                same(before, Files.readString(file))
                onUi { editor.close(reopened) }
            }
        } finally {
            onUi { workspace.dispose() }
        }
    }

    test(
        "manual edit: a disk change with the same size and timestamp offers a read-only comparison"
    ) {
        val folder = Files.createTempDirectory("editor conflict ").toRealPath()
        val file = Files.writeString(folder.resolve("draft.txt"), "first\n")
        val stamp = Files.getLastModifiedTime(file)
        val workspace = onUi { bench.workspace(folder) }
        val editor = workspace.editor
        try {
            val tab = begin(workspace, file)
            onUi { tab.draft!!.change("mine\n") }
            Files.writeString(file, "other\n")
            Files.setLastModifiedTime(file, stamp)
            onUi {
                workspace.filesChanged()
                editor.show(Tab.GitFlow())
                editor.activate(tab)
                editor.close(tab)
                same(tab, editor.current)
                same("mine\n", tab.draft!!.text)
            }
            yes(!inBackground<Boolean> { editor.save(tab, done = it) })
            same("other\n", Files.readString(file))
            val comparison = onUi {
                yes(tab.draft!!.dirty)
                editor.compareDraft(tab)
                editor.current as Tab.Versions
            }
            same("other\n", comparison.before)
            same("mine\n", comparison.after)
            waitFor("comparison") { editor.content(comparison) != null }
            onUi {
                yes(editor.content(comparison)!!.blocks.isNotEmpty())
                same(null, editor.content(comparison)!!.editSource)
                editor.activate(tab)
            }
            Files.delete(file)
            yes(!inBackground<Boolean> { editor.save(tab, done = it) })
            yes(!Files.exists(file))
            same("mine\n", onUi { tab.draft!!.text })
            onUi {
                editor.finishEditing(tab)
                yes(comparison !in editor.tabs)
            }
        } finally {
            onUi { workspace.dispose() }
        }
    }

    test("manual edit: undo checks current bytes and a failed backup keeps both file and draft") {
        val folder = Files.createTempDirectory("save guards ").toRealPath()
        val file = Files.writeString(folder.resolve("demo.txt"), "old")
        val workspace = onUi { bench.workspace(folder) }
        val editor = workspace.editor
        try {
            val tab = begin(workspace, file)
            onUi { tab.draft!!.change("new") }
            val backups = workspace.scope.dataDir.resolve("editor-undo")
            Files.createDirectories(backups.parent)
            Files.writeString(backups, "not a directory")
            yes(!inBackground<Boolean> { editor.save(tab, done = it) })
            same("old", Files.readString(file))
            onUi {
                val draft = tab.draft!!
                yes(draft.dirty && !draft.saving && draft.problem != null)
                same("new", draft.text)
            }
            Files.delete(backups)
            yes(inBackground<Boolean> { editor.save(tab, done = it) })
            Files.writeString(file, "\uFEFFnew")
            yes(!inBackground<Boolean> { editor.save(tab, undo = true, done = it) })
            same("\uFEFFnew", Files.readString(file))
            same("new", onUi { tab.draft!!.conflict?.text })
            Files.write(Files.list(backups).use { it.findFirst().orElseThrow() }, byteArrayOf(1))
            val source = TabContent.read(file, null, workspace.scope).editSource!!
            same(null, source.previous)
            Files.list(folder).use { same(listOf(file), it.toList()) }
        } finally {
            onUi { workspace.dispose() }
        }
    }

    test("manual edit: unsupported, external, secret and Git files stay read-only") {
        val parent = Files.createTempDirectory("read only ").toRealPath()
        val root = Files.createDirectory(parent.resolve("project"))
        val workspace = onUi { bench.workspace(root) }
        try {
            val git = Files.createDirectories(root.resolve(".git"))
            val outside = Files.writeString(parent.resolve("outside.txt"), "outside")
            val staged = Files.createTempFile(root, Secrecy.EDIT_TEMP_PREFIX, ".tmp")
            yes(Secrecy.isSecretFile("notes/" + staged.fileName))
            yes(Secrecy.isSecretFile("notes\\" + staged.fileName))
            yes(!Secrecy.isSecretFile("notes/ordinary.tmp"))
            val files =
                mutableListOf(
                    staged,
                    outside,
                    Files.writeString(git.resolve("HEAD"), "private"),
                    Files.writeString(root.resolve(".env"), "private"),
                    Files.writeString(
                        root.resolve("legacy.txt"),
                        "Привет",
                        charset("windows-1251"),
                    ),
                    Files.writeString(root.resolve("mixed.txt"), "one\r\ntwo\n"),
                    Files.writeString(root.resolve("binary.txt"), "one\u0000two"),
                    Files.writeString(root.resolve("control.txt"), "one\u0001two"),
                )
            if (!WINDOWS) files.add(Files.createSymbolicLink(root.resolve("alias"), outside))
            for (file in files) {
                val view = TabContent.read(file, null, workspace.scope)
                same(null, view.editSource)
                if (file.fileName.toString() == "legacy.txt") same("Привет", view.text)
            }
            val text = Files.writeString(root.resolve("ok.txt"), "current")
            same(null, TabContent.read(text, "old", workspace.scope).editSource)
            same(null, TabContent.compare("ok.txt", "before", "after").editSource)
        } finally {
            onUi { workspace.dispose() }
        }
    }
}

private fun begin(workspace: Workspace, file: Path): Tab.OpenFile {
    val editor = workspace.editor
    val tab = onUi {
        editor.open(file)
        editor.current as Tab.OpenFile
    }
    waitFor("editable file") { editor.content(tab) != null }
    onUi {
        editor.edit(tab)
        yes(tab.draft != null)
    }
    return tab
}
