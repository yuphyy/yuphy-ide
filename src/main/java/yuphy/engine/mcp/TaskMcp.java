// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.api.Access;
import yuphy.engine.api.CapabilityPolicy;
import yuphy.engine.api.CapabilityPolicy.Effect;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Secrecy;
import yuphy.engine.mcp.McpPolicy.*;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** A direct, single-use MCP call. No transport, model, tool discovery or ambient server grants. */
public final class TaskMcp {
    public static final String SERVER = "task-pages";
    public static final String VERSION = "1";
    public static final int LINES = 40;
    public static final int LIMIT = 8000;
    private static final long VALID_FOR = Duration.ofMinutes(2).toNanos();

    public enum Method {
        READ("read_page"),
        COUNT("page_stats");

        public final String id;

        Method(String id) {
            this.id = id;
        }
    }

    /** Created by the worktree resolver from the checked Git object, never from JSON. */
    public record Source(
            String repository,
            String task,
            String root,
            String revision,
            CapabilityPolicy policy,
            Access access,
            String path,
            String blob,
            int page,
            String excerpt) {
        public int first() {
            return (page - 1) * LINES + 1;
        }

        public int last() {
            return first() + (int) excerpt.chars().filter(c -> c == '\n').count();
        }

        private boolean valid() {
            return page > 0
                    && page <= 10000
                    && excerpt != null
                    && excerpt.codePointCount(0, excerpt.length()) <= LIMIT
                    && last() - first() < LINES
                    && blob != null
                    && blob.matches("[0-9a-f]{40}|[0-9a-f]{64}")
                    && path != null
                    && !path.isBlank()
                    && !Secrecy.isSecretFile(path)
                    && Secrecy.mask(excerpt).equals(excerpt)
                    && policy != null
                    && policy.role() != null
                    && policy.role().isEmpty()
                    && policy.decide(access, Effect.READ_PROJECT)
                            == CapabilityPolicy.Decision.ALLOW;
        }
    }

    /**
     * Provenance is assigned by the host. No untrusted reply supplies paths, IDs or instructions.
     */
    public record Result(
            String id,
            Method method,
            String blob,
            int first,
            int last,
            int characters,
            String text) {}

    private final String id = UUID.randomUUID().toString();
    private final Method method;
    private final Snapshot preview;
    private final AtomicBoolean spent = new AtomicBoolean();
    private final long started;
    private final LongSupplier clock;

    public TaskMcp(Method method, Source verified) {
        this(method, verified, System::nanoTime);
    }

    TaskMcp(Method method, Source verified, LongSupplier clock) {
        this.clock = clock;
        started = clock.getAsLong();
        this.method = method;
        preview = snapshot(verified);
        if (!McpPolicy.eligible(preview)) throw new IllegalArgumentException();
    }

    public String id() {
        return id;
    }

    public Method method() {
        return method;
    }

    private Snapshot snapshot(Source source) {
        if (!source.valid()) throw new IllegalArgumentException();
        var identity =
                new Identity(
                        source.repository(),
                        source.task(),
                        source.root(),
                        "local",
                        "this-process",
                        SERVER,
                        method.id,
                        "built-in/direct/user",
                        VERSION,
                        source.revision());
        var selection = new Selection(source.path(), Set.of(source.page()), Set.of(), false, false);
        var request =
                new Request(
                        identity,
                        Effect.READ_SELECTED,
                        selection,
                        "local",
                        id
                                + "/"
                                + source.blob()
                                + "/"
                                + source.page()
                                + "/"
                                + digest(source.excerpt()));
        var actual =
                new Evidence(identity, Effect.READ_SELECTED, selection, "local", true, true, true);
        return new Snapshot(source.policy(), source.access(), request, actual);
    }

    private static String digest(String text) {
        try {
            return java.util.HexFormat.of()
                    .formatHex(
                            java.security.MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            text.getBytes(
                                                    java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public Result call(boolean confirmed, Source current, Cancel cancel, BooleanSupplier active) {
        return call(confirmed, current, cancel, active, TaskMcp::handle);
    }

    interface Handler {
        JsonObject answer(JsonObject request);
    }

    Result call(
            boolean confirmed,
            Source current,
            Cancel cancel,
            BooleanSupplier active,
            Handler handler) {
        if (!spent.compareAndSet(false, true)) throw new IllegalStateException();
        var approval = McpPolicy.confirm(preview, confirmed);
        cancel.check();
        if (approval == null || !approval.consume(snapshot(current)))
            throw new IllegalStateException();
        var args = new JsonObject();
        args.addProperty("page", current.page());
        args.addProperty("text", current.excerpt());
        var params = new JsonObject();
        params.addProperty("name", method.id);
        params.add("arguments", args);
        var message = McpMessages.message("tools/call", params);
        message.addProperty("id", id);
        check(cancel, active);
        var reply = handler.answer(message);
        check(cancel, active);
        if (reply == null
                || !id.equals(McpMessages.text(reply, "id"))
                || !"2.0".equals(McpMessages.text(reply, "jsonrpc"))
                || reply.has("error")) throw new IllegalStateException();
        var result = McpMessages.object(reply, "result");
        if ("true".equals(McpMessages.text(result, "isError"))) throw new ToolFailure();
        // Reject extra fields (including hidden content), altered or partially truncated data.
        if (!response(id, method, current.excerpt()).equals(reply))
            throw new IllegalStateException();
        String text = McpMessages.text(McpMessages.object(result, "structuredContent"), "text");
        return new Result(
                id,
                method,
                current.blob(),
                current.first(),
                current.last(),
                current.excerpt().codePointCount(0, current.excerpt().length()),
                text);
    }

    public static final class ToolFailure extends RuntimeException {}

    private void check(Cancel cancel, BooleanSupplier active) {
        if (clock.getAsLong() - started >= VALID_FOR || !active.getAsBoolean())
            throw new IllegalStateException();
        cancel.check();
    }

    /** Pinned in-process endpoint. Its entire input is one screened slice, with no file handle. */
    private static JsonObject handle(JsonObject message) {
        var params = McpMessages.object(message, "params");
        var args = McpMessages.object(params, "arguments");
        String name = McpMessages.text(params, "name");
        String text = McpMessages.text(args, "text");
        if (!"tools/call".equals(McpMessages.text(message, "method"))
                || !args.keySet().equals(Set.of("page", "text"))
                || text.codePointCount(0, text.length()) > LIMIT
                || args.get("page").getAsInt() < 1) throw new ToolFailure();
        for (Method method : Method.values()) {
            if (method.id.equals(name))
                return response(McpMessages.text(message, "id"), method, text);
        }
        throw new ToolFailure();
    }

    private static JsonObject response(String id, Method method, String text) {
        var data = new JsonObject();
        if (method == Method.READ) data.addProperty("text", text);
        else data.addProperty("characters", text.codePointCount(0, text.length()));
        var result = new JsonObject();
        result.add("content", new JsonArray());
        result.add("structuredContent", data);
        result.addProperty("isError", false);
        var reply = new JsonObject();
        reply.addProperty("jsonrpc", "2.0");
        reply.addProperty("id", id);
        reply.add("result", result);
        return reply;
    }
}
