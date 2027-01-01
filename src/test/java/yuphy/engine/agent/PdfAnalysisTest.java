// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.encryption.*;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.llm.*;
import yuphy.engine.llm.MaterialRoute.*;
import yuphy.engine.llm.MaterialRoute.Mode;
import yuphy.engine.material.*;
import yuphy.engine.testing.Lab;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class PdfAnalysisTest {
    private static final String QUESTION =
            "Where does the dashed arrow on page 7 lead and what exception on page 90 changes the"
                    + " route?";

    private PdfAnalysisTest() {}

    public static void sample(Path path, int pages) throws IOException {
        try (var document = new PDDocument()) {
            for (int i = 1; i <= pages; i++) {
                var page = new PDPage();
                document.addPage(page);
                try (var output = new PDPageContentStream(document, page)) {
                    if (i == (pages == 3 ? 2 : 7)) {
                        var raster = new BufferedImage(160, 80, BufferedImage.TYPE_INT_RGB);
                        var g = raster.createGraphics();
                        g.drawString("A ----> B", 12, 40);
                        g.dispose();
                        output.drawImage(
                                LosslessFactory.createFromImage(document, raster), 80, 300);
                        continue;
                    }
                    String value =
                            switch (i) {
                                case 37 -> EvidenceTest.RULES;
                                case 497 -> "Record MAGNOLIA497";
                                case 90 -> "Exception: archive duplicates.";
                                default -> "Neighbor " + i;
                            };
                    output.beginText();
                    output.setFont(PDType1Font.HELVETICA, 10);
                    output.newLineAtOffset(30, 700);
                    for (var row : value.lines().toList()) {
                        output.showText(row);
                        output.newLineAtOffset(0, -20);
                    }
                    output.endText();
                }
            }
            document.save(path.toFile());
        }
    }

    static final class Trial implements AutoCloseable {
        final Lab lab = new Lab();
        final Path path = lab.base.resolve("File 1.pdf");
        final ProviderProfile profile;
        final Endpoint ep;
        final SourceRef.Owner owner;

        Trial(boolean vision, int pages) throws Exception {
            sample(path, pages);
            lab.limits(4096, 512, 2);
            lab.more("", vision, "", "");
            var config = lab.host.config;
            ep = EndpointFactory.create(config, "", config.model(), config.effort());
            profile = ProviderProfile.describe(config, ep);
            owner =
                    new SourceRef.Owner(
                            "project", "chat", "analysis", profile.identity().connection());
        }

        SourceRef ref() throws IOException {
            return SourceRef.local(lab.base, path, SourceRef.Origin.PROJECT, owner, null, 1 << 22)
                    .pin(lab.cancel);
        }

        Selection grant(SourceRef ref, List<Part> parts) {
            return new Selection(
                    profile.identity(),
                    ref.address(),
                    Set.copyOf(parts),
                    Set.copyOf(parts),
                    false,
                    () -> true);
        }

        AnalysisSource file(String question) throws IOException {
            return AnalysisSource.prepare(
                    lab.base,
                    path,
                    owner,
                    profile,
                    Mode.AUTO,
                    question,
                    0,
                    0,
                    () -> true,
                    lab.cancel);
        }

        OneModel model(String question, AnalysisSource file) throws Exception {
            return new OneModel(
                    profile,
                    ep,
                    List.of(file),
                    question,
                    new OneModel.Options(Mode.AUTO, 2, 0, false, false, false, true, false),
                    () -> true,
                    lab.cancel);
        }

        String ask(OneModel model, String response) throws Exception {
            lab.api.then(text(response));
            return model.run(new LlmClient(lab.host.http), ep, AnswerListener.SILENT);
        }

        public void close() throws IOException {
            lab.close();
        }
    }

    private static final class Pages implements PdfRead.Sink {
        final List<Integer> seen = new ArrayList<>();
        Runnable after = () -> {};

        public boolean text(int n, String block, boolean last, boolean masked) {
            seen.add(n);
            after.run();
            return true;
        }

        public void picture(int n, BufferedImage image) {
            throw new AssertionError("unapproved image");
        }
    }

    public static void run() {
        test(
                "D1: the last pages remain searchable without staging the full text",
                () -> {
                    try (var t = new Trial(false, 500)) {
                        var file =
                                t.file("Найди строку с маркером «MAGNOLIA497» и укажи страницу.");
                        has(file.preview(), "p. 497");
                        has(file.preview(), "MAGNOLIA497");
                        hasNot(file.preview(), "Neighbor 496");
                        check(file.bytes() < 4096, "unexpected full text");
                        same(0, t.lab.api.requests.size());
                    }
                });
        test(
                "AC-01: PDF quote uses only three excerpts on page 37 and one text request",
                () -> {
                    try (var t = new Trial(false, 90)) {
                        var file = t.file(EvidenceTest.QUESTION);
                        var response = t.ask(t.model(EvidenceTest.QUESTION, file), "F02");
                        has(response, "Reply in five days.");
                        has(response, Lang.t("p. 37", "стр. 37"));
                        var body = t.lab.api.last().toString();
                        for (String needle : List.of("F01", "F02", "F03", "p. 37", "NONE"))
                            has(body, needle);
                        for (String needle :
                                List.of(
                                        "F04",
                                        "image_url",
                                        "Neighbor",
                                        "archive duplicates",
                                        "\"tools\"")) hasNot(body, needle);
                        same(1, t.lab.api.requests.size());
                    }
                });
        test(
                "PDF pages: do not reinterpret text as pixels or pixels as text",
                () -> {
                    try (var t = new Trial(true, 3)) {
                        var ref = t.ref();
                        for (String label : List.of("image", "text")) {
                            var parts =
                                    List.of(
                                            new Part(
                                                    ref.address(),
                                                    Location.PAGE,
                                                    label,
                                                    1,
                                                    1,
                                                    false));
                            var pages = new Pages();
                            try {
                                PdfRead.visit(
                                        ref,
                                        t.grant(ref, parts),
                                        parts,
                                        label.equals("image") ? 0 : 1,
                                        t.lab.cancel,
                                        pages);
                                throw new AssertionError("wrong representation");
                            } catch (IOException expected) {
                                same(List.of(), pages.seen);
                            }
                        }
                    }
                });
        test(
                "PDF pages: freeze grants before the first callback and stop after cancellation",
                () -> {
                    try (var t = new Trial(false, 3)) {
                        var ref = t.ref();
                        var parts =
                                new ArrayList<>(
                                        List.of(
                                                new Part(
                                                        ref.address(),
                                                        Location.PAGE,
                                                        "text",
                                                        1,
                                                        1,
                                                        false),
                                                new Part(
                                                        ref.address(),
                                                        Location.PAGE,
                                                        "text",
                                                        3,
                                                        3,
                                                        false)));
                        var grant = t.grant(ref, parts);
                        var pages = new Pages();
                        pages.after =
                                () ->
                                        parts.set(
                                                1,
                                                new Part(
                                                        ref.address(),
                                                        Location.PAGE,
                                                        "text",
                                                        2,
                                                        2,
                                                        false));
                        PdfRead.visit(ref, grant, parts, 0, t.lab.cancel, pages);
                        same(List.of(1, 3), pages.seen);
                        var stop = new Pages();
                        stop.after = t.lab.cancel::cancel;
                        try {
                            PdfRead.visit(ref, t.grant(ref, parts), parts, 0, t.lab.cancel, stop);
                            throw new AssertionError("cancel not propagated");
                        } catch (Cancel.Cancelled expected) {
                            same(List.of(1), stop.seen);
                        }
                    }
                });
        test(
                "SM-13: direct PDF reader checks the container, password and copying rights before"
                        + " byte one",
                () -> {
                    for (var protection : List.of("open", "locked", "restricted")) {
                        try (var t = new Trial(true, 3)) {
                            if (!protection.equals("open")) {
                                try (var doc = PDDocument.load(Files.readAllBytes(t.path))) {
                                    var permission = new AccessPermission();
                                    permission.setCanExtractContent(
                                            !protection.equals("restricted"));
                                    doc.protect(
                                            new StandardProtectionPolicy(
                                                    "test-owner",
                                                    protection.equals("locked")
                                                            ? "test-reader"
                                                            : "",
                                                    permission));
                                    doc.save(t.path.toFile());
                                }
                            }
                            var ref = t.ref();
                            var part = new Part(ref.address(), Location.ORIGINAL, "", 0, 0, false);
                            var input = ProviderProfile.Feature.PDF_GRAPHICS;
                            var piece =
                                    new Piece(
                                            part,
                                            input,
                                            input,
                                            "pdf",
                                            Coverage.COMPLETE,
                                            ref.size(),
                                            1024);
                            for (boolean all : List.of(true, false)) {
                                var reader =
                                        ReadRequest.direct(
                                                ref,
                                                t.owner,
                                                t.profile.identity(),
                                                t.grant(ref, List.of(part)),
                                                all);
                                boolean allowed = all && protection.equals("open");
                                try (var stream = reader.open(piece, t.lab.cancel)) {
                                    check(allowed, "protected original released");
                                    check(
                                            java.util.Arrays.equals(
                                                    Files.readAllBytes(t.path),
                                                    stream.readAllBytes()),
                                            "bytes differ");
                                } catch (IOException denied) {
                                    if (allowed) throw denied;
                                }
                            }
                        }
                    }
                });
        test(
                "PDF raster cannot restore a secret redacted in the text layer",
                () -> {
                    try (var t = new Trial(true, 3)) {
                        try (var doc = PDDocument.load(Files.readAllBytes(t.path))) {
                            try (var out =
                                    new PDPageContentStream(
                                            doc,
                                            doc.getPage(1),
                                            PDPageContentStream.AppendMode.APPEND,
                                            true,
                                            true)) {
                                out.beginText();
                                out.setFont(PDType1Font.HELVETICA, 12);
                                out.newLineAtOffset(25, 500);
                                out.showText("api_key = DEMO-ONLY-000000");
                                out.endText();
                            }
                            doc.save(t.path.toFile());
                        }
                        try {
                            t.file("Explain the diagram on page 2.");
                            throw new AssertionError("unsafe image");
                        } catch (IOException denied) {
                            has(denied.getMessage(), "2");
                            hasNot(denied.getMessage(), "DEMO");
                        }
                        same(0, t.lab.api.requests.size());
                    }
                });
        test(
                "D6: plural page references keep the exception and respect explicit grants",
                () -> {
                    try (var t = new Trial(true, 90)) {
                        for (String q :
                                List.of(
                                        "Compare the diagram and exception on pages 7 and 90.",
                                        "Объясни схему и исключение на страницах 7 и 90.")) {
                            var file = t.file(q);
                            same(7, file.visualPage());
                            same(List.of(90), file.pages());
                            try {
                                AnalysisSource.prepare(
                                        t.lab.base,
                                        t.path,
                                        t.owner,
                                        t.profile,
                                        Mode.AUTO,
                                        q,
                                        7,
                                        7,
                                        () -> true,
                                        t.lab.cancel);
                                throw new AssertionError("missing page 90");
                            } catch (IOException expected) {
                                has(expected.getMessage(), "PDF");
                            }
                        }
                    }
                });
        test(
                "D5: a scan between two text pages is one visible gap",
                () -> {
                    try (var t = new Trial(false, 3)) {
                        var file = t.file("What does this document say?");
                        check(file.partial(), "missing scan");
                        has(file.reason(), "2");
                        has(file.preview(), "Neighbor 1");
                        has(file.preview(), "Neighbor 3");
                    }
                });
        test(
                "AC-08: Vision gets a single raster and only the specified exception",
                () -> {
                    try (var t = new Trial(true, 90)) {
                        var file = t.file(QUESTION);
                        same(Mode.HYBRID, file.mode());
                        check(file.image(), "no diagram");
                        try {
                            t.model("Another question", file);
                            throw new AssertionError("changed question");
                        } catch (LlmException expected) {
                            same(0, t.lab.api.requests.size());
                        }
                        var model = t.model(QUESTION, file);
                        same(
                                "A leads to B. Archive duplicates.",
                                t.ask(model, "A leads to B. Archive duplicates."));
                        String answer = model.checked().text();
                        has(answer, Lang.t("Model interpretation", "Интерпретация модели"));
                        has(answer, Lang.t("p. 7", "стр. 7"));
                        has(answer, Lang.t("p. 90", "стр. 90"));
                        same(2, model.checked().links().size());
                        try {
                            t.model(QUESTION, file);
                            throw new AssertionError("reused PDF");
                        } catch (LlmException expected) {
                            same(1, t.lab.api.requests.size());
                        }
                        String body = t.lab.api.last().toString();
                        has(body, "archive duplicates");
                        hasNot(body, "Neighbor");
                        hasNot(body, "F02");
                        same(2, body.split("data:image/png;base64,").length);
                        same(1, t.lab.api.requests.size());
                    }
                });
        test(
                "SM-14: captions cannot answer a diagram question",
                () -> {
                    try (var t = new Trial(false, 90)) {
                        for (var q :
                                List.of("Which way does the arrow on page 7 point?", QUESTION)) {
                            try {
                                t.file(q);
                                throw new AssertionError("missing diagram silently accepted");
                            } catch (IOException refused) {
                                has(refused.getMessage(), "Vision");
                            }
                        }
                        same(0, t.lab.api.requests.size());
                    }
                });
    }
}
