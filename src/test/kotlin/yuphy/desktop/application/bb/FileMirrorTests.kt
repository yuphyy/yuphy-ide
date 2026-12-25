// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import yuphy.desktop.application.editor.SearchPaths
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.testing.*
import yuphy.engine.common.Cancel
import yuphy.engine.process.ProcessLauncher
import yuphy.engine.testing.FakeProvider

internal fun fileMirrorTests() {
    test("empty project and bb copy work without starting Git") {
        val bb = FakeBb()
        val git = CopyOnWriteArrayList<String>()
        val check =
            object : ProcessLauncher by bb {
                private fun record(command: List<String>) {
                    if (
                        Path.of(command.first()).fileName.toString().lowercase() in
                            listOf("git", "git.exe")
                    )
                        git.add(command.joinToString(" "))
                }

                override fun start(command: List<String>, workDir: Path): Process {
                    record(command)
                    return bb.start(command, workDir)
                }

                override fun startSeparate(
                    command: List<String>,
                    env: Map<String, String>,
                    workDir: Path,
                ): Process {
                    record(command)
                    return bb.startSeparate(command, env, workDir)
                }
            }
        val b = Bench(FakeProvider(0), check)
        val w = b.ws
        try {
            yes(!w.scope.gitEnabled)
            b.settings.update {
                it.copy(
                    bb =
                        listOf(
                            BbServer(
                                id = "b1",
                                ssh = false,
                                address = "http://bb.test",
                                program = "fake-bb mirror",
                            )
                        )
                )
            }
            onUi {
                w.selection.use(w.selection.models().last())
                w.answers.submit("do: ${BbPlay.PLAN}")
            }
            waitFor("consent", 45) { w.answers.needsUser(w.chat) || !w.answers.busy }
            same(null, b.last.error)
            val step = b.last.parts.last()
            same("bb-copy", step.kind)
            yes(!Files.exists(bb.root.resolve("home/.yuphy")))
            onUi { w.answers.approve(step, "yes") }
            waitFor("file-only answer", 70) { !w.answers.busy }
            same(null, b.last.error)
            same("begun\n", Files.readString(b.dir.resolve("plan.txt")))
            same("plan.txt", b.last.edited.single().path)
            val task = b.last.bbTask!!
            yes(task.filesOnly)
            val remote = BbTestTerminal(bb.root).local(task.path)
            Files.writeString(b.dir.resolve(".gitignore"), "private/\n**/*.log\n!keep.log\n")
            Files.writeString(b.dir.resolve("keep.log"), "kept")
            Files.writeString(b.dir.resolve("ignored.log"), "hidden")
            Files.writeString(b.dir.resolve(".env"), "private")
            Files.writeString(
                Files.createDirectory(b.dir.resolve("private")).resolve("note"),
                "hidden",
            )
            val filename = "пример с пробелом.txt"
            Files.writeString(b.dir.resolve(filename), "пример")
            val search = SearchPaths(w.scope, Cancel()).files().toList()
            yes(b.dir.resolve("ignored.log") !in search && b.dir.resolve("keep.log") in search)
            b.ask("do: ${BbPlay.REPLY}", 70)
            same(null, b.last.error)
            same(task.thread, b.last.bbTask!!.thread)
            same("пример", Files.readString(remote.resolve(filename)))
            yes(Files.exists(remote.resolve("keep.log")))
            for (name in listOf(".env", "private", "ignored.log", ".git")) yes(
                !Files.exists(remote.resolve(name)),
                name,
            )
            yes(
                !Files.exists(b.dir.resolve(".git")) &&
                    !Files.exists(w.scope.dataDir.resolve("bb/store.git"))
            )
            same(emptyList<String>(), git.toList())
        } finally {
            onUi { w.dispose() }
            b.engine.close()
            b.provider.close()
        }
    }

    test("a model cannot start Git while the folder has Git off") {
        val b = Bench(FakeProvider(0))
        try {
            onUi { b.ws.selection.choose(access = "full") }
            b.provider.then(
                FakeProvider.calls("Bash", FakeProvider.args("command", "git init")),
                FakeProvider.text("No Git."),
            )
            b.ask("Create a file")
            same(null, b.last.error)
            yes("Git is off" in b.provider.last().toString())
            yes(!Files.exists(b.dir.resolve(".git")))
        } finally {
            onUi { b.ws.dispose() }
            b.engine.close()
            b.provider.close()
        }
    }

    test("unsupported exclusion rules stop the copy before sending it") {
        val folder = Files.createTempDirectory("plain")
        val mirror = FileMirror(folder, Files.createTempDirectory("files"))
        Files.writeString(folder.resolve(".gitignore"), "key[0-9]")
        Files.writeString(folder.resolve("key2"), "private")
        yes(runCatching { mirror.snapshot() }.exceptionOrNull() is java.io.IOException)
    }

    test("Git copy accepts an empty folder with and without git init") {
        val b = Bench(FakeProvider(0))
        try {
            b.settings.update { it.copy(gitProjects = setOf(b.ws.project.key())) }
            yes(b.ws.scope.gitEnabled)
            val dir = b.ws.scope.dataDir.resolve("bb")
            fun shot() = MirrorStore(b.services, b.dir, dir).shot()
            same(0, shot().files)
            sh(b.dir, "git", "init", "-q")
            same(0, shot().files)
            val file = Files.writeString(b.dir.resolve("first.txt"), "first")
            same(1, shot().files)
            Files.delete(file)
            same(0, shot().files)
            same("", sh(b.dir, "git", "ls-files"))
        } finally {
            onUi { b.ws.dispose() }
            b.engine.close()
            b.provider.close()
        }
    }
}
