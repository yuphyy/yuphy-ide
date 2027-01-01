// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.llm.ResponsesTest.*;
import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonObject;

import yuphy.engine.api.Responses;
import yuphy.engine.common.Json;
import yuphy.engine.llm.*;
import yuphy.engine.llm.MaterialRoute.Mode;
import yuphy.engine.material.SourceRef;
import yuphy.engine.testing.FakeProvider;
import yuphy.engine.testing.Lab;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ResponsesAnalysisTest {
    private ResponsesAnalysisTest() {}

    private static final String QUESTION =
            "Where does the arrow on page 7 lead and what exception on page 90 changes the route?";
    private static final String MODEL = "test-model";
    private static final String CALLS =
            """
            {"id":"rs1","type":"reasoning","summary":[],"encrypted_content":"opaque-marker"},
            {"type":"function_call","name":"Read","id":"fc_a","call_id":"call_A","arguments":"{\\"source\\":\\"S1\\"}"},
            {"type":"function_call","name":"Read","id":"fc_b","call_id":"call_B","arguments":"{\\"source\\":\\"S2\\"}"}
            """
                    .strip()
                    .replace("\n", "");
    private static final String ARGUMENTS =
            """
            {"type":"response.function_call_arguments.done","sequence_number":5,"output_index":1,
            "item_id":"fc_a","name":"Read","arguments":"{\\"source\\":\\"S1\\"}"}
            """
                    .strip()
                    .replace("\n", "");

    static final class Run implements AutoCloseable {
        final Lab lab = new Lab();
        final FakeProvider api = new FakeProvider(0, "/v1/responses");
        final AtomicBoolean allowed = new AtomicBoolean(true);
        final Endpoint endpoint =
                new Endpoint(
                        api.url(),
                        "",
                        "test-model",
                        "high",
                        1024,
                        "",
                        new JsonObject(),
                        "one",
                        128000,
                        true,
                        new Responses(true, MODEL, true));
        final SourceRef.Owner owner = new SourceRef.Owner("project", "chat", "analysis", "one");
        final ProviderProfile profile;

        Run() throws IOException {
            lab.more("", true, "", "");
            var info = ProviderProfile.describe(lab.host.config, endpoint);
            var facts = new HashMap<>(info.features());
            facts.put(ProviderProfile.Feature.TOOLS, facts.get(ProviderProfile.Feature.TEXT));
            profile = new ProviderProfile(info.identity(), 128000, 1024, facts);
        }

        AnalysisSource pdf(Mode mode, String range) throws IOException {
            return AnalysisSource.preparePdf(
                    lab.base,
                    lab.base.resolve("Регламент.pdf"),
                    owner,
                    profile,
                    mode,
                    QUESTION,
                    range,
                    0,
                    allowed::get,
                    lab.cancel,
                    null,
                    new EvidencePlan(EvidencePlan.Format.FREE, QUESTION, 1));
        }

        OneModel plan(Mode mode, int attempts, List<AnalysisSource> sources) throws Exception {
            return new OneModel(
                    profile,
                    endpoint,
                    sources,
                    QUESTION,
                    new OneModel.Options(mode, 2, attempts, true, false, false, true, false),
                    allowed::get,
                    lab.cancel);
        }

        OneModel reads(int attempts) throws Exception {
            var files = new java.util.ArrayList<AnalysisSource>();
            for (String file : List.of("first", "second")) {
                lab.write(file + ".txt", file + " data");
                files.add(
                        AnalysisSource.prepare(
                                lab.base,
                                lab.base.resolve(file + ".txt"),
                                owner,
                                profile,
                                Mode.ASSISTED,
                                "Review this material",
                                0,
                                0,
                                allowed::get,
                                lab.cancel,
                                null,
                                new EvidencePlan(
                                        EvidencePlan.Format.FREE, "Review this material", 2)));
            }
            return plan(Mode.ASSISTED, attempts, files);
        }

        String ask(OneModel model) throws LlmException {
            return model.run(new LlmClient(lab.host.http), endpoint, AnswerListener.SILENT);
        }

        @Override
        public void close() throws Exception {
            api.close();
            lab.close();
        }
    }

    public static void run() {
        test(
                "D6 direct and Auto send one identical PDF, page selection sends only the requested"
                        + " pair",
                () -> {
                    try (var run = new Run()) {
                        var path = run.lab.base.resolve("Регламент.pdf");
                        PdfAnalysisTest.sample(path, 90);
                        String data = Base64.getEncoder().encodeToString(Files.readAllBytes(path));
                        run.api.fallback = (ex, r) -> status(ex, 200, answer());
                        for (var mode : List.of(Mode.NATIVE, Mode.AUTO)) {
                            var source = run.pdf(mode, "");
                            check(
                                    source.originalPdf() && source.preview().isEmpty(),
                                    "private preview");
                            var model = run.plan(mode, 2, List.of(source));
                            same(model.limit(), 1);
                            same(run.ask(model), "answer");
                            same(model.checked().kind(), CheckedAnswer.Kind.INTERPRETATION);
                            same(model.checked().links().size(), 2);
                            check(
                                    model.checked().links().stream()
                                            .allMatch(link ->
                                                    link.match() == CheckedAnswer.Match.ASSUMPTION),
                                    "no verified claim");
                            String request = run.api.last().toString();
                            has(request, "data:application/pdf;base64," + data);
                            same(request.indexOf(data), request.lastIndexOf(data));
                            hasNot(request, "archive duplicates");
                            hasNot(request, "tools");
                            same(model.budget().httpAttempts(), 1);
                            same(model.budget().bytes(), model.cost().bytes());
                        }
                        same(run.api.requests.get(0), run.api.requests.get(1));
                        var hybrid = run.pdf(Mode.AUTO, "7,90");
                        same(hybrid.mode(), Mode.HYBRID);
                        same(run.ask(run.plan(Mode.AUTO, 1, List.of(hybrid))), "answer");
                        String body = run.api.last().toString();
                        has(body, "input_image");
                        has(body, "archive duplicates");
                        hasNot(body, "Neighbor");
                        hasNot(body, "input_file");
                        try {
                            run.pdf(Mode.NATIVE, "7,90");
                            throw new AssertionError("scope widened");
                        } catch (IOException expected) {
                            same(run.api.requests.size(), 3);
                        }
                        var duplicate = run.pdf(Mode.NATIVE, "");
                        try {
                            run.plan(Mode.NATIVE, 1, List.of(duplicate, duplicate));
                            throw new AssertionError("two originals");
                        } catch (LlmException expected) {
                            same(run.api.requests.size(), 3);
                        }
                        var revoked = run.plan(Mode.NATIVE, 1, List.of(run.pdf(Mode.NATIVE, "")));
                        run.allowed.set(false);
                        try {
                            run.ask(revoked);
                            throw new AssertionError("revoked");
                        } catch (LlmException expected) {
                            same(run.api.requests.size(), 3);
                        }
                    }
                });
        test(
                "Responses keeps encrypted reasoning private and reports both Read results once",
                () -> {
                    try (var run = new Run()) {
                        run.api.then(
                                (ex, r) -> {
                                    try (var out = open(ex)) {
                                        event(out, ARGUMENTS);
                                        event(out, ARGUMENTS);
                                        event(
                                                out,
                                                "{\"type\":\"response.completed\",\"response\":"
                                                        + envelope(CALLS)
                                                        + "}");
                                    }
                                },
                                (ex, r) ->
                                        status(
                                                ex,
                                                200,
                                                answer().replace(
                                                                "\"output\":",
                                                                "\"usage\":{\"input_tokens\":40},\"output\":")));
                        var model = run.reads(2);
                        check(model.tools(), "two sends");
                        same(run.ask(model), "answer");
                        same(model.tokens(), 40L);
                        check(model.partialUsage(), "missing usage");
                        same(run.api.requests.size(), 2);
                        var first = run.api.requests.getFirst();
                        hasNot(first.toString(), "first data");
                        var tool = first.getAsJsonArray("tools").get(0).getAsJsonObject();
                        same(Json.text(tool, "name"), "Read");
                        check(!tool.has("function"), "flat schema");
                        var last = run.api.last();
                        check(!last.has("tools") && !last.has("previous_response_id"), "last step");
                        var items = last.getAsJsonArray("input");
                        int pos = items.size() - 5;
                        same(
                                Json.text(items.get(pos).getAsJsonObject(), "encrypted_content"),
                                "opaque-marker");
                        for (int i = 0; i < 2; i++) {
                            var call = items.get(pos + 1 + i).getAsJsonObject();
                            var output = items.get(pos + 3 + i).getAsJsonObject();
                            same(Json.text(call, "call_id"), i == 0 ? "call_A" : "call_B");
                            same(Json.text(call, "call_id"), Json.text(output, "call_id"));
                            same(Json.text(output, "type"), "function_call_output");
                            has(Json.text(output, "output"), i == 0 ? "first data" : "second data");
                        }
                        hasNot(model.checked().toString(), "opaque-marker");
                        run.api.then((ex, r) -> status(ex, 200, answer()));
                        same(run.ask(run.reads(1)), "answer");
                        hasNot(run.api.last().toString(), "opaque-marker");
                        check(!run.api.last().has("tools"), "no reserve");
                    }
                });
        test(
                "Responses rejects stale names, IDs, unknown sources or lost access before Read"
                        + " receipts",
                () -> {
                    try (var run = new Run()) {
                        for (String bad :
                                List.of("name", "unknown", "revoked", "source", "duplicate")) {
                            run.allowed.set(true);
                            int start = run.api.requests.size();
                            run.api.then((ex, r) -> {
                                try (var out = open(ex)) {
                                    event(
                                            out,
                                            bad.equals("name")
                                                    ? ARGUMENTS.replace("Read", "Write")
                                                    : ARGUMENTS);
                                    var calls =
                                            switch (bad) {
                                                case "unknown" -> CALLS.replace("Read", "Write");
                                                case "source" -> CALLS.replace("S2", "S3");
                                                case "duplicate" ->
                                                        CALLS.replace("call_B", "call_A");
                                                default -> CALLS;
                                            };
                                    if (bad.equals("revoked")) run.allowed.set(false);
                                    event(
                                            out,
                                            "{\"type\":\"response.completed\",\"response\":"
                                                    + envelope(calls)
                                                    + "}");
                                }
                            });
                            try {
                                run.ask(run.reads(2));
                                throw new AssertionError(bad);
                            } catch (LlmException expected) {
                                same(run.api.requests.size(), start + 1);
                            }
                        }
                    }
                });
    }
}
