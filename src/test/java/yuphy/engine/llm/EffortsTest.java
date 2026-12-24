// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonObject;

import yuphy.engine.common.Json;
import yuphy.engine.testing.Lab;

/** Levels of thinking of different models. */
public final class EffortsTest {
    private EffortsTest() {}

    public static void run() {
        test(
                "levels of reasoning by model",
                () -> {
                    for (String[] c :
                            new String[][] {
                                {"glm-5.4", "low high max"},
                                {"zai-org/GLM-5.4-FP8", "low high max"},
                                {"glm-5-4", "low high max"},
                                {"accounts/x/models/glm-5p4", "low high max"},
                                {"z-ai/glm-5.3-flash", "low high max"},
                                {"glm-5.2", "none high max"},
                                {"glm-5.1", "none on"},
                                {"glm-4.5-air", "none on"},
                                {"glm-4.6v", "none on"},
                                {"glm-4-9b-chat", ""},
                                {"glm-4-32b", ""},
                                {"glm-5.4:high", ""},
                                {"glm-5.4-high", ""},
                                {"deepseek-v4-pro", "none low high max"},
                                {"deepseek-ai/DeepSeek-V4.1-Flash-1214", "none low high max"},
                                {"deepseek-flash", "none low high max"},
                                {"deepseek/deepseek-v3.2", "none on"},
                                {"gpt://b1g/deepseek-v32/latest", "none on"},
                                {"deepseek-chat-v3-0324", ""},
                                {"deepseek-r1-distill-qwen-32b", ""},
                                {"kimi-k3", "low high max"},
                                {"moonshotai/Kimi-K3.1-Pro", "low high max"},
                                {"kimi-k2.6", "none on"},
                                {"kimi-k2.7-code", ""},
                                {"kimi-k2-thinking", ""},
                                {"kimi-k2-0905", ""},
                                {"MiniMax-M4", "low medium high xhigh max"},
                                {"MiniMax/MiniMax-M3.1-Flash", "low medium high xhigh max"},
                                {"minimax-m3", "none on"},
                                {"minimax-m2.7", ""},
                                {"openai/gpt-oss-120b", "low medium high"},
                                {"qwen4-35b-a3b", "none low high xhigh"},
                                {"qwen3.8-27b", "none low medium xhigh"},
                                {"qwen3.8-2.4t-a95b", "low medium xhigh"},
                                {"Qwen/Qwen3.6-35B-A3B", "none on"},
                                {"qwen3-235b-a22b-fp8", "none on"},
                                {"qwen3-235b-a22b-instruct-2507", ""},
                                {"qwen3-coder-next", ""},
                                {"qwen2.5-72b-instruct", ""},
                                {"mistral-5-flash", "low high max"},
                                {"mistral-large-4", "low medium high"},
                                {"mistral-medium-3.5", "none high"},
                                {"mistral-7b-instruct", ""},
                                {"magistral-small-2509", ""},
                                {"gemma-4-31b-it", "none on"},
                                {"gemma-3-27b-it", ""},
                                {"nvidia/nemotron-3.5-super-120b-a12b", "none low high"},
                                {"nemotron-3-nano-30b-a3b", "none on"},
                                {"mimo-v2.6-pro", "none on"},
                                {"tencent/hy4", "none high"},
                                {"step-3.5-flash", "low high"},
                                {"meta-llama/llama-3.3-70b-instruct", ""},
                                {"some-new-model", "low medium high"},
                                {"", "low medium high"}
                            }) {
                        same(
                                c[0] + ": " + String.join(" ", Efforts.of(c[0]).values()),
                                c[0] + ": " + c[1]);
                    }
                    same(
                            Efforts.pick("glm-5.4", "medium", "high"),
                            "high"); // the chat's level does not fit, the one from the settings
                    // does
                    same(Efforts.pick("glm-5.1", "max", "high"), "");
                    same(Efforts.defaultLabel(Efforts.of("glm-5.4")), "Авто (максимум)");
                });

        test(
                "how a level is sent",
                () -> {
                    for (String[] c :
                            new String[][] {
                                {
                                    "https://api.z.ai/api/paas/v4",
                                    "glm-5.4",
                                    "high",
                                    "{\"reasoning_effort\":\"high\"}"
                                },
                                {
                                    "https://api.z.ai/api/paas/v4",
                                    "glm-5.1",
                                    "none",
                                    "{\"thinking\":{\"type\":\"disabled\"}}"
                                },
                                {
                                    "https://api.deepseek.com/v1",
                                    "deepseek-v4-pro",
                                    "none",
                                    "{\"thinking\":{\"type\":\"disabled\"}}"
                                },
                                {
                                    "https://gw.corp/v1",
                                    "deepseek-v3.2",
                                    "on",
                                    "{\"thinking\":{\"type\":\"enabled\"},\"chat_template_kwargs\":{\"enable_thinking\":true,\"thinking\":true}}"
                                },
                                {
                                    "https://dashscope.aliyuncs.com/compatible-mode/v1",
                                    "qwen3.6-27b",
                                    "none",
                                    "{\"enable_thinking\":false}"
                                },
                                {
                                    "http://localhost:8000/v1",
                                    "qwen3.6-27b",
                                    "none",
                                    "{\"enable_thinking\":false,\"chat_template_kwargs\":{\"enable_thinking\":false}}"
                                },
                                {
                                    "http://localhost:8000/v1",
                                    "gemma-4-31b-it",
                                    "on",
                                    "{\"chat_template_kwargs\":{\"enable_thinking\":true}}"
                                },
                                {
                                    "https://openrouter.ai/api/v1",
                                    "z-ai/glm-5.1",
                                    "none",
                                    "{\"reasoning\":{\"enabled\":false}}"
                                },
                                {
                                    "https://x/v1",
                                    "qwen4-max",
                                    "none",
                                    "{\"reasoning_effort\":\"none\"}"
                                },
                                {"https://x/v1", "glm-5.4", "", "{}"}
                            }) {
                        JsonObject r = new JsonObject();
                        Efforts.apply(r, c[0], c[1], c[2], false);
                        same(Json.GSON.toJson(r), c[3]);
                    }
                });

        test(
                "a refused switch of reasoning is simplified, then dropped",
                () -> {
                    try (Lab l = new Lab()) {
                        l.model("glm-5.1-t1");
                        l.more("none", false, "", "");
                        l.api.fallback =
                                (ex, r) -> {
                                    if (r.has("chat_template_kwargs"))
                                        status(
                                                ex,
                                                400,
                                                "{\"error\":\"unknown field"
                                                        + " chat_template_kwargs\"}");
                                    else text("ok").send(ex, r);
                                };
                        l.ask("q");
                        check(
                                l.api.last()
                                                .getAsJsonObject("thinking")
                                                .get("type")
                                                .getAsString()
                                                .equals("disabled")
                                        && l.api.requests.size() == 2,
                                l.api.last().keySet());
                        l.model("glm-5.4-t2");
                        l.more("max", false, "", "");
                        l.api.fallback =
                                (ex, r) -> {
                                    if (r.has("reasoning_effort"))
                                        status(
                                                ex,
                                                400,
                                                "{\"error\":{\"code\":\"1210\",\"message\":\"please"
                                                        + " use low\"}}");
                                    else text("ok").send(ex, r);
                                };
                        l.ask("q");
                        check(
                                l.any(
                                        "notice",
                                        e ->
                                                e.get("text")
                                                        .getAsString()
                                                        .contains("уровень размышления")),
                                "notice");
                        l.model("glm-5.4-t3");
                        l.more("high", false, "", "{\"reasoning_effort\": \"max\"}");
                        l.api.fallback = text("ok");
                        l.ask("q");
                        same(
                                l.api.last().get("reasoning_effort").getAsString(),
                                "max"); // the user's own field wins
                    }
                });
    }
}
