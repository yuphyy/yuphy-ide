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
import yuphy.engine.process.TerminalText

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
    private var sequence = 0L
    private var replay = 0L
    private var start = 0
    private var last: TerminalText? = null
    private var original: Charset? = null
    private val results = mutableMapOf<Int, String>()
    internal var lastResult = -1
        private set

    internal val canReadAgain
        get() = last != null

    internal fun result(index: Int) = results[index]

    internal fun forgetOutput() {
        sequence++
        replay++
        last = null
        lastResult = -1
    }

    private fun String.label() =
        if (equals("IBM866", true)) "OEM 866"
        else if (equals("windows-1251", true)) "Windows-1251" else this

    private fun mode(reading: TerminalText.Reading?, encoding: Charset?) =
        when {
            encoding != null -> encoding.name().label()
            reading == null -> tr("Auto", "Авто")
            reading.encoding() == "mixed" -> tr("Auto · mixed", "Авто · разные кодировки")
            reading.uncertain() -> tr("Auto · check encoding", "Авто · проверьте кодировку")
            reading.encoding() == "UTF-8" -> "UTF-8"
            else -> tr("Auto · likely ", "Авто · вероятно ") + reading.encoding().label()
        }

    internal fun readAgain(encoding: Charset?) {
        val retained = last ?: return
        val selected = encoding ?: original
        val ticket = ++replay
        scope.background {
            val reading = retained.read(selected)
            val replacement = clean(reading.text())
            scope.ui {
                if (
                    last !== retained ||
                        ticket != replay ||
                        lastResult < start ||
                        replacement.size + shown.size - (lastResult - start + 1) > MAX_LINES
                )
                    return@ui
                val code = results.remove(lastResult)?.substringBefore(" · ") ?: return@ui
                shown.subList(start, lastResult + 1).clear()
                shown.addAll(start, replacement)
                lastResult = start + replacement.lastIndex
                results[lastResult] = code + " · " + mode(reading, selected)
                scope.changed()
            }
        }
    }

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

    private fun clean(text: String) =
        ANSI.replace(text, "")
            .replace("\r\n", "\n")
            .replace("\t", "    ")
            .trimEnd('\n')
            .split('\n')
            .map { it.substringAfterLast('\r').take(MAX_WIDTH) }

    fun print(text: String) {
        forgetOutput()
        append(text)
    }

    private fun append(text: String) {
        shown.addAll(clean(text))
        if (shown.size > MAX_LINES) {
            val removed = shown.size - KEPT_LINES
            shown.subList(0, removed).clear()
            val kept = results.filterKeys { it >= removed }.mapKeys { it.key - removed }
            results.clear()
            results.putAll(kept)
            start -= removed
            if (start < 0) {
                last = null
                lastResult = -1
            }
        }
        scope.changed()
    }

    fun clear() {
        forgetOutput()
        results.clear()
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
        val ticket = sequence
        start = shown.size
        scope.execute {
            val shell = Shell.forUserTerminal(scope.services, encoding)
            var status = tr("Failed", "Ошибка")
            val error =
                try {
                    val code =
                        shell
                            .run(
                                text,
                                from,
                                scope.dataDir.resolve("console"),
                                MAX_SECONDS,
                                cancel,
                            ) { part ->
                                scope.ui { if (command === cancel) append(part) }
                            }
                            .code()
                    status =
                        if (code == Shell.STOPPED) tr("Timed out", "Время истекло")
                        else tr("Exit code $code", "Код выхода $code")
                    if (code == 0) null
                    else if (code == Shell.STOPPED) status
                    else tr("exit code $code", "код выхода $code")
                } catch (e: Cancel.Cancelled) {
                    status = tr("Stopped", "Остановлено")
                    tr("stopped", "остановлено")
                } catch (e: IOException) {
                    e.message ?: status
                }
            val retained = shell.lastOutput()
            val mode = mode(retained?.read(encoding), encoding)
            scope.ui {
                command = null
                runningEncoding = null
                if (sequence == ticket && start >= 0 && shown.isNotEmpty()) {
                    lastResult = shown.lastIndex
                    results[lastResult] = status + if (WINDOWS) " · $mode" else ""
                    if (lastResult >= start) last = retained
                    original = encoding
                }
                if (error != null) append("[$error]")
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
