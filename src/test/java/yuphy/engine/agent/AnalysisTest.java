// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Json;
import yuphy.engine.llm.*;
import yuphy.engine.llm.MaterialRoute.Mode;
import yuphy.engine.llm.ProviderProfile.*;
import yuphy.engine.material.SourceRef;
import yuphy.engine.testing.Lab;

import java.io.IOException;
import java.nio.file.Files;
import java.util.EnumMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AnalysisTest {
    private AnalysisTest() {}

    private static final class Preview implements AutoCloseable {
        final Lab lab = new Lab();
        final Endpoint endpoint;
        final ProviderProfile profile;
        final SourceRef.Owner owner;
        final AtomicBoolean allowed = new AtomicBoolean(true);
        final Mode mode;

        Preview(Mode mode) throws Exception {
            this.mode = mode;
            lab.limits(128000, 2048, 5);
            lab.more("high", true, "", "");
            var cfg = lab.host.config;
            endpoint = EndpointFactory.create(cfg, "", cfg.model(), cfg.effort());
            var base = ProviderProfile.describe(cfg, endpoint);
            var features = new EnumMap<>(base.features());
            features.put(
                    Feature.TOOLS, new Evidence(Support.YES, Support.YES, Source.SETTINGS, "1"));
            profile =
                    new ProviderProfile(
                            base.identity(), base.contextTokens(), base.outputTokens(), features);
            owner =
                    new SourceRef.Owner(
                            "project", "chat", "analysis", base.identity().connection());
        }

        AnalysisSource source(String file, String question, int first, int last)
                throws IOException {
            return AnalysisSource.prepare(
                    lab.base,
                    lab.base.resolve(file),
                    owner,
                    profile,
                    mode,
                    question,
                    first,
                    last,
                    allowed::get,
                    lab.cancel);
        }

        OneModel plan(
                int attempts, boolean tools, boolean once, boolean json, AnalysisSource... files)
                throws Exception {
            return new OneModel(
                    profile,
                    endpoint,
                    List.of(files),
                    "Question",
                    new OneModel.Options(mode, 5, attempts, tools, true, once, true, json),
                    allowed::get,
                    lab.cancel);
        }

        OneModel pair(int attempts) throws Exception {
            lab.write("left.txt", "first excerpt");
            lab.write("right.txt", "second excerpt");
            return plan(
                    attempts,
                    true,
                    false,
                    false,
                    source("left.txt", "Question", 0, 0),
                    source("right.txt", "Question", 0, 0));
        }

        String ask(OneModel plan) throws Exception {
            return plan.run(new LlmClient(lab.host.http), endpoint, AnswerListener.SILENT);
        }

        void refused(OneModel plan) throws Exception {
            try {
                ask(plan);
                throw new AssertionError("request succeeded");
            } catch (LlmException expected) {
                check(!expected.getMessage().isBlank(), "reason");
            }
        }

        @Override
        public void close() throws IOException {
            lab.close();
        }
    }

    public static void run() {
        test(
                "SM-06: a repeated Read without progress cannot trigger a third request",
                () -> {
                    try (var p = new Preview(Mode.AUTO)) {
                        var plan = p.pair(3);
                        p.lab.api.then(
                                calls("Read", args("source", "S1")),
                                calls("Read", args("source", "S1")),
                                text("unexpected"));
                        p.refused(plan);
                        same(p.lab.api.requests.size(), 2);
                        has(p.lab.api.last().toString(), "first excerpt");
                        hasNot(p.lab.api.last().toString(), "second excerpt");
                    }
                });
        test(
                "analysis: only PDF text is evidence, never a synthetic page marker",
                () -> {
                    check(
                            !AnalysisIntent.hasEvidence(
                                    "=== Page 7 ===\n\n"
                                        + "(There is almost no text in this PDF: its 1 page(s) are"
                                        + " probably scanned pictures, and the program cannot"
                                        + " recognize them.)"),
                            "scan");
                    check(AnalysisIntent.hasEvidence("=== Page 7 ===\nexception D6"), "text layer");
                });
        test(
                "analysis: cancelling during output cannot publish or retry a partial stream",
                () -> {
                    try (var p = new Preview(Mode.AUTO)) {
                        var plan = p.pair(3);
                        p.lab.api.then(text("partial response"), text("unexpected"));
                        try {
                            plan.run(
                                    new LlmClient(p.lab.host.http),
                                    p.endpoint,
                                    new AnswerListener() {
                                        @Override
                                        public void text(String delta) {
                                            p.lab.cancel.cancel();
                                        }
                                    });
                            throw new AssertionError("published after cancellation");
                        } catch (Cancel.Cancelled expected) {
                            same(plan.budget().httpAttempts(), 1);
                            same(p.lab.api.requests.size(), 1);
                        }
                    }
                });
        test(
                "analysis: a one-time grant preloads both sources even if reads are supported",
                () -> {
                    try (var p = new Preview(Mode.AUTO)) {
                        var plan = p.pair(1);
                        p.lab.api.then(text("ok"));
                        p.ask(plan);
                        String body = p.lab.api.last().toString();
                        has(body, "first excerpt");
                        has(body, "second excerpt");
                        hasNot(body, "\"tools\"");
                        same(plan.budget().remaining(), 0);
                    }
                });

        test(
                "AC-02 SM-05 ACE-06: reserve history, tool receipts and diagnostics without"
                        + " dispatch",
                () -> {
                    var room = new AnalysisWindow(4096, 640, 512, 512, 384, 0);
                    same(room.available(), 2048);
                    var tools = new AnalysisWindow(4096, 640, 512, 512, 384, 256);
                    same(tools.available(), 1792);
                    var files =
                            List.of(
                                    new AnalysisWindow.Fragment("one", 1000, 65000, true),
                                    new AnalysisWindow.Fragment("two", 640, 10000, false));
                    check(tools.fits(files, 75000, 100, 52), "both files");
                    check(
                            !tools.fits(files, 75000, 101, 52)
                                    && !tools.fits(files, 74999, 100, 52),
                            "independent limits");
                    same(new AnalysisWindow(4096, 4096, 1, 1, 1, 1).available(), 0);
                });
        test(
                "AC-09: long native source and assisted code retain the exception after 64 KiB",
                () -> {
                    for (var mode : List.of(Mode.NATIVE, Mode.ASSISTED, Mode.HYBRID)) {
                        try (var p = new Preview(mode)) {
                            String name = mode == Mode.ASSISTED ? "Example.kt" : "report.txt";
                            p.lab.write(name, "rule\n".repeat(16000) + "exception D6");
                            var source = p.source(name, "exceptions", 0, 0);
                            var plan = p.plan(0, false, false, false, source);
                            check(plan.cost().bytes() > 65536, "large window");
                            same(plan.limit(), mode == Mode.ASSISTED ? 1 : 5);
                            p.lab.api.then(text("D6"));
                            same(p.ask(plan), "D6");
                            String sent = p.lab.api.last().toString();
                            has(sent, "exception D6");
                            hasNot(sent, "\"tools\"");
                            has(sent, "reasoning_effort");
                            same(plan.budget().bytes(), plan.cost().bytes());
                            same(plan.tokens(), 1234L);
                        }
                    }
                });
        test(
                "SM-18: explicit range stays local in Native and Auto selects a supported route",
                () -> {
                    try (var p = new Preview(Mode.NATIVE)) {
                        p.lab.write("report.txt", "one\ntwo\nthree\n");
                        try {
                            p.source("report.txt", "Question", 2, 2);
                            throw new AssertionError("range expanded");
                        } catch (IOException expected) {
                            same(p.lab.api.requests.size(), 0);
                        }
                    }
                    try (var p = new Preview(Mode.AUTO)) {
                        p.lab.write("report.txt", "one\ntwo\nthree\n");
                        same(p.source("report.txt", "where is it?", 0, 0).mode(), Mode.ASSISTED);
                        same(p.source("report.txt", "explain", 0, 0).mode(), Mode.NATIVE);
                        var part = p.source("report.txt", "compare", 2, 2);
                        same(part.mode(), Mode.HYBRID);
                        same(part.preview().strip(), "two");
                    }
                });
        test(
                "AC-06: redact before a split and include the second block when it fits",
                () -> {
                    try (var p = new Preview(Mode.ASSISTED)) {
                        p.lab.write(
                                "source.txt",
                                "x\n".repeat(16380)
                                        + "api_key=sk-abcdefghijklmnopqrstuvwxyz12345678\n"
                                        + "after\n".repeat(1700)
                                        + "D6");
                        var part = p.source("source.txt", "exception", 0, 0);
                        has(part.preview(), "D6");
                        hasNot(part.preview(), "abcdefghijkl");
                        same(p.lab.api.requests.size(), 0);
                    }
                });
        test(
                "SM-16: both read receipts in the second and final request",
                () -> {
                    try (var p = new Preview(Mode.AUTO)) {
                        var plan = p.pair(2);
                        p.lab.api.then(
                                calls("Read", args("source", "S1"), "Read", args("source", "S2")),
                                text("done"));
                        same(p.ask(plan), "done");
                        same(plan.steps(), 2);
                        same(plan.budget().remaining(), 0);
                        has(p.lab.api.requests.getFirst().toString(), "\"tools\"");
                        String last = p.lab.api.last().toString();
                        hasNot(last, "\"tools\"");
                        has(last, "first excerpt");
                        has(last, "second excerpt");
                        same(last.split("tool_call_id").length, 3);
                        check(plan.acknowledged(0) && plan.acknowledged(1), "both confirmed");
                    }
                });
        test(
                "SM-16: ignore complete event replays, reject changed arguments and out-of-scope"
                        + " calls",
                () -> {
                    for (String second : List.of("S1", "S2", "../outside")) {
                        try (var p = new Preview(Mode.AUTO)) {
                            var plan = p.pair(2);
                            var call =
                                    Json.parse(
                                            """
                                            {"id":"r","index":0,"function":{"name":"Read","arguments":{"source":"S1"}}}
                                            """);
                            String repeated = call.toString().replace("S1", second);
                            p.lab.api.then(
                                    chunks(
                                            "{\"delta\":{\"tool_calls\":["
                                                    + call
                                                    + ","
                                                    + repeated
                                                    + "]}}",
                                            "{\"delta\":{},\"finish_reason\":\"tool_calls\"}"),
                                    text("done"));
                            if (second.equals("S1")) {
                                same(p.ask(plan), "done");
                                same(p.lab.api.last().toString().split("tool_call_id").length, 2);
                            } else {
                                p.refused(plan);
                                same(p.lab.api.requests.size(), 1);
                            }
                        }
                    }
                });
        test(
                "ACE-44: only unambiguous pre-execution refusal allows the approved Auto fallback",
                () -> {
                    for (var mode : List.of(Mode.AUTO, Mode.NATIVE))
                        for (boolean partial : List.of(false, true)) {
                            try (var p = new Preview(mode)) {
                                var plan = p.pair(2);
                                p.lab.api.then(
                                        (ex, r) ->
                                                status(
                                                        ex,
                                                        400,
                                                        "{"
                                                                + (partial ? "\"choices\":[]," : "")
                                                                + "\"error\":{\"param\":\"tools\",\"code\":\"unsupported_parameter\"}}"),
                                        text("ok"));
                                if (mode == Mode.AUTO && !partial) {
                                    same(p.ask(plan), "ok");
                                    check(plan.adapted(), "reported");
                                    hasNot(p.lab.api.last().toString(), "\"tools\"");
                                    same(plan.budget().remaining(), 0);
                                } else {
                                    p.refused(plan);
                                    same(plan.budget().remaining(), 1);
                                }
                            }
                        }
                });
        test(
                "SM-21: stop after 429, broken stream or cancellation, even with a spare send",
                () -> {
                    for (int i = 0; i < 3; i++) {
                        try (var p = new Preview(Mode.AUTO)) {
                            var plan = p.pair(2);
                            p.lab.api.then(
                                    i == 0
                                            ? error(429, "slow down")
                                            : (ex, r) ->
                                                    event(
                                                            open(ex),
                                                            "{\"choices\":[{\"delta\":{\"content\":\"part\"}}]}"),
                                    text("bad"));
                            if (i == 2) p.lab.cancel.cancel();
                            try {
                                p.refused(plan);
                            } catch (Cancel.Cancelled stopped) {
                                same(i, 2);
                            }
                            same(p.lab.api.requests.size(), i == 2 ? 0 : 1);
                            same(plan.budget().httpAttempts(), p.lab.api.requests.size());
                        }
                    }
                });
        test(
                "SM-07: revoke selection, replace source or endpoint before the first send",
                () -> {
                    for (int i = 0; i < 3; i++) {
                        try (var p = new Preview(Mode.AUTO)) {
                            var plan = p.pair(2);
                            if (i == 0) p.allowed.set(false);
                            if (i == 1) p.lab.write("right.txt", "different");
                            try {
                                plan.run(
                                        new LlmClient(p.lab.host.http),
                                        i == 2 ? p.endpoint.withEffort("low") : p.endpoint,
                                        AnswerListener.SILENT);
                                throw new AssertionError("stale");
                            } catch (LlmException expected) {
                                same(plan.budget().httpAttempts(), 0);
                            }
                        }
                    }
                });
        test(
                "analysis: single grant disables tools and corrections, a separate plan permits"
                        + " just one correction",
                () -> {
                    for (boolean once : List.of(true, false)) {
                        try (var p = new Preview(Mode.AUTO)) {
                            p.lab.write("file.txt", "text");
                            var plan =
                                    p.plan(
                                            3,
                                            false,
                                            once,
                                            true,
                                            p.source("file.txt", "question", 0, 0));
                            p.lab.api.then(text("broken"), text("{}"));
                            if (once) p.refused(plan);
                            else same(p.ask(plan), "{}");
                            p.refused(plan);
                            same(plan.budget().httpAttempts(), once ? 1 : 2);
                            same(plan.corrected(), !once);
                        }
                    }
                });
        test(
                "analysis: Vision without Tools carries the selected image, damaged PNG is refused",
                () -> {
                    try (var p = new Preview(Mode.AUTO)) {
                        var file = p.lab.base.resolve("image.png");
                        javax.imageio.ImageIO.write(
                                new java.awt.image.BufferedImage(2, 2, 1), "png", file.toFile());
                        var image = p.source("image.png", "diagram", 0, 0);
                        var plan = p.plan(1, true, false, false, image);
                        p.lab.api.then(text("ok"));
                        same(p.ask(plan), "ok");
                        has(p.lab.api.last().toString(), "data:image/png;base64,");
                        hasNot(p.lab.api.last().toString(), "\"tools\"");
                        Files.write(file, java.util.Arrays.copyOf(Files.readAllBytes(file), 48));
                        try {
                            p.source("image.png", "diagram", 0, 0);
                            throw new AssertionError("invalid PNG");
                        } catch (IOException expected) {
                            same(p.lab.api.requests.size(), 1);
                        }
                    }
                });
    }
}
