// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.testing

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.APPEND
import java.time.Duration

/** Only these fixed actions run in the copy. Chat text is never passed to a shell. */
internal enum class BbPlay {
    REPLY,
    ADD_TWO,
    REVIEW_TWO,
    ADD_THREE,
    PLAN,
    CHECK_NUMBERS,
    READ_NUMBERS,
    EDIT_FILES,
    CHANGE_FIVE,
    COMMIT,
    READ_HISTORY,
    ADD_D,
    MAIN,
    DETACH,
    READ_ONLY;

    fun run(dir: Path, reply: String, root: Path): String {
        fun read(name: String) = Files.readString(dir.resolve(name))
        fun write(name: String, text: String) = Files.writeString(dir.resolve(name), text)
        fun git(vararg args: String) = sh(dir, "git", *args)
        when (this) {
            REPLY -> Unit
            ADD_TWO -> {
                Files.writeString(dir.resolve("a.txt"), "two\n", APPEND)
                Files.delete(dir.resolve("old.txt"))
            }
            REVIEW_TWO -> write("seen", read("a.txt"))
            ADD_THREE -> Files.writeString(dir.resolve("a.txt"), "three\n", APPEND)
            PLAN -> write("plan.txt", "begun\n")
            CHECK_NUMBERS -> check(Files.isRegularFile(dir.resolve("numbers.txt")))
            READ_NUMBERS -> return read("numbers.txt") + read("plan.txt") + reply
            EDIT_FILES -> {
                write("a.txt", read("a.txt").replace("\n2", "\ntwo"))
                Files.delete(dir.resolve("gone.txt"))
                write("new file.txt", "new\n")
                write(".env", "bad\n")
            }
            CHANGE_FIVE -> {
                awaitLocalEdit(root)
                write("f", "FIVE\n")
                write("a.txt", read("a.txt").replace("\n5", "\nfive"))
                write("b.txt", "theirs\n")
            }
            COMMIT -> {
                git("switch", "-q", "-c", "feature/T-1")
                write("c.txt", "c\n")
                git("add", "c.txt")
                git("commit", "-qm", "Add c")
                git("rm", "-q", "gone.txt")
                git("commit", "-qm", "No gone")
                Files.writeString(dir.resolve("c.txt"), "more\n", APPEND)
            }
            READ_HISTORY ->
                write("seen.txt", git("log", "-1", "--format=%s") + git("branch", "--show-current"))
            ADD_D -> {
                write("d.txt", "d\n")
                git("add", "d.txt")
                git("commit", "-qm", "Add d")
            }
            MAIN -> git("switch", "-q", "-c", "main")
            DETACH -> {
                git("checkout", "-q", "--detach")
                write("e.txt", "e\n")
            }
            READ_ONLY -> write("no.txt", "no\n")
        }
        return reply
    }

    private fun awaitLocalEdit(root: Path) {
        val start = System.nanoTime()
        while (!Files.exists(root.resolve("edited"))) {
            check(System.nanoTime() - start < Duration.ofSeconds(30).toNanos()) {
                "Missing local edit"
            }
            Thread.sleep(30)
        }
    }
}
