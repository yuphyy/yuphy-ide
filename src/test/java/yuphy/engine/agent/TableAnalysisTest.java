// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.document.office.TableRequest.Operation.*;
import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.text;
import static yuphy.engine.testing.TestRun.test;

import static java.nio.charset.StandardCharsets.UTF_8;

import yuphy.engine.common.Cancel;
import yuphy.engine.document.office.TableRequest;
import yuphy.engine.llm.*;
import yuphy.engine.llm.MaterialRoute.Mode;
import yuphy.engine.material.SourceRef;
import yuphy.engine.material.TableRead;
import yuphy.engine.testing.Lab;

import java.io.*;
import java.nio.file.*;
import java.util.List;
import java.util.zip.*;

public final class TableAnalysisTest {
    private TableAnalysisTest() {}

    private static final String NS = "http://schemas.openxmlformats.org/";
    private static final String SHEET = NS + "spreadsheetml/2006/main";
    private static final String REL = NS + "officeDocument/2006/relationships";
    private static final String QUESTION = "Explain the selected data";
    private static final String SECRET = "ClosedMarker971";

    private static void entry(ZipOutputStream zip, String part, String value) throws IOException {
        zip.putNextEntry(new ZipEntry("xl/" + part));
        zip.write(value.getBytes(UTF_8));
        zip.closeEntry();
    }

    private static void workbook(Path path, boolean large) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            zip.setLevel(1);
            entry(
                    zip,
                    "workbook.xml",
                    "<workbook xmlns='"
                            + SHEET
                            + "' xmlns:r='"
                            + REL
                            + "'><sheets><sheet name='Июнь' sheetId='1' r:id='s'/><sheet"
                            + " sheetId='2' name='Hide' state='veryHidden'"
                            + " r:id='h'/></sheets></workbook>");
            entry(
                    zip,
                    "_rels/workbook.xml.rels",
                    "<Relationships xmlns='"
                            + NS
                            + "package/2006/relationships'><Relationship Id='s' Type='"
                            + REL
                            + "/worksheet' Target='worksheets/sheet1.xml'/><Relationship Id='h'"
                            + " Type='"
                            + REL
                            + "/worksheet' Target='worksheets/sheet2.xml'/><Relationship Id='t'"
                            + " Type='"
                            + REL
                            + "/sharedStrings' Target='sharedStrings.xml'/><Relationship Id='fmt'"
                            + " Type='"
                            + REL
                            + "/styles' Target='styles.xml'/></Relationships>");
            entry(
                    zip,
                    "worksheets/sheet2.xml",
                    "<worksheet xmlns='"
                            + SHEET
                            + "'><sheetData><row><c t='str'><v>"
                            + SECRET
                            + "</v></c></row></sheetData></worksheet>");
            entry(
                    zip,
                    "sharedStrings.xml",
                    "<sst xmlns='"
                            + SHEET
                            + "'><si><t>"
                            + SECRET
                            + "</t></si><si><r><t>Vol</t></r><r><t>ga</t></r></si></sst>");
            entry(
                    zip,
                    "styles.xml",
                    "<styleSheet xmlns='"
                            + SHEET
                            + "'><numFmts><numFmt numFmtId='164' formatCode='0.00"
                            + " &quot;INR&quot;'/></numFmts><cellXfs><xf numFmtId='0'/><xf"
                            + " numFmtId='14'/><xf numFmtId='164'/></cellXfs></styleSheet>");
            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            var out = new BufferedWriter(new OutputStreamWriter(zip, UTF_8));
            out.write(
                    "<worksheet xmlns='"
                            + SHEET
                            + "'><cols><col min='11' max='11' hidden='1'/></cols><sheetData>");
            if (large) {
                for (int row = 1; row <= 100000; row++) {
                    out.write("<row r='" + row + "'>");
                    for (char col = 'A'; col <= 'J'; col++) {
                        if (row == 99999 && col == 'B') continue;
                        out.write(
                                "<c r='"
                                        + col
                                        + row
                                        + "' t='s'><v>"
                                        + (row < 99981 ? 0 : 1)
                                        + "</v></c>");
                    }
                    out.write("</row>");
                }
            } else {
                out.write(
                        "<row r='1'><c r='B1' t='str'><v>Price RUB</v></c><c r='K1'"
                                + " t='s'><v>0</v></c></row>");
                out.write(
                        "<row r='2'><c r='B2'><v>10.05</v></c><c"
                                + " r='D2'><f>B2+B3</f><v>492</v></c></row>");
                out.write("<row r='4'><c r='B4'><v>-2.05</v></c><c r='D4'><f>NOW()</f></c></row>");
                out.write("<row r='5' hidden='true'><c t='s'><v>0</v></c></row>");
                out.write("<row r='6' s='1' customFormat='1'><c r='B6'><v>42555</v></c></row>");
                out.write(
                        "<row r='7'><c r='B7'><v>0.1</v><v>7</v></c><c r='C7'"
                                + " s='2'><v>80</v></c></row>");
            }
            out.write("</sheetData></worksheet>");
            out.flush();
            zip.closeEntry();
        }
    }

    private static final class Trial implements AutoCloseable {
        final Lab lab = new Lab();
        final Endpoint endpoint;
        final ProviderProfile profile;
        final SourceRef.Owner owner;
        boolean allowed = true;
        Path file;

        Trial(String name) throws Exception {
            file = lab.base.resolve(name);
            lab.limits(131072, 1024, 3);
            var config = lab.host.config;
            endpoint = EndpointFactory.create(config, "", config.model(), config.effort());
            profile = ProviderProfile.describe(config, endpoint);
            owner =
                    new SourceRef.Owner(
                            "project", "chat", "analysis", profile.identity().connection());
        }

        AnalysisSource load(TableRequest request) throws IOException {
            return AnalysisSource.prepareTable(
                    lab.base,
                    file,
                    owner,
                    profile,
                    Mode.AUTO,
                    QUESTION,
                    request,
                    () -> allowed,
                    lab.cancel,
                    null,
                    new EvidencePlan(EvidencePlan.Format.FREE, QUESTION, 1));
        }

        String local(TableRequest request) throws IOException {
            var source =
                    SourceRef.local(
                                    lab.base,
                                    file,
                                    SourceRef.Origin.PROJECT,
                                    owner,
                                    null,
                                    Long.MAX_VALUE)
                            .pin(lab.cancel);
            return TableRead.local(source, request, () -> allowed, lab.cancel);
        }

        OneModel ready(AnalysisSource selected) throws Exception {
            return new OneModel(
                    profile,
                    endpoint,
                    List.of(selected),
                    QUESTION,
                    new OneModel.Options(Mode.AUTO, 3, 1, false, false, false, true, false),
                    () -> allowed,
                    lab.cancel);
        }

        String send(OneModel operation) throws Exception {
            lab.api.then(text("Total 9999.77 RUB"));
            return operation.run(new LlmClient(lab.host.http), endpoint, AnswerListener.SILENT);
        }

        void reject(TableRequest request, String... details) throws IOException {
            try {
                load(request);
                throw new AssertionError("accepted " + request);
            } catch (IOException expected) {
                check(!expected.getMessage().isBlank(), "reason");
                hasNot(expected.getMessage(), SECRET);
                for (String detail : details) has(expected.getMessage(), detail);
            }
            check(lab.api.requests.isEmpty(), "no sends");
        }

        @Override
        public void close() throws IOException {
            lab.close();
        }
    }

    private static TableRequest book(String range) {
        return new TableRequest("Июнь", range, false, READ, "");
    }

    private static TableRequest csv(String range) {
        return new TableRequest("", range, false, READ, "");
    }

    public static void run() {
        test(
                "D4: last twenty rows of a million-cell worksheet keep original addresses and"
                        + " blanks",
                () -> {
                    try (var t = new Trial("Смета 1.xlsx")) {
                        workbook(t.file, true);
                        var selected = t.load(book("A99981:J100000"));
                        same("Июнь!A99981:J100000", selected.address());
                        String data = selected.preview();
                        has(data, "A99981");
                        has(data, "B99999");
                        has(data, "J100000");
                        has(data, "Volga");
                        hasNot(data, SECRET);
                        hasNot(data, "99980");
                        same(199, data.split("Volga", -1).length - 1);
                    }
                });
        test(
                "AC-10: only selected visible cells reach the preview and request",
                () -> {
                    try (var t = new Trial("Two.xlsx")) {
                        workbook(t.file, false);
                        for (String bad :
                                List.of(
                                        "K1",
                                        "A5:B5",
                                        "A0",
                                        "A2:A1",
                                        "XFE1",
                                        "A1:B9999999",
                                        "A1:K4")) t.reject(book(bad));
                        t.reject(new TableRequest("Hide", "A1", false, READ, ""));
                        var selected = t.load(book("B2:B4"));
                        var run = t.ready(selected);
                        t.send(run);
                        String body = t.lab.api.requests.getFirst().toString();
                        has(body, "10.05");
                        has(body, "B3");
                        hasNot(body, SECRET);
                        hasNot(body, "492");
                        hasNot(body, "Price RUB");
                        hasNot(body, "base64");
                    }
                });
        test(
                "SM-09: IDE total persists through a false provider explanation",
                () -> {
                    try (var t = new Trial("Счёт.xlsm")) {
                        workbook(t.file, false);
                        var sum = new TableRequest("Июнь", "B1:B4", true, SUM, "RUB");
                        var local = t.local(sum);
                        has(local, "8.00 RUB");
                        has(local, "B1:B4");
                        same(0, t.lab.api.requests.size());
                        var run = t.ready(t.load(sum));
                        var answer = t.send(run);
                        has(answer, local);
                        has(answer, "9999.77");
                        has(answer, yuphy.engine.common.Lang.t("differ", "отличается"));
                        same(answer, run.checked().text());
                        hasNot(t.lab.api.requests.getFirst().toString(), "10.05");
                    }
                });
        test(
                "Cached formula results stay labelled and are never added or evaluated",
                () -> {
                    try (var t = new Trial("test.xlsx")) {
                        workbook(t.file, false);
                        for (String cell : List.of("B6", "B7", "C7"))
                            t.reject(new TableRequest("Июнь", cell, false, SUM, "RUB"));
                        var data = t.load(book("D2:D4")).preview();
                        has(data, "492");
                        hasNot(data, "B2+B3");
                        hasNot(data, "NOW");
                        has(data, yuphy.engine.common.Lang.t("stale", "устареть"));
                        has(data, yuphy.engine.common.Lang.t("no value", "нет значения"));
                        t.reject(
                                new TableRequest("Июнь", "D2:D4", false, SUM, "RUB"),
                                "D2",
                                yuphy.engine.common.Lang.t("formula", "формул"));
                        t.reject(new TableRequest("Июнь", "B1:B4", true, SUM, "USD"), "B1");
                    }
                });
        test(
                "CSV and TSV use logical records, preserve quotes, redact secrets and reject"
                        + " truncation",
                () -> {
                    for (String ext : List.of("csv", "tsv"))
                        try (var t = new Trial("цены." + ext)) {
                            String sep = ext.equals("csv") ? "," : "\t";
                            Files.writeString(
                                    t.file,
                                    "\ufeff0007"
                                            + sep
                                            + "\"a"
                                            + sep
                                            + "\"\"word\"\"\r\nnext\"\r\n\r\n3"
                                            + sep
                                            + "final\r\n4"
                                            + sep
                                            + SECRET);
                            String value = t.load(csv("A1:B3")).preview();
                            has(value, "0007");
                            has(value, "\"word\"");
                            has(value, "next");
                            has(value, "B2");
                            has(value, "final");
                            hasNot(value, SECRET);
                            Files.writeString(t.file, "\"invalid");
                            t.reject(csv("A1"));
                            Files.write(t.file, new byte[] {(byte) 0xc3});
                            t.reject(csv("A1"));
                            Files.writeString(t.file, "password=Apple2782\n=2+3");
                            String safe = t.load(csv("A1:A2")).preview();
                            hasNot(safe, "Apple2782");
                            hasNot(safe, "2+3");
                        }
                });
        test(
                "Compare exact decimal sums and count omissions independently",
                () -> {
                    try (var t = new Trial("input.csv")) {
                        Files.writeString(
                                t.file,
                                "Plan EUR,Actual EUR\n"
                                        + "9007199254740993.01,0.2\n"
                                        + "-9007199254740993.00,\n"
                                        + "0.105,-0.1");
                        var request = new TableRequest("", "A1:B4", true, COMPARE, "EUR");
                        var total = t.local(request);
                        has(total, "0.115 EUR");
                        has(total, "0.1 EUR");
                        has(total, "0.015 EUR");
                        t.reject(new TableRequest("", "A1:B4", true, SUM, "EUR"));
                        Files.writeString(t.file, "Price USD,Price EUR\n1,2\n3,4\n5,6");
                        t.reject(request);
                    }
                });
        test(
                "Check currencies, duplicate headers and counters separately from the amount",
                () -> {
                    try (var t = new Trial("amounts.csv")) {
                        var sum = new TableRequest("", "A1:A4", true, SUM, "RUB");
                        Files.writeString(t.file, "Price PLN\n12\n\n1");
                        t.reject(sum);
                        Files.writeString(t.file, "Plan,Plan\n12,13");
                        t.reject(new TableRequest("", "A1:B2", true, COMPARE, "RUB"));
                        Files.writeString(t.file, "Total for all items RUB\n12\n\n1");
                        for (String reply :
                                List.of(
                                        "Итог 13 RUB из 2 чисел, 1 пропуск.",
                                        "Total 13.00 ₽, 2 numbers, 1 blank.",
                                        "Try a total of 13 RUB for all items.",
                                        "Итог 10RUB.",
                                        "Total USD 13.",
                                        "USD13.",
                                        "RUB10.",
                                        "B2 and B4 total 13 RUB.",
                                        "Итог 13 USD.",
                                        "Total 2 RUB.")) {
                            var op = t.ready(t.load(sum));
                            t.lab.api.then(text(reply));
                            String output =
                                    op.run(
                                            new LlmClient(t.lab.host.http),
                                            t.endpoint,
                                            AnswerListener.SILENT);
                            same(
                                    !reply.contains("13 RUB") && !reply.contains("13.00 ₽"),
                                    output.contains(
                                            yuphy.engine.common.Lang.t("differ", "отличается")));
                        }
                    }
                });
        test(
                "Long cells continue with their address, over-budget choices fail closed",
                () -> {
                    try (var t = new Trial("costs.csv")) {
                        Files.writeString(t.file, "x".repeat(8191) + "🌊done");
                        String value = t.load(csv("A1")).preview();
                        has(value, "🌊done");
                        hasNot(value, "\ufffd");
                        check(value.split("A1", -1).length >= 4, "coordinate repeated");
                        Files.writeString(t.file, "a".repeat(1048577));
                        t.reject(csv("A1"));
                        t.reject(csv("A1:XFD1000"));
                    }
                });
        test(
                "A new version, denial or cancellation invalidates the prepared range",
                () -> {
                    try (var t = new Trial("input.csv")) {
                        Files.writeString(t.file, "1,2");
                        var stamp = Files.getLastModifiedTime(t.file);
                        var source = t.load(csv("A1"));
                        var run = t.ready(source);
                        Files.writeString(t.file, "3,4");
                        Files.setLastModifiedTime(t.file, stamp);
                        try {
                            t.send(run);
                            throw new AssertionError("changed file sent");
                        } catch (LlmException | Cancel.Cancelled expected) {
                            same(0, t.lab.api.requests.size());
                        }
                        t.allowed = false;
                        t.reject(csv("A1"));
                        t.allowed = true;
                        t.lab.cancel.cancel();
                        try {
                            t.load(csv("A1"));
                            throw new AssertionError("not cancelled");
                        } catch (Cancel.Cancelled expected) {
                            same(0, t.lab.api.requests.size());
                        }
                    }
                });
    }
}
