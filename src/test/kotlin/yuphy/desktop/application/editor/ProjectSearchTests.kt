// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.testing.*
import yuphy.engine.common.Cancel
import yuphy.engine.file.FileIndex

internal fun projectSearchTests(bench: Bench) {
    test("project search: tracked, untracked and ignored paths in a subproject") {
        val repository = Files.createTempDirectory("search repo ")
        val folder = Files.createDirectories(repository.resolve("часть проекта"))
        val source = Files.createDirectories(folder.resolve("src"))
        sh(repository, "git", "init", "-q")
        Files.writeString(repository.resolve("outside.txt"), "needle")
        Files.writeString(source.resolve("added.txt"), "needle")
        Files.writeString(source.resolve("hidden.txt"), "needle")
        sh(repository, "git", "add", ".")
        Files.writeString(repository.resolve(".gitignore"), "hidden.txt\n*.log\n")
        Files.writeString(repository.resolve(".git/info/exclude"), "private.txt\n")
        Files.writeString(source.resolve(".gitignore"), "*.txt\n!added.txt\n!новый файл.txt\n")
        Files.writeString(source.resolve("новый файл.txt"), "one\r\nNEEDLE in text\r\n")
        Files.writeString(folder.resolve("private.txt"), "needle")
        Files.writeString(folder.resolve("hidden.txt"), "needle")
        Files.writeString(folder.resolve("output.log"), "needle")
        Files.writeString(
            Files.createDirectories(folder.resolve("build")).resolve("output"),
            "needle",
        )
        val index = Files.readAllBytes(repository.resolve(".git/index"))
        val result = search(bench, folder, "needle")
        same(setOf("src/added.txt", "src/новый файл.txt"), result.lines.map { it.path }.toSet())
        same(2, result.lines.single { it.path.endsWith("файл.txt") }.line)
        yes(!result.more)
        yes(index.contentEquals(Files.readAllBytes(repository.resolve(".git/index"))))
    }

    test("project search: a failed Git listing never falls back to unfiltered files") {
        val folder = Files.createTempDirectory("broken project ")
        Files.writeString(folder.resolve(".git"), "gitdir: missing")
        Files.writeString(folder.resolve("private.txt"), "needle")
        val error = runCatching { search(bench, folder, "needle") }.exceptionOrNull()
        yes(error is IOException && error.message.orEmpty().contains("Git"))
    }

    test("project search: secrets, binary content and ignored paths in an ordinary folder") {
        val folder = Files.createTempDirectory("поиск ")
        val nested = Files.createDirectories(folder.resolve("src"))
        val marker = "и[с]комое"
        for (name in listOf(".env.local", "credentials.json", "id_rsa", "secret.pem")) {
            Files.writeString(folder.resolve(name), marker)
        }
        Files.writeString(folder.resolve("binary.bin"), "a".repeat(9000) + "\u0000" + marker)
        Files.writeString(folder.resolve("control.bin"), "\u0001\u0002" + marker)
        Files.writeString(
            folder.resolve("key.txt"),
            "-----BEGIN PRIVATE KEY-----\n$marker\n-----END PRIVATE KEY-----",
        )
        Files.writeString(folder.resolve("settings.txt"), "$marker sk-" + "a".repeat(32))
        Files.writeString(nested.resolve(".gitignore"), "*.tmp\n!keep.tmp\n")
        Files.writeString(nested.resolve("skip.tmp"), marker)
        Files.writeString(
            nested.resolve("keep.tmp"),
            "\uFEFFline\r\n" + "а".repeat(6000) + marker.uppercase() + " $marker",
        )
        Files.writeString(
            Files.createDirectories(folder.resolve("node_modules")).resolve("index"),
            marker,
        )
        if (!WINDOWS)
            Files.createSymbolicLink(folder.resolve("alias"), folder.resolve("secret.pem"))
        val only = search(bench, folder, marker).lines.single()
        same("src/keep.tmp", only.path)
        same(2, only.line)
        same(marker.uppercase(), only.preview.substring(only.highlight))
        yes(only.preview.length < 150)
        yes(!Files.exists(folder.resolve(".git")))
    }

    test("project search: bounded results, fresh files, early cancellation and no provider calls") {
        val folder = Files.createTempDirectory("plain project ")
        val before = bench.provider.requests.size
        Files.writeString(folder.resolve("rows.txt"), "same\n".repeat(201))
        val found = search(bench, folder, "same")
        same(200, found.lines.size)
        yes(found.more)
        Files.writeString(folder.resolve("new.txt"), "different")
        same("new.txt", search(bench, folder, "different").lines.single().path)
        yes(search(bench, folder, "   ").lines.isEmpty())
        val cancel = Cancel()
        var read = 0
        val stopped = runCatching {
            FileIndex.walk(folder, cancel) {
                read++
                cancel.cancel()
                true
            }
        }
        yes(stopped.exceptionOrNull() is Cancel.Cancelled)
        same(1, read)
        same(before, bench.provider.requests.size)
    }
}

private fun search(bench: Bench, folder: Path, query: String): ProjectResults {
    val project = onUi { bench.workspace(folder) }
    try {
        return ProjectSearch(project.scope, Cancel()).find(query)
    } finally {
        onUi { project.dispose() }
    }
}
