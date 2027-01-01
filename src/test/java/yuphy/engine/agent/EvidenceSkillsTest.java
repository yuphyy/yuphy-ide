// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.llm.*;
import yuphy.engine.skill.AnalysisSkill;

import java.util.List;
import java.util.Set;

final class EvidenceSkillsTest {
    private EvidenceSkillsTest() {}

    static void run() {
        test(
                "ACE-08 and ACE-39: one approved method, no paths, version or project substitution",
                () -> {
                    try (var e = new EvidenceTest.Trial()) {
                        var dir = e.lab.base.resolve("skills");
                        var file = "skills/find-evidence/SKILL.md";
                        String text =
                                "---\n"
                                        + "name: find-evidence\n"
                                        + "---\n"
                                        + "Distinguish replies and registrations.";
                        e.lab.write(file, text);
                        var selected =
                                AnalysisSkill.choose(
                                        dir,
                                        Set.of(),
                                        "project",
                                        "",
                                        true,
                                        EvidenceTest.QUESTION,
                                        List.of("file.pdf"),
                                        null);
                        e.method =
                                AnalysisSkill.choose(
                                        dir,
                                        Set.of(),
                                        "project",
                                        "find-evidence",
                                        true,
                                        EvidenceTest.QUESTION,
                                        List.of(),
                                        selected.ref());
                        same(selected.ref(), e.method.ref());
                        var p =
                                e.plan(
                                        EvidenceTest.QUESTION,
                                        false,
                                        EvidencePlan.Format.AUTO,
                                        EvidenceTest.RULES);
                        e.ask(p, "F02");
                        var sent = e.lab.api.last().toString();
                        same(2, sent.split("Distinguish replies").length);
                        hasNot(sent, "SKILL.md");
                        hasNot(sent, "skills/");
                        var pending =
                                e.plan(
                                        EvidenceTest.QUESTION,
                                        false,
                                        EvidencePlan.Format.AUTO,
                                        EvidenceTest.RULES);
                        e.lab.write(file, text + " Changed.");
                        try {
                            e.run(pending);
                            throw new AssertionError("changed skill was sent");
                        } catch (LlmException expected) {
                            same(1, e.lab.api.requests.size());
                        }
                        for (String project : List.of("other", "project")) {
                            try {
                                AnalysisSkill.choose(
                                        dir,
                                        Set.of(),
                                        project,
                                        "",
                                        false,
                                        EvidenceTest.QUESTION,
                                        List.of(),
                                        selected.ref());
                                throw new AssertionError("substitution");
                            } catch (LlmException expected) {
                                same(LlmException.Kind.CONFIG, expected.kind());
                            }
                        }
                        check(
                                AnalysisSkill.choose(
                                                dir,
                                                Set.of(),
                                                "project",
                                                "",
                                                false,
                                                EvidenceTest.QUESTION,
                                                List.of(),
                                                null)
                                        == null,
                                "optional");
                    }
                });
        test(
                "SM-06: disabled, unsafe or ambiguous methods require a decision without dispatch",
                () -> {
                    try (var e = new EvidenceTest.Trial()) {
                        var root = e.lab.base.resolve("skills");
                        for (var name : List.of("one", "two"))
                            e.lab.write(
                                    "skills/" + name + "/SKILL.md",
                                    "---\nname: "
                                            + name
                                            + "\npaths: '*.txt'\n---\nReview the section.");
                        for (var id : List.of("disabled", "script", "ambiguous", "path")) {
                            if (id.equals("script"))
                                e.lab.write("skills/script/SKILL.md", "Run scripts/look.py");
                            if (id.equals("path"))
                                e.lab.write("skills/path/SKILL.md", "Look at /home/user");
                            try {
                                AnalysisSkill.choose(
                                        root,
                                        Set.of("disabled"),
                                        "project",
                                        id.equals("ambiguous") ? "" : id,
                                        true,
                                        EvidenceTest.QUESTION,
                                        List.of("rules.txt"),
                                        null);
                                throw new AssertionError(id);
                            } catch (LlmException expected) {
                                same(LlmException.Kind.CONFIG, expected.kind());
                            }
                        }
                        same(0, e.lab.api.requests.size());
                    }
                });
    }
}
