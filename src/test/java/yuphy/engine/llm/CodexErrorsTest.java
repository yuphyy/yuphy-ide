// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;

public final class CodexErrorsTest {
    private CodexErrorsTest() {}

    public static void run() {
        test(
                "Codex CLI: classify the final error without disclosing private details",
                () -> {
                    String language = Lang.russian() ? "ru" : "en";
                    try {
                        Lang.set("en");
                        expect("unexpected status 403 Forbidden", LlmException.Kind.AUTH, "403");
                        expect(
                                "unexpected status 429 Too Many Requests",
                                LlmException.Kind.RATE,
                                "limit");
                        expect(
                                "unexpected status 503 Service Unavailable",
                                LlmException.Kind.SERVER,
                                "later");
                        expect(
                                "error sending request for url",
                                LlmException.Kind.NETWORK,
                                "network");
                        expect(
                                "stream disconnected before completion",
                                LlmException.Kind.NETWORK,
                                "network");
                        expect(
                                "The model 'private' is not supported when using Codex with a"
                                        + " ChatGPT account",
                                LlmException.Kind.NOT_FOUND,
                                "default");
                        expect("model_not_found", LlmException.Kind.NOT_FOUND, "default");
                        expect(
                                "unexpected argument '--ignore-user-config'",
                                LlmException.Kind.CONFIG,
                                "Update");
                        expect("401 Unauthorized", LlmException.Kind.AUTH, "codex login");
                        expect("context_length_exceeded", LlmException.Kind.CONTEXT, "context");
                        Lang.set("ru");
                        expect("unexpected status 403 Forbidden", LlmException.Kind.AUTH, "прокси");
                        expect(
                                "stream disconnected before completion",
                                LlmException.Kind.NETWORK,
                                "Связь");
                    } finally {
                        Lang.set(language);
                    }
                });
    }

    private static void expect(String message, LlmException.Kind kind, String part)
            throws Exception {
        JsonObject error = new JsonObject();
        error.addProperty("message", message + " https://private.invalid/10401");
        String output =
                """
                {"type":"thread.started","thread_id":"401-429"}
                {"type":"error","message":"Reconnecting... 1/5 (unexpected status 503)"}
                {"type":"turn.failed","error":%s}
                """
                        .formatted(error);
        for (int exit : new int[] {0, 1}) {
            try {
                CodexProtocol.reply(exit, output, "private login", null, AnswerListener.SILENT);
                throw new AssertionError("accepted a failed turn");
            } catch (LlmException failure) {
                same(failure.kind(), kind);
                has(failure.getMessage(), part);
                hasNot(failure.getMessage(), "private");
            }
        }
    }
}
