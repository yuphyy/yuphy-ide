package yuphy.desktop.testing

import com.google.gson.JsonPrimitive
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import yuphy.engine.process.ProgramFinder

/** The IDE sends real shell commands to bb. Keep its HOME and its terminal inside the test. */
internal class BbTestTerminal(private val root: Path) {
    val home: Path = Files.createDirectories(root.resolve("home"))
    private val gitHome by lazy {
        // Git Bash puts ucrt64/bin or mingw64/bin ahead of Git's cmd directory.
        val git = Path.of(checkNotNull(ProgramFinder.find("git", System.getenv(), root)))
        generateSequence(git.parent) { it.parent }
            .first {
                Files.isRegularFile(it.resolve("usr/bin/cygpath.exe")) &&
                    Files.isRegularFile(it.resolve("bin/sh.exe"))
            }
    }

    // Git Bash reports paths like /c/Users/... even though the JVM sees C:\Users\...
    fun local(name: String): Path {
        val path =
            if (File.separatorChar == '\\' && name.startsWith("/"))
                Path.of(
                    sh(root, gitHome.resolve("usr/bin/cygpath.exe").toString(), "-w", name).trim()
                )
            else Path.of(name)
        check(path.normalize().startsWith(root)) { "Outside test directory: $path" }
        return path
    }

    fun run(args: List<String>): String {
        val at = args.indexOf("--environment")
        val dir =
            if (at < 0) home
            else {
                val thread = args[at + 1].removePrefix("env_")
                local(Files.readString(root.resolve("$thread/env")))
            }
        val separator = args.indexOf("--")
        check(separator >= 0)
        val command = args.drop(separator + 1).toMutableList()
        if (command.take(2) == listOf("rm", "-f")) {
            Files.deleteIfExists(local(command[2]))
            return """{"exitCode":0,"truncated":false,"output":""}"""
        }
        check(command.first() == "sh")
        if (File.separatorChar == '\\') {
            command[0] = gitHome.resolve("bin/sh.exe").toString()
        }
        val builder = ProcessBuilder(command).directory(dir.toFile())
        builder.environment()["HOME"] = home.toString()
        builder.environment()["TMPDIR"] = root.toString()
        val process = builder.redirectError(ProcessBuilder.Redirect.INHERIT).start()
        process.outputStream.close()
        val output = JsonPrimitive(String(process.inputStream.readBytes()))
        val code = process.waitFor()
        return """{"hostId":"host_1","exitCode":$code,"truncated":false,"output":$output}"""
    }
}
