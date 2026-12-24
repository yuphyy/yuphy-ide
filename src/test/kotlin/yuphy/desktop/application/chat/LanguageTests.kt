// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import yuphy.desktop.common.count
import yuphy.desktop.common.text
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes
import yuphy.engine.commit.CommitCheck
import yuphy.engine.common.Lang
import yuphy.engine.llm.Provider

internal fun languageTests(b: Bench) {
    val ws = b.ws

    test("English interface: no Russian in what the core says") {
        val texts =
            ws.commands.all().map { it.hint } +
                ws.selection.efforts().map { it.label() } +
                ws.selection.models().map { it.label } +
                Provider.PRESETS.flatMap { listOf(it.label(), it.modelHint(), it.note()) } +
                CommitCheck.Kind.entries.map { it.text() }
        for (t in texts) yes(t.none { it in 'а'..'я' || it in 'А'..'Я' }, t)
    }

    test("Russian interface") {
        Lang.set("ru")
        same("3 файла", count(3, "file", "files", "файл", "файла", "файлов"))
        same("11 файлов", count(11, "file", "files", "файл", "файла", "файлов"))
        yes(ws.commands.all().first { it.name == "plan" }.hint.startsWith("Изучить"))
        Lang.set("en")
        same("1 file", count(1, "file", "files", "файл", "файла", "файлов"))
    }
}
