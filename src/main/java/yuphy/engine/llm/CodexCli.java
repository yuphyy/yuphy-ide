// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.file.Folders;
import yuphy.engine.process.ProcessLauncher;
import yuphy.engine.process.Shell;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** The CLI is the model, not a second executor. Only the IDE runs the requested tools. */
final class CodexCli {
    private static final int MAX_OUTPUT = 8 * 1024 * 1024;
    private static final int MAX_ERRORS = 64 * 1024;
    private static final Duration ANSWER_TIMEOUT = Duration.ofMinutes(10);
    private static final String SCHEMA_FILE = "reply.json";

    private CodexCli() {}

    static ModelReply chat(
            ProcessLauncher launcher,
            Endpoint ep,
            List<JsonObject> messages,
            JsonArray tools,
            AnswerListener listener,
            Cancel cancel,
            RequestBudget budget)
            throws LlmException {
        cancel.check();
        if (launcher == null) throw unavailable();
        List<String> command = command(ep);
        String prompt = CodexProtocol.prompt(messages, tools, budget != null && budget.planned);
        return inFolder(dir -> {
            Files.writeString(dir.resolve(SCHEMA_FILE), CodexProtocol.SCHEMA);
            Output out =
                    run(
                            launcher,
                            dir,
                            command,
                            prompt,
                            ANSWER_TIMEOUT,
                            cancel,
                            budget,
                            tools != null && !tools.isEmpty());
            return CodexProtocol.reply(out.code, out.output, out.errors, tools, listener);
        });
    }

    interface Work<T> {
        T run(Path dir) throws IOException, LlmException;
    }

    static <T> T inFolder(Work<T> work) throws LlmException {
        Path dir = null;
        try {
            // Never use the project's configuration, instructions or files.
            dir = Files.createTempDirectory("codex-");
            return work.run(dir);
        } catch (IOException e) {
            throw new LlmException(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                            "Cannot prepare a temporary folder for Codex CLI. Check disk space and"
                                    + " permissions.",
                            "Не удалось подготовить временную папку для Codex CLI. Проверьте место"
                                    + " на диске и права доступа."));
        } finally {
            if (dir != null)
                try {
                    Folders.delete(dir);
                } catch (IOException ignored) {
                    // Windows may still hold the static response schema. No chat data was written
                    // here.
                }
        }
    }

    private static LlmException unavailable() {
        return new LlmException(
                LlmException.Kind.CONFIG,
                Lang.t(
                        "Cannot start Codex CLI. Install @openai/codex, check codex --version in a"
                                + " terminal, then restart the IDE.",
                        "Не удалось запустить Codex CLI. Установите @openai/codex, проверьте codex"
                                + " --version в терминале и перезапустите IDE."));
    }

    private static List<String> command(Endpoint ep) throws LlmException {
        List<String> command =
                new ArrayList<>(
                        List.of(
                                "codex",
                                "exec",
                                "--json",
                                "--ephemeral",
                                "--ignore-user-config",
                                "--sandbox",
                                "read-only",
                                "--skip-git-repo-check",
                                "--output-schema",
                                SCHEMA_FILE,
                                "-c",
                                "approval_policy=never",
                                "-c",
                                "web_search=disabled",
                                "-c",
                                "analytics.enabled=false",
                                "-c",
                                "check_for_update_on_startup=false"));
        for (String feature :
                List.of(
                        "shell_tool",
                        "unified_exec",
                        "shell_snapshot",
                        "apps",
                        "plugins",
                        "hooks",
                        "multi_agent",
                        "multi_agent_v2",
                        "memories",
                        "skill_search",
                        "view_image",
                        "computer_use",
                        "image_generation",
                        "goals",
                        "code_mode")) {
            command.add("-c");
            command.add("features." + feature + "=false");
        }
        if (!Provider.CODEX_DEFAULT.equals(ep.model())) {
            // npm on Windows may resolve to a .cmd shim. Never pass shell syntax to it.
            if (!validModel(ep.model())) throw invalidModel();
            command.add("--model");
            command.add(ep.model());
        }
        if (ep.effort() != null && !ep.effort().isBlank()) {
            if (!validEffort(ep.effort())) throw invalidModel();
            command.add("-c");
            command.add("model_reasoning_effort=" + ep.effort());
        }
        command.add("-");
        return command;
    }

    static boolean validModel(String model) {
        return model != null && model.matches("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,99}");
    }

    static boolean validEffort(String effort) {
        return effort != null
                && List.of("none", "minimal", "low", "medium", "high", "xhigh", "max", "ultra")
                        .contains(effort);
    }

    private static LlmException invalidModel() {
        return new LlmException(
                LlmException.Kind.CONFIG,
                Lang.t(
                        "Check the Codex model name and reasoning level.",
                        "Проверьте имя модели Codex и уровень размышления."));
    }

    record Output(int code, String output, String errors) {}

    /** For login status (null input) the exit code alone matters. Discard both streams. */
    static Output run(
            ProcessLauncher launcher,
            Path dir,
            List<String> command,
            String prompt,
            Duration timeout,
            Cancel cancel)
            throws LlmException {
        cancel.check();
        if (launcher == null) throw unavailable();
        return run(launcher, dir, command, prompt, timeout, cancel, null, false);
    }

    private static Output run(
            ProcessLauncher launcher,
            Path dir,
            List<String> command,
            String prompt,
            Duration timeout,
            Cancel cancel,
            RequestBudget budget,
            boolean withTools)
            throws LlmException {
        cancel.check();
        if (budget != null)
            budget.reserve(prompt.getBytes(StandardCharsets.UTF_8).length, withTools, true);
        Process process;
        try {
            process = launcher.startSeparate(command, Map.of(), dir);
        } catch (IOException e) {
            throw unavailable();
        }
        Runnable stop = () -> Shell.kill(process);
        cancel.onCancel(stop);
        try {
            var read =
                    async(() -> capture(process.getInputStream(), prompt == null ? 0 : MAX_OUTPUT));
            var errors =
                    async(() -> capture(process.getErrorStream(), prompt == null ? 0 : MAX_ERRORS));
            var write =
                    async(() -> {
                        try (var input = process.getOutputStream()) {
                            if (prompt != null && !prompt.isEmpty())
                                input.write(prompt.getBytes(StandardCharsets.UTF_8));
                        }
                        return true;
                    });
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS))
                throw new TimeoutException();
            cancel.check();
            if (process.exitValue() == 0) write.get(5, TimeUnit.SECONDS);
            Output result =
                    new Output(
                            process.exitValue(),
                            read.get(5, TimeUnit.SECONDS),
                            errors.get(5, TimeUnit.SECONDS));
            cancel.check();
            return result;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Cancel.Cancelled();
        } catch (TimeoutException e) {
            cancel.check();
            throw new LlmException(
                    LlmException.Kind.NETWORK,
                    Lang.t(
                            "Codex CLI timed out. Check the connection before trying again.",
                            "Истекло время ожидания Codex CLI. Проверьте связь перед повтором."));
        } catch (ExecutionException e) {
            cancel.check();
            throw new LlmException(
                    LlmException.Kind.NETWORK,
                    Lang.t(
                            "Communication with Codex CLI was interrupted.",
                            "Обмен данными с Codex CLI прерван."));
        } finally {
            cancel.remove(stop);
            if (process.isAlive()) stop.run();
        }
    }

    private static <T> FutureTask<T> async(Callable<T> work) {
        FutureTask<T> task = new FutureTask<>(work);
        Thread.startVirtualThread(task);
        return task;
    }

    private static String capture(InputStream stream, int limit) throws IOException {
        try (stream) {
            if (limit == 0) {
                stream.transferTo(java.io.OutputStream.nullOutputStream());
                return "";
            }
            byte[] data = stream.readNBytes(limit + 1);
            if (data.length > limit) {
                stream.transferTo(java.io.OutputStream.nullOutputStream());
                if (limit == MAX_OUTPUT) return "";
            }
            return new String(data, StandardCharsets.UTF_8);
        }
    }
}
