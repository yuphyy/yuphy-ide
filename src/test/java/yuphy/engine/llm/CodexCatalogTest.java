// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.api.CodexModel;

import java.util.List;

public final class CodexCatalogTest {
    private CodexCatalogTest() {}

    public static void run() {
        test(
                "Codex CLI: a catalog never guesses between ambiguous IDs or exposes HTTP defaults",
                () -> {
                    var first = new CodexModel("demo", "One", List.of("xhigh", "max"), "xhigh");
                    var second = new CodexModel("DEMO", "Two", List.of("low"), "low");
                    var both = List.of(first, second);
                    same(CodexCatalog.find("DEMO", both), second);
                    same(CodexCatalog.find("demo", both), first);
                    same(CodexCatalog.find("Demo", both) == null, true);
                    same(CodexCatalog.find("Demo", List.of(first)), first);
                    same(
                            CodexCatalog.find("ſ", List.of(new CodexModel("s", "S", List.of(), "")))
                                    == null,
                            true);
                    same(!CodexCatalog.accepts("demo", both, "high"), true);
                    same(!CodexCatalog.accepts("default", both, "low"), true);
                    same(!CodexCatalog.accepts("custom", both, "xhigh&cmd"), true);
                    same(CodexCatalog.accepts("custom", both, "ultra"), true);
                    var levels = CodexCatalog.choices("demo", both, "xhigh");
                    same(
                            levels.stream().map(Efforts.Choice::value).toList(),
                            List.of("", "xhigh", "max"));
                    same(!levels.getFirst().label().equals(levels.get(1).label()), true);
                });
        test(
                "Codex CLI: keep only visible safe IDs, display names and supported efforts",
                () -> {
                    var catalog =
                            CodexCatalog.parse(
                                    """
                                    {"models":[
                                        {"slug":"hidden","visibility":"hide"},
                                        {"slug":"internal","visibility":"none"},
                                        {"slug":"unknown"},
                                        {"slug":"default","visibility":"list"},
                                        {"slug":"--help","visibility":"list"},
                                        {"slug":"cmd&whoami","visibility":"list"},
                                        {"slug":"%COMSPEC%","visibility":"list"},
                                        {"slug":"sk-abc01234567890123456789","visibility":"list"},
                                        {"slug":"future-v2","visibility":"list","display_name":"Будущая модель",
                                        "default_reasoning_level":"xhigh","base_instructions":"private",
                                        "supported_reasoning_levels":[{"effort":"high"},{"effort":"xhigh"},
                                        {"effort":"xhigh"},{"effort":"high&cmd"},{"effort":"ultra"}]},
                                        {"slug":"future-v2","visibility":"list","display_name":"Duplicate"},
                                        {"slug":"other","visibility":"list","display_name":"sk-abc01234567890123456789",
                                        "default_reasoning_level":"high"},
                                        {"slug":"simple","visibility":"list","display_name":"private\\ntext"}
                                    ]}
                                    """);
                    same(
                            catalog,
                            List.of(
                                    new CodexModel(
                                            "future-v2",
                                            "Будущая модель",
                                            List.of("high", "xhigh", "ultra"),
                                            "xhigh"),
                                    new CodexModel("other", "other", List.of(), ""),
                                    new CodexModel("simple", "simple", List.of(), "")));
                    same(Efforts.pick("future-v2", catalog, "low", "xhigh"), "xhigh");
                    same(Efforts.pick("other", catalog, "low"), "");
                    same(Efforts.pick("future-v2", "xhigh"), "");
                });

        test(
                "Codex CLI: malformed or empty catalogs report fixed diagnostics",
                () -> {
                    for (String output :
                            List.of(
                                    "",
                                    "private",
                                    "[]",
                                    "{\"models\":[",
                                    "{\"models\":null}",
                                    "{\"models\":[]}",
                                    "{\"models\":[{\"slug\":42,\"visibility\":\"list\"}]}")) {
                        try {
                            CodexCatalog.parse(output);
                            throw new AssertionError("accepted broken catalog");
                        } catch (LlmException e) {
                            hasNot(e.getMessage(), "private");
                            has(e.getMessage(), "Codex CLI");
                        }
                    }
                });
    }
}
