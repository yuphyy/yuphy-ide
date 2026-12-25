// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import java.util.Base64
import yuphy.desktop.application.port.BbClient
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbException
import yuphy.engine.file.SkippedFolders

internal object FileTransfer {
    private val quote = ShellText::quote
    private const val INLINE = 11_000
    private val chatName = Regex("[a-zA-Z0-9_-]+")

    fun send(
        client: BbClient,
        home: String,
        root: String,
        chat: String,
        payload: ByteArray,
    ): String {
        require(chatName.matches(chat))
        val parts = if (payload.size > INLINE) client.put(payload, "$home/tmp") else emptyList()
        val names = parts.joinToString(" ", transform = quote)
        val source =
            when {
                payload.isEmpty() -> ":"
                parts.isEmpty() -> "printf %s " + Base64.getEncoder().encodeToString(payload)
                else -> "cat $names"
            }
        val out =
            client.script(
                """
            set -e
            umask 077
            root=${quote(root)}
            mkdir -p "${'$'}root"
            cd "${'$'}root"
            stage=${'$'}(mktemp -d ./upload.XXXXXXXX)
            trap 'rm -rf -- "${'$'}stage"' EXIT
            ${source} >"${'$'}stage/encoded"
            ${if (names.isEmpty()) ":" else "rm -f -- $names"}
            tr -d '\r' <"${'$'}stage/encoded" >"${'$'}stage/input"
            base64 -d <"${'$'}stage/input" >"${'$'}stage/list"
            mkdir "${'$'}stage/new"
            while IFS=: read -r encoded mode data; do
              path=${'$'}(printf %s "${'$'}encoded" | base64 -d)
              case "/${'$'}path/" in *'/../'*|*'/./'*|*'//'*) exit 1;; esac
              file="${'$'}stage/new/${'$'}path"
              mkdir -p -- "${'$'}{file%/*}"
              printf %s "${'$'}data" | base64 -d >"${'$'}file"
              if [ "${'$'}mode" = x ]; then chmod +x "${'$'}file"; fi
            done <"${'$'}stage/list"
            dest=./${quote(chat)}
            if [ -e "${'$'}dest" ] || [ -L "${'$'}dest" ]; then mv -- "${'$'}dest" "${'$'}stage/old"; fi
            if ! mv -- "${'$'}stage/new" "${'$'}dest"; then
              trap - EXIT
              if [ -d "${'$'}stage/old" ]; then mv -- "${'$'}stage/old" "${'$'}dest"; fi
              exit 1
            fi
            cd "${'$'}dest"
            pwd -P
        """
                    .trimIndent()
            )
        if (!out.ok || out.text.isBlank())
            throw BbException(
                tr(
                    "Could not copy files to bb. Check free space, write access and base64 on the server, then retry.",
                    "Не удалось скопировать файлы в bb. Проверьте место на сервере, права на запись и наличие base64, затем повторите попытку.",
                )
            )
        return out.text.trim().lines().last()
    }

    fun forget(root: String, chat: String): String {
        require(chatName.matches(chat))
        return "cd ${quote(root)} || exit 0\nrm -rf -- ./${quote(chat)} ./${quote("$chat-")}*"
    }

    // A final empty field is mandatory. A partial listing must never look like a deletion.
    val collect: String by lazy {
        val skip = SkippedFolders.NAMES.sorted().joinToString(" -o ") { "-name " + quote(it) }
        """
            set -e
            find . \( -type d \( $skip \) -prune \) -o \( -type f -exec sh -c '
                set -e
                for file do
                  [ ! -L "${'$'}file" ] && [ -f "${'$'}file" ] || exit 1
                  [ "${'$'}(wc -c <"${'$'}file")" -le ${FileMirror.MAX_FILE} ] || exit 1
                  mode=f
                  if [ -x "${'$'}file" ]; then mode=x; fi
                  printf "%s\000%s\000" "${'$'}file" "${'$'}mode"
                  base64 <"${'$'}file"
                  printf "\000"
                done
            ' sh {} + \)
            printf "\000"
        """
            .trimIndent()
    }
}
