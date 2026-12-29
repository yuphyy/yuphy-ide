// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import java.nio.file.Path
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel
import yuphy.engine.process.ProcessLauncher

/** The script is fixed. User paths and names are argv, never shell source or bb commands. */
internal object WslWorkspace {
    private const val MAX_REPLY = 16384
    internal val probe =
        $$"""
        set -eu
        PATH=/usr/bin:/bin
        export PATH GIT_OPTIONAL_LOCKS=0 GIT_NO_LAZY_FETCH=1 GIT_TERMINAL_PROMPT=0
        unset GIT_DIR GIT_WORK_TREE GIT_COMMON_DIR GIT_INDEX_FILE GIT_OBJECT_DIRECTORY
        case "$(uname -r)" in *WSL2*|*wsl2*) ;; *) exit 1 ;; esac
        count=0
        for file in "$HOME"/.bb/host-id "$HOME"/.bb-machines/*/host-id; do
            test -f "$file" || continue
            test "$(realpath -e -- "$file")" = "$file" || continue
            test "$(head -c 257 -- "$file")" = "$1" || continue
            count=$((count+1))
        done
        test "$count" = 1
        cd /
        root=$(wslpath -a -u "$2")
        test "$(realpath -e -- "$root")" = "$root"
        cd "$root"
        if ! top=$(git rev-parse --show-toplevel); then
            echo git-root-unavailable
            exit 1
        fi
        test "$top" = "$root"
        common=$(git rev-parse --path-format=absolute --git-common-dir)
        test "$(realpath -e -- "$common")" = "$common"
        test "$(wslpath -a -u "$3")" = "$common"
        printf '%s\n' "$WSL_DISTRO_NAME" "$root" "$(wslpath -w "$root")" "$(wslpath -w "$common")"
        git symbolic-ref HEAD
        git rev-parse --verify HEAD
        """
            .trimIndent()

    fun resolve(
        launcher: ProcessLauncher,
        home: Path,
        host: String,
        folder: String,
        common: String,
        branch: String,
        head: String,
        distro: String,
        cancel: Cancel,
    ): String? {
        if (!WINDOWS || !Regex("[A-Za-z0-9][A-Za-z0-9_. -]{0,100}").matches(distro)) return null
        val exe = Path.of(System.getenv("SystemRoot"), "System32", "wsl.exe")
        val args =
            listOf(
                exe.toString(),
                "--distribution",
                distro,
                "--exec",
                "/bin/sh",
                "-s",
                "--",
                host,
                folder,
                common,
            )
        val process = launcher.startSeparate(args, emptyMap(), home)
        val stop = Runnable { process.destroyForcibly() }
        cancel.onCancel(stop)
        try {
            ProcessTimeout(10, process).use {
                readLines(process.errorStream) {}
                process.outputStream.use { stream -> stream.write((probe + "\n").toByteArray()) }
                val bytes = process.inputStream.use { stream -> stream.readNBytes(MAX_REPLY) }
                if (bytes.size == MAX_REPLY) return null
                val exitCode = process.waitFor()
                if (it.isOver) return null
                cancel.check()
                return mapped(
                    String(bytes, Charsets.UTF_8).lines().dropLastWhile(String::isEmpty),
                    distro,
                    folder,
                    common,
                    branch,
                    head,
                    exitCode,
                )
            }
        } finally {
            cancel.remove(stop)
            if (process.isAlive) stop.run()
        }
    }

    internal fun mapped(
        lines: List<String>,
        distro: String,
        folder: String,
        common: String,
        branch: String,
        head: String,
        exitCode: Int = 0,
    ): String? {
        if (exitCode == 1 && lines == listOf("git-root-unavailable"))
            error(
                tr(
                    "Git in WSL2 could not open this worktree. Check Git versions and whether the .git link works in this distribution.",
                    "Git в WSL2 не смог открыть рабочее дерево. Сверьте версии Git и проверьте, доступен ли путь из файла .git в этом дистрибутиве.",
                )
            )
        if (exitCode != 0) return null
        if (
            lines.size != 6 ||
                lines[0] != distro ||
                lines[2] != folder ||
                lines[3] != common ||
                lines[4] != "refs/heads/$branch" ||
                lines[5] != head
        )
            return null
        return lines[1].takeIf {
            it.startsWith("/") &&
                it.drop(1).split('/').none { part -> part in listOf("", ".", "..") }
        }
    }
}
