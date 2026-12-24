// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.testing

import com.google.gson.JsonParser
import java.io.File
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.infrastructure.system.UserProcesses
import yuphy.engine.process.ProcessLauncher
import yuphy.engine.process.ProgramFinder

/** Replace only the executable. LocalBbClient still supplies the arguments, stdin and timeouts. */
internal class FakeBb(private val processes: ProcessLauncher = UserProcesses()) :
    ProcessLauncher by processes {
    val root: Path = Files.createTempDirectory("bb проверка ").toRealPath()

    // The entire test classpath can exceed the command line limit on Windows.
    private val classpath =
        listOf(
                BbCli::class.java,
                Unit::class.java,
                JsonParser::class.java,
                ProgramFinder::class.java,
            )
            .joinToString(File.pathSeparator) {
                Path.of(it.protectionDomain.codeSource.location.toURI()).toString()
            }

    override fun startSeparate(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process {
        if (command.first() != "fake-bb") return processes.startSeparate(command, env, workDir)
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val launch =
            listOf(java, "-Dstdout.encoding=UTF-8", "-cp", classpath, BbCli::class.java.name)
        val arguments = listOf(root.toString()) + command.drop(1)
        return processes.startSeparate(launch + arguments.map(::encode), env, root)
    }

    // The Windows Java launcher loses non-ASCII text. Leave quotes and backslashes
    // for the native argument parser so the test exercises LocalBbClient's quoting.
    private val escaped = Regex("[^\\p{ASCII}]+|[%+]")

    private fun encode(argument: String) =
        escaped.replace(argument) { URLEncoder.encode(it.value, Charsets.UTF_8) }
}
