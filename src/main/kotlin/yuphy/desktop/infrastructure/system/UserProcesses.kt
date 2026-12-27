// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.nio.file.Path
import yuphy.engine.process.ProcessLauncher
import yuphy.engine.process.ProgramFinder

/** Starts programs as a terminal of the user would. */
class UserProcesses : ProcessLauncher {
    private val variables: Map<String, String> by lazy(UserEnvironment::read)

    override fun environment(): Map<String, String> = variables

    override fun start(command: List<String>, workDir: Path): Process =
        startWithEnvironment(command, variables, workDir)

    override fun startWithEnvironment(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process = builder(command, workDir, env).redirectErrorStream(true).start()

    override fun startSeparate(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process =
        builder(command, workDir, if (env.isEmpty()) variables else variables + env).start()

    private fun builder(
        command: List<String>,
        dir: Path,
        all: Map<String, String>,
    ): ProcessBuilder {
        val program = ProgramFinder.find(command[0], all, dir) ?: command[0]
        return ProcessBuilder(listOf(program) + command.drop(1)).directory(dir.toFile()).also {
            it.environment().clear()
            it.environment().putAll(all)
        }
    }
}
