// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.util.TreeMap
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import yuphy.desktop.common.WINDOWS
import yuphy.engine.process.EnvironmentOutput

/**
 * Variables of the user's terminal: a program started from the Finder or a menu does not have them.
 */
internal object UserEnvironment {
    fun read(): Map<String, String> {
        val all: MutableMap<String, String> =
            if (WINDOWS) TreeMap(String.CASE_INSENSITIVE_ORDER) else TreeMap()
        all.putAll(System.getenv())
        if (!WINDOWS) runCatching { askShell(all) }
        return all
    }

    private fun askShell(all: MutableMap<String, String>) {
        val shell = System.getenv("SHELL") ?: "/bin/sh"
        val p =
            ProcessBuilder(shell, "-ilc", "command env -0")
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
        p.outputStream.close()
        val out = CompletableFuture.supplyAsync { p.inputStream.readBytes() }
        if (p.waitFor(6, TimeUnit.SECONDS))
            EnvironmentOutput.parse(out.get(1, TimeUnit.SECONDS), all)
        else p.destroyForcibly()
    }
}
