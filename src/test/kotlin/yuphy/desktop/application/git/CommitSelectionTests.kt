// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.*

internal fun commitSelectionTests() {
    for (scenario in listOf("brackets", "delete", "rename", "new", "unstaged deletion")) {
        test("commit exactly the selected path with $scenario and keep unrelated staged work") {
            val home = Files.createTempDirectory("commit selection")
            val repo = Files.createDirectory(home.resolve("Новый проект"))
            fun git(vararg args: String) = sh(repo, "git", *args).trimEnd()
            git("init", "-q", "-b", "main")
            git("config", "core.quotePath", "false")
            val selected =
                if (scenario in listOf("rename", "delete")) "Имя файла.txt" else "[a].tsx"
            val other = "a.tsx"
            val renamed = "Другая страница.tsx"
            Files.writeString(repo.resolve(other), "unchanged\n")
            if (scenario != "new") Files.writeString(repo.resolve(selected), "base\n")
            git("add", ".")
            git("commit", "-qm", "base")
            Files.writeString(repo.resolve(other), "unrelated\n")
            git("add", "--", other)
            when (scenario) {
                "rename" -> git("--literal-pathspecs", "mv", selected, renamed)
                "delete" -> git("--literal-pathspecs", "rm", "--", selected)
                "unstaged deletion" -> Files.delete(repo.resolve(selected))
                else -> Files.writeString(repo.resolve(selected), "selected\n")
            }
            val reader = WorkingTreeReader(DesktopServices(home), repo)
            val item = reader.read().changes.single { it.path != other }
            same(null, reader.commit(repo, listOf(item), "selected"))
            val paths = git("diff", "--no-renames", "--name-only", "HEAD^", "HEAD").lines().toSet()
            same(if (scenario == "rename") setOf(selected, renamed) else setOf(selected), paths)
            same(other, git("diff", "--cached", "--name-only"))
            same("unrelated", git("show", ":$other"))
        }
    }

    test("a broken task record cannot hide another project's tasks or grant access") {
        val home = Files.createTempDirectory("broken record")
        val host = DesktopServices(home)
        val trees = TaskTrees(host)
        fun create(name: String): WorkTask {
            val repo = Files.createDirectory(home.resolve(name))
            sh(repo, "git", "init", "-q", "-b", "main")
            sh(repo, "git", "commit", "--allow-empty", "-qm", "base")
            return trees.create(repo, "main", name, "goal")
        }
        val first = create("A")
        val other = create("B")
        val record = home.resolve("task-links/${other.id}.json")
        val before = Files.readString(record)
        try {
            Files.writeString(record, "{")
            same(listOf(first), trees.list(first.origin))
            yes(trees.skippedRecords)
            yes(trees.list(other.origin).isEmpty())
            yes(runCatching { trees.read(other.id) }.isFailure)
            yes(runCatching { trees.remove(other, true) }.isFailure)
            yes(Files.isDirectory(other.dir))
            same("{", Files.readString(record))
        } finally {
            Files.writeString(record, before)
            trees.remove(other, true)
            trees.remove(first, true)
        }
    }
}
