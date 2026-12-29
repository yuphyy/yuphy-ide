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
                "Codex CLI: permission hints distinguish known operations without exposing paths",
                () -> {
                    String language = Lang.russian() ? "ru" : "en";
                    try {
                        Lang.set("en");
                        expect(
                                "Временная папка: Отказано в доступе.",
                                LlmException.Kind.CONFIG,
                                "temporary");
                        expect(
                                "Access is denied. (os error 5)",
                                LlmException.Kind.CONFIG,
                                "OS error 5");
                        expect(
                                "permission denied (os error 13)",
                                LlmException.Kind.CONFIG,
                                "unknown");
                        expect(
                                "read-only file system (os error 30)",
                                LlmException.Kind.CONFIG,
                                "read-only");
                        expect(
                                "open C:\\private\\.codex\\auth.json: Access is denied. (os error"
                                        + " 5)",
                                LlmException.Kind.CONFIG,
                                "profile");
                        expect(
                                "cannot read reply.json: permission denied",
                                LlmException.Kind.CONFIG,
                                "response schema");
                        expect(
                                "failed to create temporary directory: permission denied",
                                LlmException.Kind.CONFIG,
                                "temporary");
                        expect(
                                "Windows sandbox setup failed: Access is denied.",
                                LlmException.Kind.CONFIG,
                                "sandbox");
                        expect(
                                "unexpected status 401: permission denied",
                                LlmException.Kind.AUTH,
                                "codex login");
                        expect(
                                "unexpected status 403: permission denied",
                                LlmException.Kind.AUTH,
                                "403");
                        Lang.set("ru");
                        expect(
                                "Отказано в доступе. (os error 5)",
                                LlmException.Kind.CONFIG,
                                "ОС 5");
                        expect("Отказано в доступе.", LlmException.Kind.CONFIG, "неизвест");
                        expect(
                                "не удалось открыть reply.json: отказано в доступе",
                                LlmException.Kind.CONFIG,
                                "схем");
                    } finally {
                        Lang.set(language);
                    }
                });
        test(
                "Codex CLI: a blank failure preserves the last diagnostic and ignores reconnects",
                () -> {
                    String language = Lang.russian() ? "ru" : "en";
                    try {
                        for (String locale : new String[] {"en", "ru"}) {
                            Lang.set(locale);
                            String failed = "{\"type\":\"turn.failed\",\"error\":{}}";
                            String reconnect =
                                    "{\"type\":\"error\",\"message\":\"Reconnecting... 1/5"
                                            + " (unexpected status 503)\"}\n";
                            for (int exit : new int[] {0, 1}) {
                                String nested =
                                        "{\"type\":\"error\",\"error\":{\"code\":\"reconnect\",\"message\":\"Reconnecting..."
                                            + " 1/5 (unexpected status 503)\"}}\n";
                                expectFailure(
                                        exit,
                                        nested + failed,
                                        "reply.json: permission denied",
                                        Lang.t("response schema", "схемы ответа"));
                                expectFailure(
                                        exit,
                                        failed,
                                        "WARN private unexpected status 403\n"
                                                + "reply.json: permission denied",
                                        Lang.t("response schema", "схемы ответа"));
                                expectFailure(
                                        exit,
                                        failed,
                                        "WARNING: private auth.json\r\n"
                                                + "Access is denied. (os error 5)",
                                        Lang.t("unknown", "неизвестен"));
                                expectFailure(
                                        exit,
                                        failed,
                                        "auth.json and reply.json: permission denied",
                                        Lang.t("unknown", "неизвестен"));
                                expectFailure(
                                        exit,
                                        reconnect + failed,
                                        "private permission denied (os error 5)",
                                        Lang.t("OS error 5", "Ошибка ОС 5"));
                                expectFailure(
                                        exit,
                                        "{\"type\":\"error\",\"message\":\"private permission"
                                                + " denied (os error 13)\"}\n"
                                                + failed,
                                        "private login",
                                        Lang.t("OS error 13", "Ошибка ОС 13"));
                            }
                        }
                    } finally {
                        Lang.set(language);
                    }
                });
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

    private static void expectFailure(int exit, String output, String errors, String marker)
            throws Exception {
        try {
            CodexProtocol.reply(exit, output, errors, null, AnswerListener.SILENT);
            throw new AssertionError("accepted a failed turn");
        } catch (LlmException failure) {
            same(failure.kind(), LlmException.Kind.CONFIG);
            has(failure.getMessage(), marker);
            hasNot(failure.getMessage(), "private");
            if (exit != 0) has(failure.getMessage(), Lang.t("Exit code 1", "Код выхода 1"));
        }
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
