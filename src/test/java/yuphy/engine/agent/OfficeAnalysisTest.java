// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.text;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.document.Documents;
import yuphy.engine.llm.*;
import yuphy.engine.llm.MaterialRoute.Mode;
import yuphy.engine.material.SourceRef;
import yuphy.engine.testing.Lab;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.imageio.ImageIO;

public final class OfficeAnalysisTest {
    private OfficeAnalysisTest() {}

    private static final String BASE = "http://schemas.openxmlformats.org/";
    private static final String REL = BASE + "officeDocument/2006/relationships";
    private static final String WORD =
            "<w:document xmlns:w='"
                    + BASE
                    + "wordprocessingml/2006/main' xmlns:r='"
                    + REL
                    + "'><w:body>";
    private static final String PPT =
            " xmlns:p='"
                    + BASE
                    + "presentationml/2006/main' xmlns:a='"
                    + BASE
                    + "drawingml/2006/main' xmlns:r='"
                    + REL
                    + "'";
    private static final String END = "</w:body></w:document>";
    private static final String FILE = "Проект 2.docx",
            DECK = "Deck 3.pptx",
            GOAL = "Find «Orchid»";

    private static String paragraph(String value) {
        return "<w:p><w:r><w:t>" + value + "</w:t></w:r></w:p>";
    }

    private static String links(String rows) {
        return "<Relationships xmlns='"
                + BASE
                + "package/2006/relationships'>"
                + rows
                + "</Relationships>";
    }

    private static String link(String id, String kind, String target) {
        return "<Relationship Id='"
                + id
                + "' Type='"
                + REL
                + "/"
                + kind
                + "' Target='"
                + target
                + "'/>";
    }

    private static void save(Path path, Map<String, ?> parts) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            for (var p : parts.entrySet()) {
                zip.putNextEntry(new ZipEntry(p.getKey()));
                zip.write(
                        p.getValue() instanceof byte[] data
                                ? data
                                : p.getValue()
                                        .toString()
                                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }

    public static void sample(Path path) throws IOException {
        save(
                path,
                Map.of(
                        "word/document.xml",
                        WORD + paragraph("unselected") + paragraph("Orchid") + END));
    }

    private static Map<String, Object> deck(int count) throws IOException {
        var parts = new LinkedHashMap<String, Object>();
        var order = new StringBuilder();
        var paths = new StringBuilder();
        String image = "<p:pic><p:blipFill><a:blip r:embed='im'/></p:blipFill></p:pic>";
        for (int n = 1; n <= count; n++) {
            String name = "slide" + (count + 1 - n) + ".xml";
            order.append("<p:sldId id='" + (255 + n) + "' r:id='r" + n + "'/>");
            paths.append(link("r" + n, "slide", "slides/" + name));
            String body =
                    n == 1
                            ? ""
                            : "<p:sp><p:txBody><a:p><a:r><a:t>"
                                    + (n == count - 1 ? "Orchid 73" : "other")
                                    + "</a:t></a:r></a:p></p:txBody></p:sp>";
            parts.put(
                    "ppt/slides/" + name,
                    "<p:sld"
                            + PPT
                            + "><p:cSld><p:spTree>"
                            + body
                            + image
                            + "</p:spTree></p:cSld></p:sld>");
            parts.put(
                    "ppt/slides/_rels/" + name + ".rels",
                    links(
                            link("im", "image", "../media/1.png")
                                    + link(
                                            "notes",
                                            "notesSlide",
                                            "../notesSlides/notesSlide1.xml")));
        }
        parts.put(
                "ppt/presentation.xml",
                "<p:presentation"
                        + PPT
                        + "><p:sldIdLst>"
                        + order
                        + "</p:sldIdLst></p:presentation>");
        parts.put("ppt/_rels/presentation.xml.rels", links(paths.toString()));
        parts.put(
                "ppt/notesSlides/notesSlide1.xml",
                "<a:p xmlns:a='" + BASE + "drawingml/2006/main'><a:t>private notes</a:t></a:p>");
        var bytes = new ByteArrayOutputStream();
        var raster = new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB);
        raster.setRGB(1, 1, 0x123456);
        ImageIO.write(raster, "png", bytes);
        parts.put("ppt/media/1.png", bytes.toByteArray());
        return parts;
    }

    private static final class Trial implements AutoCloseable {
        final Lab lab = new Lab();
        final ProviderProfile profile;
        final SourceRef.Owner owner;
        final Endpoint endpoint;
        boolean allowed = true;

        Trial(boolean vision) throws Exception {
            lab.limits(32000, 1024, 3);
            lab.more("", vision, "", "");
            var cfg = lab.host.config;
            endpoint = EndpointFactory.create(cfg, "", cfg.model(), cfg.effort());
            profile = ProviderProfile.describe(cfg, endpoint);
            owner =
                    new SourceRef.Owner(
                            "project", "chat", "analysis", profile.identity().connection());
        }

        AnalysisSource load(String file, int from, int to, int image) throws IOException {
            return AnalysisSource.prepare(
                    lab.base,
                    lab.base.resolve(file),
                    owner,
                    profile,
                    Mode.AUTO,
                    GOAL,
                    from,
                    to,
                    () -> allowed,
                    lab.cancel,
                    null,
                    new EvidencePlan(
                            image > 0 ? EvidencePlan.Format.FREE : EvidencePlan.Format.AUTO,
                            GOAL,
                            1),
                    image);
        }

        CheckedAnswer ask(AnalysisSource source, String reply) throws Exception {
            var plan =
                    new OneModel(
                            profile,
                            endpoint,
                            List.of(source),
                            GOAL,
                            new OneModel.Options(Mode.AUTO, 3, 1, false, false, false, true, false),
                            () -> allowed,
                            lab.cancel);
            lab.api.then(text(reply));
            plan.run(new LlmClient(lab.host.http), endpoint, AnswerListener.SILENT);
            return plan.checked();
        }

        void refuse(String file, int first, int image) throws Exception {
            try {
                load(file, first, first, image);
                throw new AssertionError(file + " was accepted");
            } catch (IOException expected) {
                check(!expected.getMessage().isBlank(), "explain");
                hasNot(expected.getMessage(), "private");
            }
        }

        public void close() throws IOException {
            lab.close();
        }
    }

    public static void run() {
        test(
                "An English paragraph reference is text, an actual graph requires visual evidence",
                () -> {
                    try (var t = new Trial(false)) {
                        Path path = t.lab.base.resolve(FILE);
                        sample(path);
                        String question = "What does paragraph #2 say?";
                        var file =
                                AnalysisSource.prepare(
                                        t.lab.base,
                                        path,
                                        t.owner,
                                        t.profile,
                                        Mode.ASSISTED,
                                        question,
                                        0,
                                        0,
                                        () -> true,
                                        t.lab.cancel);
                        has(file.preview(), "Orchid");
                        check(!AnalysisIntent.of(question).visual(), "paragraph");
                        check(AnalysisIntent.of("Show the graph in paragraph 2").visual(), "graph");
                        check(AnalysisIntent.of("Check the graphics").visual(), "graphics");
                    }
                });
        test(
                "D2: find the cell after 10000 paragraphs, including split runs and a section"
                        + " break",
                () -> {
                    try (var t = new Trial(false)) {
                        String body =
                                WORD
                                        + paragraph("a".repeat(200)).repeat(9998)
                                        + "<w:p><w:pPr><w:sectPr/></w:pPr></w:p><w:p><w:pPr><w:pStyle"
                                        + " w:val='Heading1'/></w:pPr><w:r><w:t>Final</w:t></w:r></w:p>"
                                        + "<w:tbl><w:tr><w:tc>"
                                        + paragraph("West")
                                        + "</w:tc><w:tc>"
                                        + paragraph("Orc</w:t></w:r><w:r><w:t>hid 99")
                                        + "</w:tc></w:tr></w:tbl>"
                                        + END;
                        save(
                                t.lab.base.resolve(FILE),
                                Map.of(
                                        "word/document.xml",
                                        body,
                                        "word/footnotes.xml",
                                        WORD + paragraph("private notes") + END));
                        var s = t.load(FILE, 0, 0, 0);
                        has(s.preview(), "Orchid 99");
                        var answer = t.ask(s, s.evidence().fragments().getLast().id());
                        has(answer.text(), Lang.t("Section 2", "Раздел 2"));
                        has(answer.text(), "Final");
                        has(
                                answer.text(),
                                Lang.t("table 1, row 1, cell 2", "таблица 1, строка 1, ячейка 2"));
                        hasNot(answer.text(), "p. ");
                        hasNot(t.lab.api.last().toString(), "private");
                        var last = t.load(FILE, 10002, 10002, 0);
                        hasNot(last.preview(), "Final");
                        hasNot(last.preview(), "West");
                        has(last.preview(), "10002");
                        check(last.pages().isEmpty(), "no invented page");
                    }
                });

        test(
                "D3: presentation order, empty slides, repeated images and no speaker notes",
                () -> {
                    try (var t = new Trial(true)) {
                        var parts = deck(150);
                        var file = t.lab.base.resolve(DECK);
                        save(file, parts);
                        var s = t.load(DECK, 0, 0, 0);
                        var answer = t.ask(s, "F01");
                        has(answer.text(), Lang.t("Slide 149", "Слайд 149"));
                        has(answer.text(), "Orchid 73");
                        String request = t.lab.api.last().toString();
                        hasNot(request, "private notes");
                        hasNot(request, "base64");
                        has(request, Lang.t("graphics not checked", "рисунки не проверялись"));
                        var named =
                                AnalysisSource.prepare(
                                        t.lab.base,
                                        file,
                                        t.owner,
                                        t.profile,
                                        Mode.ASSISTED,
                                        "Что на слайде 149?",
                                        0,
                                        0,
                                        () -> true,
                                        t.lab.cancel);
                        has(named.preview(), "Orchid 73");
                        t.refuse(DECK, 1, 0);
                        t.refuse(DECK, 151, 0);
                        parts.put("ppt/slides/slide1.xml", "<damaged>");
                        save(file, parts);
                        has(t.load(DECK, 149, 149, 0).preview(), "Orchid");
                        t.refuse(DECK, 0, 0);
                        parts.remove("ppt/slides/slide1.xml");
                        save(file, parts);
                        t.refuse(DECK, 149, 0);
                    }
                });

        test(
                "one embedded image has an exact grant and a visual interpretation",
                () -> {
                    try (var t = new Trial(true)) {
                        var parts = deck(3);
                        var file = t.lab.base.resolve(DECK);
                        save(file, parts);
                        var s = t.load(DECK, 2, 2, 1);
                        same(s.picture().getRGB(1, 1), 0xff123456);
                        same(s.preview(), "");
                        var checked = t.ask(s, "Blue");
                        same(checked.kind(), CheckedAnswer.Kind.INTERPRETATION);
                        same(checked.links().getFirst().match(), CheckedAnswer.Match.ASSUMPTION);
                        has(checked.links().getFirst().address(), Lang.t("Slide 2", "Слайд 2"));
                        var request = t.lab.api.last().toString();
                        has(request, "data:image/png");
                        hasNot(request, "Orchid 73");
                        t.refuse(DECK, 0, 1);
                        t.refuse(DECK, 2, 2);
                        for (String target :
                                List.of(
                                        "../../../../ppt/media/1.png",
                                        "../media/1.png' TargetMode='External",
                                        "../media/1.png' TargetMode='external",
                                        "../notesSlides/x.png",
                                        "file:///private")) {
                            parts.put(
                                    "ppt/slides/_rels/slide2.xml.rels",
                                    links(link("im", "image", target)));
                            save(file, parts);
                            t.refuse(DECK, 2, 1);
                        }
                    }
                });

        test(
                "Office safety: text model, hidden shapes, malformed XML and unsupported formats",
                () -> {
                    try (var t = new Trial(false)) {
                        var deck = deck(3);
                        String name = "ppt/slides/slide2.xml";
                        deck.put(
                                name,
                                deck.get(name)
                                        .toString()
                                        .replace("<p:sp>", "<p:sp><p:cNvPr hidden='1'/>"));
                        save(t.lab.base.resolve(DECK), deck);
                        t.refuse(DECK, 2, 0);
                        t.refuse(DECK, 2, 1);
                        for (String type : List.of("doc", "ppt", "odt", "odp", "rtf")) {
                            t.lab.write("old." + type, "private");
                            t.refuse("old." + type, 0, 0);
                        }
                        for (var value :
                                List.of(
                                        "private",
                                        WORD + paragraph("x".repeat(65537)) + END,
                                        "<!DOCTYPE z [<!ENTITY xx SYSTEM 'file:///private'>]>"
                                                + WORD
                                                + paragraph("&xx;")
                                                + END,
                                        WORD + "<w:p>".repeat(150) + "</w:p>".repeat(150) + END)) {
                            save(t.lab.base.resolve(FILE), Map.of("word/document.xml", value));
                            t.refuse(FILE, 0, 0);
                        }
                        same(t.lab.api.requests.size(), 0);
                    }
                });

        test(
                "Word: mask before clipping, respect cancellation, stale versions and macro"
                        + " compatibility",
                () -> {
                    try (var t = new Trial(false)) {
                        var path = t.lab.base.resolve("report.docm");
                        String value =
                                WORD
                                        + paragraph("-----BEGIN PRIVATE KEY-----")
                                        + paragraph("private line")
                                        + paragraph("-----END PRIVATE KEY-----")
                                        + paragraph(
                                                "password=</w:t></w:r><w:r><w:t>privateValue123456789")
                                        + paragraph("Orchid")
                                        + END;
                        save(
                                path,
                                Map.of(
                                        "word/document.xml",
                                        value,
                                        "word/vbaProject.bin",
                                        "private macro"));
                        has(Documents.text(path, "report.docm"), "Orchid");
                        var s = t.load("report.docm", 2, 5, 0);
                        hasNot(s.preview(), "private");
                        hasNot(t.load("report.docm", 2, 2, 0).preview(), "private");
                        t.allowed = false;
                        check(!s.valid(t.profile, Mode.AUTO, t.lab.cancel), "grant revoked");
                        t.allowed = true;
                        Files.writeString(path, "altered");
                        check(!s.current(t.lab.cancel), "stale");
                        t.lab.cancel.cancel();
                        try {
                            t.load("report.docm", 0, 0, 0);
                            throw new AssertionError("cancelled");
                        } catch (Cancel.Cancelled expected) {
                            same(t.lab.api.requests.size(), 0);
                        }
                    }
                });
    }
}
