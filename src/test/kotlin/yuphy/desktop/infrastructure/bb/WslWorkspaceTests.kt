// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import yuphy.desktop.common.OS_NAME
import yuphy.desktop.testing.*
import yuphy.engine.common.Lang

internal fun wslWorkspaceTests() {
    test("WSL: only the probe's Git failure is reported as an unreadable worktree") {
        val marker = listOf("git-root-unavailable")
        fun read(exit: Int, lines: List<String>) =
            WslWorkspace.mapped(lines, "Test", "project", "repo", "topic", "abc", exit)
        same(null, read(0, marker))
        same(null, read(1, emptyList()))
        same(null, read(1, marker + "unexpected"))
        same(
            null,
            read(1, listOf("Test", "/project", "project", "repo", "refs/heads/topic", "abc")),
        )
        try {
            for (lang in listOf("en", "ru")) {
                Lang.set(lang)
                val failure = runCatching { read(1, marker) }.exceptionOrNull()
                yes(failure is IllegalStateException)
                yes(
                    failure
                        ?.message
                        .orEmpty()
                        .contains(if (lang == "en") "Git in WSL2" else "Git в WSL2")
                )
            }
        } finally {
            Lang.set("en")
        }
    }

    if (!OS_NAME.startsWith("linux")) return
    test(
        "WSL probe with simulated mapping and real Linux Git distinguishes registration from a broken Git link"
    ) {
        val home = Files.createTempDirectory("Проверка WSL ").toRealPath()
        val root = Files.createDirectory(home.resolve("Проект"))
        val linked = home.resolve("Задача А")
        val broken = Files.createDirectory(home.resolve("Задача Б"))
        val common = root.resolve(".git").toString()
        val registration = Files.createDirectories(home.resolve(".bb")).resolve("host-id")
        Files.writeString(registration, "registered\n")
        sh(root, "git", "init", "-q", "-b", "main")
        sh(root, "git", "commit", "-q", "--allow-empty", "-m", "base")
        sh(root, "git", "worktree", "add", "-q", "-b", "topic", linked.toString(), "HEAD")
        val head = sh(root, "git", "rev-parse", "HEAD").trim()
        val link = "gitdir: D:/Test/.git/worktrees/example\n"
        Files.writeString(broken.resolve(".git"), link)

        // Only the distribution and path conversion are simulated. Git reads both directories.
        fun probe(dir: Path, host: String): String? {
            val shell =
                ProcessBuilder("/bin/sh", "-s", "--", host, dir.toString(), common)
                    .directory(home.toFile())
            shell.environment()["HOME"] = home.toString()
            shell.environment()["WSL_DISTRO_NAME"] = "Test"
            val process = shell.redirectError(ProcessBuilder.Redirect.DISCARD).start()
            val prefix =
                """
                uname() { echo test-WSL2; }
                wslpath() { if [ "$1" = -w ]; then echo "$2"; else echo "$3"; fi; }
                """
                    .trimIndent()
            process.outputStream.bufferedWriter().use {
                it.write(prefix + "\n" + WslWorkspace.probe + "\n")
            }
            try {
                yes(process.waitFor(15, TimeUnit.SECONDS))
                val lines = process.inputStream.bufferedReader().use { it.readLines() }
                return WslWorkspace.mapped(
                    lines,
                    "Test",
                    dir.toString(),
                    common,
                    "topic",
                    head,
                    process.exitValue(),
                )
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        }
        same(linked.toString(), probe(linked, "registered"))
        same(null, probe(broken, "wrong"))
        val reason = runCatching { probe(broken, "registered") }.exceptionOrNull()
        yes(reason?.message.orEmpty().contains("Git in WSL2"))
        same(link, Files.readString(broken.resolve(".git")))
        same(head, sh(root, "git", "rev-parse", "HEAD").trim())
    }
}
