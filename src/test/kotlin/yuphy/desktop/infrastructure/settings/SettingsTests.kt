// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.settings

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import yuphy.desktop.application.settings.ProviderKeys
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.domain.settings.ModelRef
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes

internal fun settingsTests() {
    test("settings: defaults, saving, an old file, a broken file") {
        val dir = Files.createTempDirectory("settings")
        val s = SettingsFile(dir)
        same("en", s.value.language)
        same("ask", s.value.config().access().id())
        s.update { it.copy(model = "glm-5.4", language = "ru", recent = listOf("/a", "/b")) }
        val again = SettingsFile(dir).value
        same("glm-5.4", again.model)
        same("ru", again.language)
        same(listOf("/a", "/b"), again.recent)
        Files.writeString(
            dir.resolve("settings.json"),
            """{"model":"x","token":"of an old version","unknown":1,"theme":null}""",
        )
        same("x", SettingsFile(dir).value.model)
        same("dark", SettingsFile(dir).value.theme)
        same(100, SettingsFile(dir).value.maxSteps)
        Files.writeString(dir.resolve("settings.json"), "{broken")
        same("", SettingsFile(dir).value.model)
        same("{broken", Files.readString(dir.resolve("settings.broken.json")))
    }

    test("secrets: kept, not readable in the file name or by others, removed") {
        val dir = Files.createTempDirectory("secrets")
        ProtectedKeyStore(dir).set("key-api.z.ai", "sk-Ключ-1")
        same("sk-Ключ-1", ProtectedKeyStore(dir).get("key-api.z.ai"))
        Files.list(dir).use { s ->
            s.forEach { f ->
                yes(!Files.readString(f).contains("sk-"), "the key is written as it is")
                if (!WINDOWS)
                    same(
                        "rw-------",
                        PosixFilePermissions.toString(Files.getPosixFilePermissions(f)),
                    )
            }
        }
        ProtectedKeyStore(dir).set("key-api.z.ai", "")
        same("", ProtectedKeyStore(dir).get("key-api.z.ai"))
    }

    test("a key belongs to its provider") {
        val home = Files.createTempDirectory("keys")
        val h = ProviderKeys(ProtectedKeyStore(home))
        fun keyFor(c: Connection, all: List<Connection> = emptyList()) = h.keyFor(c, all)
        h.setKey(Connection("main", baseUrl = "https://api.z.ai/api/paas/v4"), "one")
        same("one", keyFor(Connection("main", baseUrl = "https://API.z.ai/other")))
        same("", keyFor(Connection("main", baseUrl = "https://api.deepseek.com/v1")))
        same("", keyFor(Connection("main")))
        // another connection to the same address takes this key until it has its own
        val main = Connection("main", baseUrl = "https://api.z.ai/api/paas/v4")
        val second = Connection("b2", baseUrl = "https://api.z.ai/v1")
        same("one", keyFor(second, listOf(main, second)))
        same("", keyFor(second, listOf(second)))
        h.setKey(second, "two")
        same("two", keyFor(second, listOf(main, second)))
        same("one", keyFor(main, listOf(main, second)))
        same("", keyFor(second.copy(baseUrl = "https://evil.example/v1"), listOf(main, second)))
        same("two", ProtectedKeyStore(home).get("key-api.z.ai.b2"))
        h.setKey(second, "")
        same("one", keyFor(second, listOf(main, second)))
    }

    test("several connections: an old file, the main one, a removed one") {
        val dir = Files.createTempDirectory("connections")
        Files.writeString(
            dir.resolve("settings.json"),
            """{"baseUrl":"https://api.z.ai/v4","model":"glm-5.4","extraModels":"glm-5-air | Air","effort":"high","vision":true}""",
        )
        val s = SettingsFile(dir)
        same(
            listOf(
                Connection(
                    "main",
                    "",
                    "https://api.z.ai/v4",
                    "glm-5.4",
                    "glm-5-air | Air",
                    "high",
                    true,
                )
            ),
            s.value.connections(),
        )
        val deep =
            Connection(
                "d1",
                "Cheap",
                "https://api.deepseek.com/v1",
                "deepseek-chat",
                contextTokens = 64_000,
            )
        s.update { it.withConnections(it.connections() + deep) }
        val again = SettingsFile(dir).value
        same(2, again.connections().size)
        same(deep, again.connection("d1"))
        same("main", again.connection("no such").id)
        same("deepseek-chat", again.config(deep).model())
        same(64_000, again.config(deep).contextTokens())
        yes(!again.config(deep).vision() && again.config().vision())
        // the order decides which one is the main; ids stay
        val turned = again.withConnections(again.connections().reversed())
        same(listOf("d1", "main"), turned.connections().map { it.id })
        same("deepseek-chat", turned.config().model())
        same("glm-5.4", turned.connection("main").model)
        same(turned, SettingsFile.fromJson(Gson().toJson(turned)))
        // a file edited by hand: missing fields and a repeated id
        val hand =
            SettingsFile.fromJson(
                """{"baseUrl":"https://a/v1","model":"m","more":[{"id":"x","model":"y"},{"id":"x","model":"z"},{"model":"no id"}]}"""
            )
        same(listOf(Connection("x", model = "y")), hand.more)
        same("api.deepseek.com", deep.host)
        same("Cheap", deep.title)
        same("deepseek-chat", deep.copy(name = " ").title)
    }

    test("the main model: any of all the providers") {
        val one = Connection("a", "One", "https://a/v1", "m1", "m2 | Second")
        val two = Connection("b", "Two", "https://b/v1", "x1")
        val s =
            Settings()
                .withConnections(listOf(one, two))
                .copy(bb = listOf(BbServer(id = "s", host = "dev@host")))
        same(ModelRef("a", "", ""), s.main())
        same(ModelRef("a", "m2", "high"), s.withMain(ModelRef("a", "m2", "high")).main())
        same(ModelRef("a", "", ""), s.withMain(ModelRef("a", "gone", "high")).main())
        same(ModelRef("b", "", ""), s.withMain(ModelRef("b", "", "")).main())
        same(
            "b",
            s.withMain(ModelRef("b", "", "")).connection("removed").id,
        ) // old chats go to the main one
        same(ModelRef("s", "codex/x", ""), s.withMain(ModelRef("s", "codex/x", "")).main())
        same("a", s.withMain(ModelRef("s", "codex/x", "")).connection("removed").id)
        same(ModelRef("a", "", ""), s.withMain(ModelRef("nobody", "", "")).main())
        same(ModelRef("b", "", ""), Settings().withConnections(listOf(Connection("a"), two)).main())
        same(ModelRef("b", "", ""), s.withMain(ModelRef("s", "", "")).copy(commitId = "b").writer())
        same(
            ModelRef("s", "", ""),
            s.withMain(ModelRef("s", "", "")).copy(commitId = "gone").writer(),
        )
        val dir = Files.createTempDirectory("main")
        SettingsFile(dir).update { s.withMain(ModelRef("s", "codex/x", "low")) }
        same(ModelRef("s", "codex/x", "low"), SettingsFile(dir).value.main())
        Files.writeString(
            dir.resolve("settings.json"),
            """{"baseUrl":"https://a/v1","model":"m"}""",
        )
        same(ModelRef("main", "", ""), SettingsFile(dir).value.main())
    }
}
