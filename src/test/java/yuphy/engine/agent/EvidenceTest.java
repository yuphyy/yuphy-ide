// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.llm.*;
import yuphy.engine.llm.MaterialRoute.Mode;
import yuphy.engine.material.SourceRef;
import yuphy.engine.testing.Lab;

import java.util.List;

public final class EvidenceTest {
    static final String QUESTION = "What is the deadline for a reply under section 4.2?";
    static final String RULES =
            "4.1. Register within one day.\n4.2. Reply in five days.\n4.3. Store for three years.";

    private EvidenceTest() {}

    public static void run() {
        test(
                "SM-01: only scoped evidence reaches the model and the local file supplies the"
                        + " quote",
                () -> {
                    try (var lab = new Lab()) {
                        lab.limits(4096, 512, 2);
                        lab.write("rules.txt", "not cited\n" + RULES + "\nuncited marker");
                        var cfg = lab.host.config;
                        var ep = EndpointFactory.create(cfg, "", cfg.model(), cfg.effort());
                        var profile = ProviderProfile.describe(cfg, ep);
                        var owner =
                                new SourceRef.Owner(
                                        "project",
                                        "chat",
                                        "analysis",
                                        profile.identity().connection());
                        var file =
                                AnalysisSource.prepare(
                                        lab.base,
                                        lab.base.resolve("rules.txt"),
                                        owner,
                                        profile,
                                        Mode.AUTO,
                                        QUESTION,
                                        0,
                                        0,
                                        () -> true,
                                        lab.cancel);
                        var plan =
                                new OneModel(
                                        profile,
                                        ep,
                                        List.of(file),
                                        QUESTION,
                                        new OneModel.Options(
                                                Mode.AUTO, 2, 0, false, false, false, true, false),
                                        () -> true,
                                        lab.cancel);
                        lab.api.then(text(" F02 "));
                        var result =
                                plan.run(new LlmClient(lab.host.http), ep, AnswerListener.SILENT);
                        has(result, "Reply in five days.");
                        has(result, "4.2");
                        hasNot(result, "Register within");
                        same(1, lab.api.requests.size());
                        var body = lab.api.last().toString();
                        for (String s : List.of("F01", "F02", "F03", "NONE")) has(body, s);
                        hasNot(body, "uncited marker");
                        hasNot(body, "\"tools\"");
                    }
                });
        test(
                "SM-02 and SM-11: an existing ID is not proof of the requested topic",
                () -> {
                    try (var e = new Trial()) {
                        var correct = e.plan(QUESTION, false, EvidencePlan.Format.AUTO, RULES);
                        var answer = e.ask(correct, "F01");
                        has(answer, "Register within one day");
                        same(CheckedAnswer.Kind.SELECTED, correct.checked().kind());
                        var missing = e.plan(QUESTION, false, EvidencePlan.Format.EXACT, RULES);
                        e.ask(missing, "NONE");
                        same(CheckedAnswer.Kind.NONE, missing.checked().kind());
                        same(0, missing.checked().links().size());
                        var wrong =
                                e.plan(
                                        QUESTION,
                                        false,
                                        EvidencePlan.Format.AUTO,
                                        RULES.replace("Reply", "Register"));
                        e.ask(wrong, "F02");
                        same(CheckedAnswer.Kind.SELECTED, wrong.checked().kind());
                        for (String bad :
                                List.of(
                                        "F99",
                                        "10 days",
                                        "F02 extra",
                                        "F01 F02",
                                        "",
                                        "<think>private</think>F02",
                                        "[F02]",
                                        "f02",
                                        "NONE!")) {
                            var plan = e.plan(QUESTION, false, EvidencePlan.Format.AUTO, RULES);
                            e.invalid(plan, text(bad));
                        }
                        e.invalid(
                                e.plan(QUESTION, false, EvidencePlan.Format.EXACT, RULES),
                                calls("Write", args("file", "outside")));
                        e.invalid(
                                e.plan(QUESTION, false, EvidencePlan.Format.AUTO, RULES),
                                chunks("{\"delta\":{\"content\":\"F02\"}}"));
                    }
                });
        test(
                "structured lookup: only the two approved JSON shapes, no retries or partial text",
                () -> {
                    try (var e = new Trial()) {
                        String ok = "{\"status\":\"found\",\"sourceId\":\"F02\"}";
                        String none = "{\"status\":\"not_found\",\"sourceId\":null}";
                        for (var valid : List.of(ok, none)) {
                            var p = e.plan(QUESTION, true, EvidencePlan.Format.AUTO, RULES);
                            e.ask(p, valid);
                            same(
                                    valid.equals(ok)
                                            ? CheckedAnswer.Kind.EXACT
                                            : CheckedAnswer.Kind.NONE,
                                    p.checked().kind());
                        }
                        for (String bad :
                                List.of(
                                        "F02",
                                        "{}",
                                        ok + " junk",
                                        ok.replace("F02", "F99"),
                                        ok.replace("F02", "NONE"),
                                        ok.replace("found", "not_found"),
                                        none.replace("not_found", "found"),
                                        ok.substring(0, ok.length() - 1),
                                        ok.replace("{", "{\"extra\":true,"),
                                        ok.replace("{", "{\"status\":\"found\","),
                                        ok.repeat(3),
                                        "x".repeat(9000))) {
                            e.invalid(
                                    e.plan(QUESTION, true, EvidencePlan.Format.AUTO, RULES),
                                    text(bad));
                        }
                    }
                });
        test(
                "cited summaries retain competing rules, reject invented dates and isolate part"
                        + " IDs",
                () -> {
                    try (var e = new Trial()) {
                        var p =
                                e.plan(
                                        QUESTION,
                                        false,
                                        EvidencePlan.Format.SUMMARY,
                                        RULES,
                                        RULES.replace("five", "ten"));
                        String s =
                                e.ask(
                                        p,
                                        "[F02] 4.2. Reply in five days.\n"
                                                + "[F03] invented 100 days\n"
                                                + "unchecked");
                        has(s, "five days");
                        has(s, "ten days");
                        hasNot(s, "unchecked");
                        hasNot(s, "100 days");
                        var link = p.checked().links().getFirst();
                        check(
                                link.supports(link.part(), link.source(), link.version()),
                                "bound reference");
                        var next = e.plan(QUESTION, false, EvidencePlan.Format.SUMMARY, RULES);
                        e.ask(next, "[F02] 4.2. Reply in five days.");
                        check(
                                !link.supports(
                                        next.checked().links().getFirst().part(),
                                        link.source(),
                                        link.version()),
                                "cannot reuse ID");
                        check(!link.supports(link.part(), "other", link.version()), "another file");
                        check(
                                !link.supports(link.part(), link.source(), "other"),
                                "another revision");
                        e.invalid(
                                e.plan(QUESTION, false, EvidencePlan.Format.SUMMARY, RULES),
                                text("[F02] 4.2. Reply in nine days."));
                    }
                });
        test(
                "evidence: selection is applied first and late matches include the relevant"
                        + " exception",
                () -> {
                    try (var e = new Trial()) {
                        var p =
                                e.plan(
                                        QUESTION,
                                        false,
                                        EvidencePlan.Format.AUTO,
                                        "other\n".repeat(12000)
                                                + RULES
                                                + "\nExcept for section 4.2 in June.");
                        has(e.ask(p, "F02"), "Except for section 4.2");
                        hasNot(e.lab.api.last().toString(), "other");
                        e.lab.write("sample.txt", "private beginning\n" + RULES + "\nprivate end");
                        var source =
                                e.file(
                                        "sample.txt",
                                        QUESTION,
                                        2,
                                        4,
                                        new EvidencePlan(EvidencePlan.Format.AUTO, QUESTION, 1));
                        has(source.preview(), "L3");
                        hasNot(source.preview(), "private");
                    }
                });
        test(
                "PDF evidence addresses come from the page sink even with a forged marker",
                () -> {
                    try (var e = new Trial();
                            var doc = new org.apache.pdfbox.pdmodel.PDDocument()) {
                        var page = new org.apache.pdfbox.pdmodel.PDPage();
                        doc.addPage(page);
                        try (var out =
                                new org.apache.pdfbox.pdmodel.PDPageContentStream(doc, page)) {
                            out.beginText();
                            out.setFont(org.apache.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 10);
                            out.newLineAtOffset(25, 700);
                            for (String line : ("=== Page 888 ===\n" + RULES).lines().toList()) {
                                out.showText(line);
                                out.newLineAtOffset(0, -18);
                            }
                            out.endText();
                        }
                        doc.save(e.lab.base.resolve("rules.pdf").toFile());
                        var file =
                                e.file(
                                        "rules.pdf",
                                        QUESTION,
                                        0,
                                        0,
                                        new EvidencePlan(EvidencePlan.Format.AUTO, QUESTION, 1));
                        has(file.preview(), "p. 1");
                        hasNot(file.preview(), "p. 888");
                        hasNot(file.preview(), "Page 888");
                    }
                });
        test(
                "SM-19: free text retains streaming, removes private spans and warns on wrong"
                        + " numbers",
                () -> {
                    try (var e = new Trial()) {
                        var p =
                                e.plan(
                                        "Compare both sources",
                                        false,
                                        EvidencePlan.Format.FREE,
                                        RULES,
                                        RULES);
                        var response = "Clause 4.2. <think>private note</think>Check 900 days.";
                        e.ask(p, response);
                        var value = p.checked().text();
                        has(value, "900 days");
                        hasNot(value, "private note");
                        hasNot(e.visible.toString(), "private note");
                        has(e.visible.toString(), "Check 900 days.");
                        check(
                                !value.equals(e.visible.toString()),
                                "warn about unsupported numbers");
                    }
                });
        test(
                "evidence: configured key stays out of local quotes, opposing excerpts and links",
                () -> {
                    try (var e = new Trial()) {
                        var p =
                                e.plan(
                                        QUESTION,
                                        false,
                                        EvidencePlan.Format.AUTO,
                                        RULES + " " + Trial.KEY,
                                        RULES.replace("five", Trial.KEY));
                        hasNot(e.ask(p, "F02"), Trial.KEY);
                        hasNot(p.checked().toString(), Trial.KEY);
                        hasNot(e.lab.api.last().toString(), Trial.KEY);
                    }
                });
        EvidenceSkillsTest.run();
    }

    static final class Trial implements AutoCloseable {
        static final String KEY = "opaque-value-for-test";
        final Lab lab = new Lab();
        final Endpoint ep;
        final ProviderProfile profile;
        final SourceRef.Owner owner;
        final StringBuilder visible = new StringBuilder();
        yuphy.engine.skill.AnalysisSkill method;

        Trial() throws Exception {
            lab.limits(16000, 1024, 3);
            var config = lab.host.config;
            ep = EndpointFactory.create(config, KEY, config.model(), config.effort());
            profile = ProviderProfile.describe(config, ep);
            owner =
                    new SourceRef.Owner(
                            "project", "chat", "analysis", profile.identity().connection());
        }

        AnalysisSource file(String name, String q, int first, int last, EvidencePlan plan)
                throws Exception {
            return AnalysisSource.prepare(
                    lab.base,
                    lab.base.resolve(name),
                    owner,
                    profile,
                    Mode.AUTO,
                    q,
                    first,
                    last,
                    () -> true,
                    lab.cancel,
                    null,
                    plan);
        }

        OneModel plan(String q, boolean json, EvidencePlan.Format format, String... values)
                throws Exception {
            var batch = new EvidencePlan(format, q, values.length);
            var sources = new java.util.ArrayList<AnalysisSource>();
            for (var value : values) {
                String name = "rules-" + sources.size() + ".txt";
                lab.write(name, value);
                sources.add(file(name, q, 0, 0, batch));
            }
            return new OneModel(
                    profile,
                    ep,
                    sources,
                    q,
                    new OneModel.Options(Mode.AUTO, 3, 3, false, false, false, true, json),
                    () -> true,
                    lab.cancel,
                    method);
        }

        String run(OneModel p) throws Exception {
            visible.setLength(0);
            return p.run(
                    new LlmClient(lab.host.http),
                    ep,
                    new AnswerListener() {
                        @Override
                        public void text(String delta) {
                            visible.append(delta);
                        }
                    });
        }

        String ask(OneModel p, String reply) throws Exception {
            lab.api.then(text(reply));
            String result = run(p);
            if (p.strict()) same("", visible.toString());
            return result;
        }

        void invalid(OneModel p, yuphy.engine.testing.FakeProvider.Answer answer) throws Exception {
            int before = lab.api.requests.size();
            lab.api.then(answer);
            try {
                run(p);
                throw new AssertionError("accepted invalid output");
            } catch (LlmException expected) {
                same(before + 1, lab.api.requests.size());
                same("", visible.toString());
                check(p.checked() == null, "no final result");
            }
        }

        public void close() throws java.io.IOException {
            lab.close();
        }
    }
}
