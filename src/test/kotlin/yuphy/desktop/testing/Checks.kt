// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.testing

import java.nio.file.Path
import yuphy.desktop.application.git.Branches
import yuphy.desktop.domain.git.Branch
import yuphy.engine.testing.TestRun

/** Runs one test and prints its outcome. */
fun test(name: String, body: () -> Unit) = TestRun.test(name, body)

fun <T> same(expected: T, got: T) {
    if (expected != got) throw AssertionError("expected «$expected», got «$got»")
}

fun yes(ok: Boolean, what: String = "") {
    if (!ok) throw AssertionError("not so: $what")
}

/** Waits until something that goes on in the background is there. */
fun waitFor(what: String, seconds: Int = 20, ready: () -> Boolean) {
    val end = System.currentTimeMillis() + seconds * 1000
    while (!onUi(ready)) {
        if (System.currentTimeMillis() > end) throw AssertionError("not in time: $what")
        Thread.sleep(30)
    }
}

/** Runs a program and returns its output; it must end well. */
fun sh(dir: Path, vararg command: String): String {
    val p = ProcessBuilder(*command).directory(dir.toFile()).redirectErrorStream(true).start()
    val out = String(p.inputStream.readBytes())
    if (p.waitFor() != 0) throw AssertionError("${command.joinToString(" ")}: $out")
    return out
}

fun named(branches: Branches, name: String): Branch =
    branches.list!!.firstOrNull { it.name == name }
        ?: throw AssertionError("no branch $name in ${branches.list!!.map { it.name }}")

/** A record of the log as the server of bb 0.52.0 writes it. */
fun bbRecord(seq: Int, type: String, data: String) =
    """{"id":"evt_$seq","seq":$seq,"type":"$type","threadId":"thr_1","createdAt":1,"scope":{"kind":"turn"},"data":$data}"""
