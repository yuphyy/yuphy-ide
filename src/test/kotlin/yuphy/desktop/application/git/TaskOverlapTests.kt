// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import yuphy.desktop.application.project.TaskCatalog
import yuphy.desktop.testing.*
import yuphy.engine.common.Cancel
import yuphy.engine.common.Lang
import yuphy.engine.testing.FakeProvider

fun taskOverlapTests() {
    test("Task scope is relative, optional, literal, bounded and bilingual") {
        same(null, plannedPaths("  \n"))
        same(
            listOf("Код проект/", "src/main.kt"),
            plannedPaths("Код проект/\r\nsrc\\main.kt\nsrc/main.kt"),
        )
        for (bad in
            listOf(
                "../out",
                "/root",
                "C:\\work",
                "\\\\share",
                ".Git/HEAD",
                "a//b",
                "*/a",
                ".env",
                "keys.pem",
                "file\u0000.txt",
                (0..64).joinToString("\n"),
            )) blocked { plannedPaths(bad) }
        try {
            Lang.set("ru")
            val ru = OverlapStatus.entries.map { it.label() }
            Lang.set("en")
            val en = OverlapStatus.entries.map { it.label() }
            same(4, ru.distinct().size)
            same(4, en.distinct().size)
            yes(en.none { it in ru })
        } finally {
            Lang.set("en")
        }
    }
    val b = Bench(FakeProvider(0))
    try {
        val git = TaskTrees(b.services)
        val repo = b.taskRepo()
        val file = "Example.kt"
        val before = "first\none\ntwo\nthree\nfour\nlast\n"
        Files.writeString(repo.resolve(file), before)
        sh(repo, "git", "commit", "-qam", "lines")
        val a = git.create(repo, "main", "Same", "A")
        val z = git.create(repo, "main", "Same", "B")
        val detector = TaskOverlaps(TaskReview(git))
        val both = listOf(a, z)
        fun scan() = detector.scan(repo, both)
        val x = a.dir.resolve(file)
        val y = z.dir.resolve(file)
        test(
            "Net changes include staged and unstaged edits to different lines, disappearing on undo"
        ) {
            yes(
                "planned" !in Files.readString(b.home.resolve("task-links").resolve(a.id + ".json"))
            )
            same(a, TaskTrees(b.services).read(a.id))
            Files.writeString(x, before.replace("first", "A"))
            sh(a.dir, "git", "add", file)
            val added = Files.writeString(z.dir.resolve("other.kt"), "other")
            same(OverlapStatus.NONE, scan().status(z))
            Files.writeString(y, before.replace("last", "B"))
            val report = scan()
            same(listOf(file), report.matches(a).single().actual)
            same(a, report.matches(z).single().other(z))
            same(OverlapStatus.CONFIRMED, report.status(z))
            same("A", Files.readAllLines(x).first())
            same("B", Files.readAllLines(y).last())
            same(before, Files.readString(repo.resolve(file)))
            Files.writeString(y, before)
            same(OverlapStatus.NONE, scan().status(a))
            Files.delete(added)
            sh(a.dir, "git", "restore", "--staged", "--", file)
            Files.writeString(x, before)
        }
        test("New names are NUL separated, ignored and private files and links outside stay out") {
            val name = "-Проект с пробелом.kt"
            val names = mutableListOf(name)
            if (repo.fileSystem.separator == "/") names.add("line\nbreak\t.txt")
            for (task in both) {
                for (path in names + listOf("abc.local", ".env", "secret.pem")) Files.writeString(
                    task.dir.resolve(path),
                    "data",
                )
                runCatching { Files.createSymbolicLink(task.dir.resolve("outside"), repo) }
            }
            val result = scan()
            same(names.sorted(), result.pairs.single().actual)
            for (task in both) {
                same(names.toSet(), result.paths[task])
                for (path in names + listOf("abc.local", ".env", "secret.pem", "outside")) Files
                    .deleteIfExists(task.dir.resolve(path))
            }
        }
        test("Renames and deletes intersect original edits and the new filename") {
            val renamed = "Новое имя.kt"
            Files.writeString(y, "edit\n")
            Files.delete(x)
            same(listOf(file), scan().pairs.single().actual)
            Files.writeString(x, before)
            sh(a.dir, "git", "mv", file, renamed)
            sh(a.dir, "git", "commit", "-qm", "rename")
            Files.writeString(z.dir.resolve(renamed), "new")
            same(listOf(file, renamed).sorted(), scan().pairs.single().actual)
            sh(a.dir, "git", "revert", "--no-edit", "HEAD")
            same(OverlapStatus.NONE, scan().status(z))
        }
        test("Verify identities, reject stale worktrees, keep Git failures unknown and recover") {
            val head = git.head(z.dir)
            sh(z.dir, "git", "switch", "--detach")
            val failed = scan()
            same(setOf(z), failed.unknown)
            same(OverlapStatus.UNKNOWN, failed.status(a))
            same(OverlapStatus.UNKNOWN, failed.status(z))
            same(head, git.head(z.dir))
            sh(z.dir, "git", "switch", z.branch)
            same(OverlapStatus.NONE, scan().status(a))
            val bad = a.copy(base = "0".repeat(a.base.length))
            same(setOf(bad), detector.scan(repo, listOf(bad, z)).unknown)
            val cancel = Cancel().apply { cancel() }
            val stopped = TaskOverlaps(TaskReview(TaskTrees(b.services, cancel)))
            yes(runCatching { stopped.scan(repo, both) }.exceptionOrNull() is Cancel.Cancelled)
        }
        test(
            "A clone with the same base and relative filenames is excluded before reading its tasks"
        ) {
            val clone = b.dir.resolve("clone")
            sh(b.dir, "git", "clone", "-q", repo.toString(), clone.toString())
            val other = git.create(clone, "main", "C", "other")
            same(other.base, z.base)
            Files.writeString(other.dir.resolve(file), "unrelated")
            val local = TaskCatalog(b.services).rows(git, repo)
            same(both.toSet(), local.map { it.task }.toSet())
            val report = detector.scan(repo, both + other)
            same(both.toSet(), report.paths.keys)
            yes(report.pairs.isEmpty())
        }
        test("Scopes survive reopen, match folder boundaries and stay distinct from actual edits") {
            val one = git.create(repo, "main", "one", "one", scope = "src/\nplanned.kt")
            Files.writeString(repo.resolve("unrelated"), "new base")
            sh(repo, "git", "add", "unrelated")
            sh(repo, "git", "commit", "-qm", "advance")
            val two = git.create(repo, "main", "two", "two", scope = "src/экран/\nplanned.kt")
            yes(one.base != two.base)
            val reopened = listOf(one, two).map { TaskTrees(b.services).read(it.id) }
            same(listOf(one, two), reopened)
            val plan = detector.scan(repo, reopened)
            same(OverlapStatus.POTENTIAL, plan.status(one))
            same(listOf("planned.kt", "src/экран/"), plan.pairs.single().planned)
            Files.createDirectory(two.dir.resolve("src2"))
            Files.writeString(two.dir.resolve("src2/No.kt"), "no")
            Files.createDirectory(two.dir.resolve("src"))
            Files.writeString(two.dir.resolve("src/Да.kt"), "yes")
            for (task in reopened) Files.writeString(task.dir.resolve("planned.kt"), "yes")
            val mixed = detector.scan(repo, reopened)
            same(OverlapStatus.CONFIRMED, mixed.status(two))
            same(listOf("planned.kt"), mixed.pairs.single().actual)
            same(listOf("src/Да.kt", "src/экран/"), mixed.pairs.single().planned)
            yes(mixed.paths.values.none { "unrelated" in it.orEmpty() })
        }
    } finally {
        b.close()
        b.provider.close()
    }
}
