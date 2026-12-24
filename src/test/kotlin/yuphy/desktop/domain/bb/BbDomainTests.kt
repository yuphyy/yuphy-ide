// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.bb

import com.google.gson.JsonParser
import java.time.Instant
import yuphy.desktop.application.bb.BbWorkFiles
import yuphy.desktop.application.bb.ShellText
import yuphy.desktop.common.text
import yuphy.desktop.infrastructure.bb.quotedForWindows
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes
import yuphy.engine.common.Lang

internal fun bbDomainTests() {
    test("bb: blocks with tasks for the team") {
        val t =
            DelegationProtocol.read(
                "I will hand it over.\n\n```delegate\n{\"agent\": \"Dev\", \"title\": \"Cart\", \"task\": \"Fix\nit\", \"accept\": [\"tests pass\"]}\n```\n"
            )
        same("I will hand it over.", t.rest)
        same(
            "Dev|Cart|Fix\nit",
            t.tasks.single().let {
                listOf("agent", "title", "task").joinToString("|") { k -> it.text(k) }
            },
        )
        val plain =
            DelegationProtocol.read(
                "~~~ delegate\nagent: Dev\ntitle: Cart\ntask: Fix it\nand test\naccept:\n- one\n- two\n~~~"
            )
        same("Fix it\nand test", plain.tasks.single().text("task"))
        same(2, plain.tasks.single().getAsJsonArray("accept").size())
        same(
            2,
            DelegationProtocol.read(
                    "```delegate\n{\"task\":\"a\"}\n```\ntext\n```delegate\n{\"task\":\"b\"}\n```"
                )
                .tasks
                .size,
        )
        same(
            1,
            DelegationProtocol.read("```delegate\n{\"task\":\"a\"}").tasks.size,
        ) // the last fence was forgotten
        yes(DelegationProtocol.read("```delegate\nnothing here\n```").broken != null)
        yes(
            DelegationProtocol.read("Use `delegate` in C#:\n```csharp\ndelegate void A();\n```")
                .let { it.tasks.isEmpty() && it.broken == null }
        )
        same("Text", DelegationProtocol.hide("Text\n```delegate\n{\"agent\": \"De").trim())
        same("Text ```js\nx\n```", DelegationProtocol.hide("Text ```js\nx\n```"))
        val card = "```ui\nCard(\"Task\", [Changes(\"uncommitted\")])\n```"
        same("Done.\n\nMore", DelegationProtocol.hide("Done.\n$card\nMore"))
        same("```ui\nx\n```", DelegationProtocol.hide("```ui\nx\n```"))
    }

    test("bb: what the providers have left") {
        Lang.set("ru")
        val u =
            BbUsage.card(
                JsonParser.parseString(
                        """{"machines":[{"id":"h","displayName":"vps","status":"connected","error":null,"providers":[
            {"id":"1","providerId":"codex","accountLabel":null,"displayName":"Codex","signInHint":"Run codex","expiredHint":"Expired","usage":{"status":"ok","accountEmail":"a@b.c","planLabel":"Pro","windows":[
              {"label":"Five-hour limit","usedPercent":42.4,"resetsAt":"2026-12-22T17:00:00.000Z","cost":null},{"label":"Weekly · Opus","usedPercent":91,"resetsAt":null,"cost":{"usedUsdCents":1230,"limitUsdCents":5000}}]}},
            {"id":"2","providerId":"claude-code","accountLabel":null,"displayName":"Claude Code","signInHint":"Run claude","expiredHint":"Expired","usage":{"status":"unauthenticated"}},
            {"id":"3","providerId":"x","accountLabel":null,"displayName":"X","signInHint":"","expiredHint":"","refreshError":"no net","usage":null}]},
            {"id":"source:account-pool","displayName":"Pool","status":"connected","providers":[],"error":"Usage resources could not be listed."}]}"""
                    )
                    .asJsonObject
            )
        same(listOf("vps", "Pool"), u.groups.map { it.name })
        same(
            listOf(
                "Codex Pro a@b.c ok ",
                "Claude Code   unauthenticated Run claude",
                "X   error no net",
            ),
            u.groups[0].list.map { "${it.name} ${it.plan} ${it.who} ${it.state} ${it.note}" },
        )
        same(listOf("5 часов", "Неделя · Opus"), u.groups[0].list[0].limits.map { it.label })
        same(91.0, u.fullest!!.used)
        same("Codex", u.of("Claude Code")!!.name)
        same(
            Instant.parse("2026-12-22T17:00:00Z").toEpochMilli(),
            u.groups[0].list[0].limits[0].resets,
        )
        same(1230L to 5000L, u.groups[0].list[0].limits[1].let { it.spent!! to it.room!! })
        val old =
            BbUsage.plain(
                JsonParser.parseString(
                        """{"codex":{"status":"ok","accountEmail":null,"planLabel":null,"windows":[{"label":"Odd","usedPercent":1}]},"claude-code":{"status":"not_installed"}}"""
                    )
                    .asJsonObject,
                mapOf("codex" to "Codex"),
            )
        same(
            listOf("Codex ok Odd", "claude-code not_installed "),
            old.groups[0].list.map {
                "${it.name} ${it.state} ${it.limits.joinToString { l -> l.label }}"
            },
        )
        Lang.set("en")
    }

    test("bb: servers, repositories and what bb cannot see") {
        for (h in listOf("vps", "dev@bb.example.com", "dev@10.0.0.7:2222", "my-box_1")) yes(
            BbServer(host = h).ready,
            h,
        )
        for (h in listOf("", "-oProxyCommand=x", "a b", "dev@-x", "vps;ls", "dev@host:port")) yes(
            !BbServer(host = h).ready,
            h,
        )
        yes(BbServer(ssh = false).ready && !BbServer(ssh = false, address = "bb.example.com").ready)
        same(
            "https://bb.example.com/projects/p/threads/t",
            BbServer(address = "https://bb.example.com/ ").page("p", "t"),
        )
        val config = "Host vps work\n  HostName 10.0.0.7\nhost=old\nHost *\nHost !x *.lan\n"
        same(listOf("vps", "work", "old"), BbServer.hosts(config.lines()))
        for ((a, b) in
            listOf(
                "git@github.com:Me/shop.git" to "https://github.com/me/shop",
                "ssh://git@git.corp:7999/pay/shop.git" to "https://user@git.corp/pay/shop/",
                "/srv/shop.git" to "/srv/shop",
            )) yes(GitAddress.same(a, b), "$a $b")
        yes(
            !GitAddress.same("git@github.com:me/shop.git", "git@github.com:me/shop2.git") &&
                !GitAddress.same("", "")
        )
        val all =
            listOf(
                BbProject("1", "shop", "https://github.com/me/shop.git", ""),
                BbProject("2", "pay", "", ""),
            )
        same("1", GitAddress.findProject(all, listOf("git@github-work:me/shop.git")).id)
        yes(
            "shop, pay" in
                runCatching { GitAddress.findProject(all, listOf("git@x:me/other.git")) }
                    .exceptionOrNull()!!
                    .message!!
        )
        same("", LocalProjectState(false, emptyList(), "origin/main", "main", 0, 0).invisibleToBb())
        same(
            "bb does not see what is only on your computer: 2 commits, 1 uncommitted file.",
            LocalProjectState(false, emptyList(), "origin/main", "main", 2, 1).invisibleToBb(),
        )
        yes(
            "only on your computer" in
                LocalProjectState(false, emptyList(), "", "feature", 0, 0).invisibleToBb()
        )
        same("'it'\\''s \$HOME'", ShellText.quote("it's \$HOME"))
        same("--prompt-file", ShellText.quote("--prompt-file"))
        val f =
            BbWorkFiles.files(
                "1\t0\tCart.java\u0000-\t-\tlogo with a space.png\u00000\t7\told.txt\u0000",
                "M\u0000Cart.java\u0000A\u0000logo with a space.png\u0000D\u0000old.txt\u0000",
            )
        same(
            listOf("Cart.java 1 0", "logo with a space.png 0 0 new binary", "old.txt 0 7 deleted"),
            f.map {
                "${it.path} ${it.added} ${it.removed}" +
                    (if (it.created) " new" else "") +
                    (if (it.deleted) " deleted" else "") +
                    if (it.binary) " binary" else ""
            },
        )
    }

    test("bb: arguments for Windows, addresses behind getbb.app") {
        same("plain text", quotedForWindows("plain text"))
        same("\"{\\\"a\\\":\\\"b c\\\"}\"", quotedForWindows("{\"a\":\"b c\"}"))
        same("\"C:\\dir\\\\\\\"x\\\\\"", quotedForWindows("C:\\dir\\\"x\\"))
        same(
            "https://me.getbb.app",
            BbServer(address = "https://Me.getbb.app/projects/p/threads/t/").web,
        )
        same("https://getbb.app", BbServer(address = "https://me.getbb.app").gate)
        for (a in
            listOf(
                "https://bb.corp.ru",
                "https://getbb.app.evil.com",
                "https://xgetbb.app",
                "",
            )) same(null, BbServer(address = a).gate)
    }
}
