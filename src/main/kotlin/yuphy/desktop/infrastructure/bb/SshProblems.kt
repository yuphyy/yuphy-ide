// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.bb

import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer

/** What the words of ssh mean for the user. */
internal object SshProblems {
    fun temporary(said: String): Boolean {
        if (
            "Permission denied" in said ||
                "authentication failures" in said ||
                "host key" in said.lowercase()
        )
            return false
        return "timed out" in said ||
            "refused" in said ||
            "unreachable" in said ||
            "No route" in said ||
            "Connection reset" in said ||
            "Temporary failure in name resolution" in said
    }

    fun explain(server: BbServer, said: String): String {
        val host = server.host.trim()
        val to =
            if (':' in host)
                "-p " + host.substringAfterLast(':') + " " + host.substringBeforeLast(':')
            else host
        val what =
            when {
                "Host key verification failed" in said ||
                    "host key" in said.lowercase() && "changed" in said.lowercase() ->
                    if ("CHANGED" in said)
                        tr(
                            "The server shows another key than before. Ask its owner whether it was reinstalled; until then do not connect.",
                            "Сервер показывает не тот ключ, что раньше. Спросите владельца, переустанавливали ли его; до ответа не подключайтесь.",
                        )
                    else
                        tr(
                            "This server is not known to your computer yet. Run “ssh $to” in a terminal once, compare the fingerprint and answer yes.",
                            "Ваш компьютер ещё не знает этот сервер. Один раз выполните в терминале «ssh $to», сверьте отпечаток и ответьте yes.",
                        )
                "Permission denied" in said || "Too many authentication failures" in said ->
                    tr(
                        "The server did not accept the key. The connection needs a key of ssh without a password, or one that is loaded into the agent of ssh: check that “ssh $to” enters without questions.",
                        "Сервер не принял ключ. Нужен ключ ssh без пароля или загруженный в ssh-agent: проверьте, что «ssh $to» входит без вопросов.",
                    )
                "Could not resolve hostname" in said ->
                    tr("There is no server with the name $host.", "Сервера с именем $host нет.")
                temporary(said) ->
                    tr(
                        "$host does not answer. Is the VPN on, is the port right?",
                        "$host не отвечает. Включён ли VPN, верный ли порт?",
                    )
                else -> tr("The connection with $host has broken.", "Связь с $host оборвалась.")
            }
        return if (said.isEmpty()) what
        else
            what +
                "\n" +
                said.lines().filter { !it.startsWith("@@@") }.takeLast(4).joinToString("\n")
    }
}
