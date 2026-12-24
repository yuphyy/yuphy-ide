// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import yuphy.desktop.common.tr

object GitMessages {
    /** What git has said, with a hint where its words do not help. */
    fun explain(text: String): String {
        val t =
            text
                .lines()
                .filter { !it.startsWith("hint:") && it.isNotBlank() }
                .joinToString("\n")
                .trim()
                .take(1200)
        val low = t.lowercase()
        val hint =
            when {
                listOf(
                        "terminal prompts disabled",
                        "could not read username",
                        "could not read password",
                        "authentication failed",
                        "permission denied (publickey",
                        "host key verification failed",
                    )
                    .any { it in low } ->
                    tr(
                        "Git needs you to sign in. Run git fetch once in an ordinary terminal and sign in there, then try again here.",
                        "Git просит войти. Выполните один раз git fetch в обычном терминале и войдите там, потом повторите здесь.",
                    )
                "could not resolve host" in low ||
                    "failed to connect" in low ||
                    "connection timed out" in low ||
                    "unable to access" in low ->
                    tr(
                        "The server does not answer. Check the network or the VPN.",
                        "Сервер не отвечает. Проверьте сеть или VPN.",
                    )
                "protected branch" in low ->
                    tr(
                        "The branch is protected on the server: push another branch and open a pull request.",
                        "Ветка на сервере защищена: отправьте другую ветку и откройте pull request.",
                    )
                "is not a git command" in low || "unknown field name" in low ->
                    tr(
                        "This git is too old: version 2.23 or newer is needed.",
                        "Слишком старый git: нужен 2.23 или новее.",
                    )
                else -> null
            }
        return listOfNotNull(
                hint,
                t.ifEmpty {
                    if (hint == null)
                        tr(
                            "git did not do it and did not say why.",
                            "git не сделал этого и не объяснил почему.",
                        )
                    else null
                },
            )
            .joinToString("\n\n")
    }
}
