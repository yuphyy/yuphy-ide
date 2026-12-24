// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonObject;

import yuphy.engine.change.FileJournal;
import yuphy.engine.document.FileText;
import yuphy.engine.testing.Lab;

import java.nio.file.Files;
import java.util.Arrays;

/** Documents of Office: the words, the changes, the way back. */
public final class DocumentsTest {
    private DocumentsTest() {}

    public static void run() {
        test(
                "documents: make, read, change, take back",
                () -> {
                    try (Lab l = new Lab()) {
                        Lab.Tools t = l.tools();
                        t.box().context().documents(true);
                        String md =
                                "# Отчёт\n\n"
                                        + "Выручка выросла на **12 %** за год.\n\n"
                                        + "- раз\n"
                                        + "- два\n\n"
                                        + "| Товар | Цена |\n"
                                        + "|---|---|\n"
                                        + "| Ботинки | 5 400 |\n\n"
                                        + "![график](нет.png)\n";
                        ToolResult r =
                                t.run("Write", json("file_path", "docs/отчёт.docx", "content", md));
                        check(!r.error(), r.content());
                        has(r.content(), "нет.png");
                        has(r.detail(), "+Ботинки | 5 400");
                        String text = t.run("Read", json("file_path", "docs/отчёт.docx")).content();
                        has(text, "Выручка выросла на 12 % за год.");
                        has(text, "Ботинки | 5 400");
                        r =
                                t.run(
                                        "Edit",
                                        json(
                                                "file_path",
                                                "docs/отчёт.docx",
                                                "old_string",
                                                "на 12 % за",
                                                "new_string",
                                                "на 15 % за"));
                        check(!r.error(), r.content());
                        has(r.detail(), "+Выручка выросла на 15 % за год.");
                        has(
                                t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "docs/отчёт.docx",
                                                        "old_string",
                                                        "а",
                                                        "new_string",
                                                        "о"))
                                        .content(),
                                "occurs");
                        has(
                                t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "docs/отчёт.docx",
                                                        "old_string",
                                                        "Ботинки | 5 400",
                                                        "new_string",
                                                        "x"))
                                        .content(),
                                "one by one");
                        check(
                                !t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "docs/отчёт.docx",
                                                        "old_string",
                                                        "раз\nдва",
                                                        "new_string",
                                                        "один\n## Итоги\nтри"))
                                        .error(),
                                "several paragraphs");
                        has(t.run("Read", json("file_path", "docs/отчёт.docx")).content(), "Итоги");

                        r =
                                t.run(
                                        "Write",
                                        json(
                                                "file_path",
                                                "склад.xlsx",
                                                "content",
                                                "## Остатки\n"
                                                    + "| Товар | Кол-во | Цена | Сумма | Дата |\n"
                                                    + "|---|---|---|---|---|\n"
                                                    + "| Шарф | 3 | 890.5 | =B2*C2 | 2026-12-01 |\n"
                                                    + "| Стол | 1 | 12 000 | =B3*C3 | 2026-12-02"
                                                    + " |\n"));
                        check(!r.error(), r.content());
                        text = t.run("Read", json("file_path", "склад.xlsx")).content();
                        has(text, "=== Sheet: Остатки ===");
                        has(text, "3\tСтол\t1\t12000\t{=B3*C3}\t2026-12-02");
                        r =
                                t.run(
                                        "Cells",
                                        json(
                                                "file_path",
                                                "склад.xlsx",
                                                "cells",
                                                "{\"B2\": 7, \"G1\": \"2026-12-31\"}",
                                                "rows",
                                                "[[\"Стул\", 2, 100, \"=B4*C4\","
                                                        + " \"2026-12-03\"]]"));
                        check(!r.error(), r.content());
                        text = t.run("Read", json("file_path", "склад.xlsx")).content();
                        has(text, "2\tШарф\t7\t890.5");
                        has(text, "4\tСтул\t2\t100\t{=B4*C4}\t2026-12-03");
                        has(text, "2026-12-31");
                        has(
                                t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "склад.xlsx",
                                                        "old_string",
                                                        "Стул",
                                                        "new_string",
                                                        "x"))
                                        .content(),
                                "Cells");
                        check(
                                t.run(
                                                "Cells",
                                                json(
                                                        "file_path",
                                                        "склад.xlsx",
                                                        "sheet",
                                                        "Нет",
                                                        "cells",
                                                        "{\"B2\": 7}"))
                                        .content()
                                        .contains("Остатки"),
                                "names of the sheets");
                        check(
                                t.run("Cells", json("file_path", "склад.xlsx")).error(),
                                "nothing to change");

                        check(
                                !t.run(
                                                "Write",
                                                json(
                                                        "file_path",
                                                        "показ.pptx",
                                                        "content",
                                                        "# План\n"
                                                                + "На год\n\n"
                                                                + "## Цели\n"
                                                                + "- одна\n"
                                                                + "- две\n\n"
                                                                + "## Сроки\n"
                                                                + "До мая"))
                                        .error(),
                                "slides");
                        text = t.run("Read", json("file_path", "показ.pptx")).content();
                        has(text, "=== Slide 3 ===");
                        check(
                                !t.run(
                                                "Edit",
                                                json(
                                                        "file_path",
                                                        "показ.pptx",
                                                        "old_string",
                                                        "До мая",
                                                        "new_string",
                                                        "До июня"))
                                        .error(),
                                "edit of a slide");
                        has(t.run("Read", json("file_path", "показ.pptx")).content(), "До июня");

                        has(
                                t.run("Write", json("file_path", "старый.doc", "content", "x"))
                                        .content(),
                                ".docx");
                        t.run("Write", json("file_path", "a.pdf", "content", "# Отчёт\n\nЯсно."));
                        has(t.run("Read", json("file_path", "a.pdf")).content(), "Ясно.");
                        check(
                                t.run("Write", json("file_path", "../чужой.docx", "content", "# x"))
                                        .error(),
                                "outside the project");
                        l.write("чужой.docx", "это не документ");
                        has(
                                t.run("Read", json("file_path", "чужой.docx")).content(),
                                "Could not read the document");
                        has(
                                t.run("Write", json("file_path", "чужой.docx", "content", "# x"))
                                        .content(),
                                "already exists");
                    }
                });

        test(
                "documents: the tools are offered only when they are needed, a change can be taken"
                        + " back",
                () -> {
                    try (Lab l = new Lab()) {
                        l.access("edit");
                        l.api.then(text("ok"));
                        l.ask("Почини корзину");
                        hasNot(l.api.last().get("tools").toString(), "\"Cells\"");
                        hasNot(l.api.last().toString(), "Write makes documents");
                        l.api.then(
                                calls(
                                        "Write",
                                        args(
                                                "file_path",
                                                "итоги.docx",
                                                "content",
                                                "# Итоги\n\nВсё хорошо.")),
                                text("Готово"));
                        l.ask("Сделай итоги в Word");
                        has(l.api.last().get("tools").toString(), "\"Cells\"");
                        has(l.api.last().toString(), "Write makes documents");
                        has(l.api.last().get("tools").toString(), "\"Pdf\"");
                        byte[] first = Files.readAllBytes(l.base.resolve("итоги.docx"));
                        l.api.then(
                                calls(
                                        "Edit",
                                        args(
                                                "file_path",
                                                "итоги.docx",
                                                "old_string",
                                                "Всё хорошо",
                                                "new_string",
                                                "Всё отлично")),
                                text("Готово"));
                        l.ask("Поправь");
                        JsonObject f =
                                l.agent
                                        .work()
                                        .changes()
                                        .journal()
                                        .save(l.chat(), l.base)
                                        .get(0)
                                        .getAsJsonObject();
                        same(f.get("added").getAsInt() + "/" + f.get("removed").getAsInt(), "1/1");
                        FileJournal.SavedChange c =
                                FileJournal.find(
                                        l.chat(),
                                        f.get("run").getAsString(),
                                        f.get("n").getAsInt());
                        has(c.beforeText(), "Всё хорошо");
                        has(FileText.read(l.base.resolve("итоги.docx")), "Всё отлично");
                        check(FileJournal.restore(l.chat(), c) == null, "restored");
                        check(
                                Arrays.equals(
                                        first, Files.readAllBytes(l.base.resolve("итоги.docx"))),
                                "the first version is back");
                    }
                });
    }
}
