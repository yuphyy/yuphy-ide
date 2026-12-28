// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.io.IOException
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel
import yuphy.engine.process.Shell

/** Commands of the user in the folder of the project, one at a time. */
class Console(private val scope: ProjectScope, private val filesChanged: () -> Unit) {
    internal val shellName =
        Shell.forUserTerminal(scope.services).toolName().let {
            if (WINDOWS && it == "Bash") "Git Bash" else it
        }
    internal var nextEncoding: Charset? = null
    internal var runningEncoding: Charset? = null
        private set

    private var command: Cancel? = null
    private val shown = ArrayList<String>()
    private val entered = ArrayList<String>()

    val lines: List<String>
        get() = shown

    val history: List<String>
        get() = entered

    var dir: Path = scope.base
        private set

    val busy: Boolean
        get() = command != null

    fun print(text: String) {
        for (l in
            ANSI.replace(text, "")
                .replace("\r\n", "\n")
                .replace("\t", "    ")
                .trimEnd('\n')
                .split('\n')) shown.add(l.substringAfterLast('\r').take(MAX_WIDTH))
        if (shown.size > MAX_LINES) shown.subList(0, shown.size - KEPT_LINES).clear()
        scope.changed()
    }

    fun clear() {
        shown.clear()
        scope.changed()
    }

    fun run(line: String) {
        val text = line.trim()
        if (text.isEmpty() || busy) return
        entered.remove(text)
        entered.add(text)
        if (text == "clear" || text == "cls") return clear()
        print("$ $text")
        val folder = CD.matchEntire(text)
        if (folder != null) goTo(folder.groupValues[1].trim().trim('"', '\'')) else execute(text)
    }

    private fun goTo(name: String) {
        val home = System.getProperty("user.home")
        val path =
            runCatching {
                    if (name.isEmpty() || name == "~") Path.of(home)
                    else
                        dir.resolve(name.replaceFirst(HOME, Regex.escapeReplacement(home)))
                            .normalize()
                }
                .getOrNull()
        if (path != null && Files.isDirectory(path)) dir = path.toAbsolutePath()
        else print(tr("No such folder: ", "Нет такой папки: ") + name)
        scope.changed()
    }

    private fun execute(text: String) {
        val cancel = Cancel()
        command = cancel
        val encoding = nextEncoding
        nextEncoding = null
        runningEncoding = encoding
        scope.changed()
        val from = dir
        scope.execute {
            val end =
                try {
                    val code =
                        Shell.forUserTerminal(scope.services, encoding)
                            .run(
                                text,
                                from,
                                scope.dataDir.resolve("console"),
                                MAX_SECONDS,
                                cancel,
                            ) { part ->
                                scope.ui { print(part) }
                            }
                            .code()
                    if (code == 0) null else tr("exit code $code", "код выхода $code")
                } catch (e: Cancel.Cancelled) {
                    tr("stopped", "остановлено")
                } catch (e: IOException) {
                    e.message
                }
            scope.ui {
                command = null
                runningEncoding = null
                if (end != null) print("[$end]")
                filesChanged()
                scope.changed()
            }
        }
    }

    fun stop() {
        command?.cancel()
    }

    private companion object {
        const val MAX_WIDTH = 4000
        const val MAX_LINES = 5000
        const val KEPT_LINES = 4000
        const val MAX_SECONDS = 24 * 3600

        /** Colors and movements of the cursor. */
        val ANSI = Regex("\u001B\\[[0-9;?]*[A-Za-z]|\u001B\\][^\u0007]*\u0007|\u001B[()][A-Z0-9]")
        val CD = Regex("""^cd(?:\s+/d)?(?:\s+([^&|;<>]*))?$""")
        val HOME = Regex("^~(?=[/\\\\])")
    }
}
