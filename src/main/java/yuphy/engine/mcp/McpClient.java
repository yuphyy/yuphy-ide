// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import yuphy.engine.common.Cancel;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * A connection to one MCP server. Speaks the stateless protocol of 2026-07-28 and, when the server
 * does not know it, the older one with "initialize" (2024-11-05 … 2025-11-25). A local server is a
 * process that exchanges lines of JSON; a remote one answers POST requests; the old HTTP+SSE
 * transport is supported too.
 */
public final class McpClient implements AutoCloseable {
    private static final int MAX_TOOLS = 1000;
    private static final long LIST_MILLIS = 15_000;

    /** How many times a server may ask to repeat a call later. */
    private static final int MAX_REPEATS = 5;

    private final McpSession session;
    private volatile List<McpTool> tools = List.of();

    private McpClient(McpContext context) {
        this.session = new McpSession(context);
    }

    /**
     * Connects and learns the tools. {@code early} gets the object at once, so that it can be
     * closed from outside.
     */
    static McpClient connect(McpContext context, long millis, Consumer<McpClient> early)
            throws IOException {
        context.verify();
        McpClient c = new McpClient(context);
        early.accept(c);
        try {
            long until = System.currentTimeMillis() + millis;
            new McpHandshake(c.session, until).run();
            c.tools = c.list(until);
            return c;
        } catch (IOException | RuntimeException e) {
            c.close();
            throw e;
        }
    }

    private volatile String sessionId = java.util.UUID.randomUUID().toString();

    String sessionId() {
        return sessionId;
    }

    boolean sameServer(McpClient other) {
        return session.sameServer(other.session);
    }

    boolean owns(
            yuphy.engine.api.Host host,
            yuphy.engine.api.ProjectInfo project,
            McpConfig.Server server,
            McpTool tool) {
        McpContext c = session.context;
        return c.host() == host
                && c.project().equals(project)
                && c.server().equals(server)
                && !c.checking()
                && !session.closed()
                && !session.toolsChanged()
                && tools.stream().anyMatch(t -> t == tool)
                && !server.disabledTools().contains(tool.name());
    }

    public boolean alive() {
        return session.alive();
    }

    String version() {
        return session.version();
    }

    String instructions() {
        return session.instructions();
    }

    /** Asks the server again when it has said that the list has changed. */
    List<McpTool> tools() {
        if (alive() && session.takeToolsChanged()) {
            try {
                refresh();
            } catch (IOException e) {
                session.context.log(e.getMessage());
            }
        }
        return tools;
    }

    @Override
    public void close() {
        session.close();
    }

    // ---------------------------------------------------------------- tools --

    private List<McpTool> list(long until) throws IOException {
        List<McpTool> out = new ArrayList<>();
        String cursor = null;
        do {
            JsonObject p = new JsonObject();
            if (cursor != null) p.addProperty("cursor", cursor);
            JsonObject answer =
                    session.answer(
                            session.request("tools/list", p),
                            Math.max(1, until - System.currentTimeMillis()));
            if (answer.has("error")) {
                if (McpMessages.code(McpMessages.object(answer, "error"))
                        == McpMessages.METHOD_NOT_FOUND) return List.of();
                throw McpMessages.failure(answer);
            }
            JsonObject page = McpMessages.object(answer, "result");
            if (page.has("tools") && page.get("tools").isJsonArray()) {
                for (JsonElement e : page.getAsJsonArray("tools")) {
                    McpTool t = e.isJsonObject() ? tool(e.getAsJsonObject()) : null;
                    if (t != null) out.add(t);
                }
            }
            String next = McpMessages.text(page, "nextCursor");
            cursor = next.isEmpty() || next.equals(cursor) ? null : next;
        } while (cursor != null && out.size() < MAX_TOOLS);
        return List.copyOf(out);
    }

    /** Null for a tool that cannot be used. */
    private McpTool tool(JsonObject o) {
        String name = McpMessages.text(o, "name");
        if (name.isEmpty()) return null;
        JsonObject schema = McpMessages.object(o, "inputSchema").deepCopy(),
                notes = McpMessages.object(o, "annotations");
        Map<String, List<String>> headers = Map.of();
        if (session.modern() && session.context.server().url() != null) {
            try {
                headers = ToolHeaders.marked(schema);
            } catch (IllegalArgumentException e) {
                session.context.log("tool " + name + " is skipped: " + e.getMessage());
                return null;
            }
        }
        schema.remove("$schema");
        schema.addProperty("type", "object");
        if (!schema.has("properties")) schema.add("properties", new JsonObject());
        String description =
                Stream.of(
                                McpMessages.text(o, "description"),
                                McpMessages.text(o, "title"),
                                McpMessages.text(notes, "title"))
                        .filter(s -> !s.isEmpty())
                        .findFirst()
                        .orElse("");
        JsonElement readOnly = notes.get("readOnlyHint");
        return new McpTool(
                name,
                description,
                schema,
                readOnly != null && readOnly.isJsonPrimitive() && readOnly.getAsBoolean(),
                headers);
    }

    // ----------------------------------------------------------------- call --

    McpReply call(McpTool tool, JsonObject args, Cancel cancel, McpGrants grants)
            throws IOException {
        String state = null;
        for (int repeats = 0; ; repeats++) {
            session.context.verify();
            cancel.check();
            if (!grants.current()
                    || !alive()
                    || session.toolsChanged()
                    || tools.stream().noneMatch(t -> t == tool))
                throw new McpException(McpOffers.changed());
            JsonObject answer;
            try {
                answer = send(tool, args, state, cancel);
            } catch (McpOffer.Expired e) {
                if (state != null) throw new McpException(McpOffers.changed());
                throw e;
            } catch (HttpRefusal e) {
                if (e.code != McpMessages.HEADER_MISMATCH) throw e;
                session.invalidateTools();
                if (state != null) throw new McpException(McpOffers.changed());
                throw new McpOffer.Expired();
            }
            if (answer.has("error")) throw McpMessages.failure(answer);
            JsonObject result = McpMessages.object(answer, "result");
            if (!McpMessages.text(result, "resultType").equals("input_required"))
                return ToolResultReader.of(result);
            state = McpMessages.text(result, "requestState");
            boolean later =
                    McpMessages.object(result, "inputRequests").isEmpty() && !state.isEmpty();
            if (!later || repeats >= MAX_REPEATS) {
                return new McpReply(
                        "The server asks for additional input from the user, which this program"
                            + " cannot give. Ask the user in the chat and pass the answer in the"
                            + " arguments if the tool accepts it.",
                        true,
                        null,
                        null);
            }
            cancel.sleep(500L << repeats);
        }
    }

    private JsonObject send(McpTool tool, JsonObject args, String state, Cancel cancel)
            throws IOException {
        JsonObject p = new JsonObject();
        p.addProperty("name", tool.name());
        p.add("arguments", args);
        if (state != null) p.addProperty("requestState", state);
        JsonObject request = session.request("tools/call", p);
        int seconds = session.context.server().timeout();
        McpChannel channel = session.channel();
        CompletableFuture<JsonObject> f =
                channel.ask(request, session.headers(request, tool.headers()), seconds * 1000L);
        try {
            JsonObject answer = McpChannel.await(f, seconds * 1000L, cancel);
            if (answer != null) return answer;
            f.cancel(true);
            channel.forget(request);
            throw new McpException("The server did not answer in " + seconds + " s.");
        } catch (Cancel.Cancelled e) {
            channel.forget(request);
            throw e;
        }
    }

    private void refresh() throws IOException {
        tools = List.of();
        sessionId = java.util.UUID.randomUUID().toString();
        tools = list(System.currentTimeMillis() + LIST_MILLIS);
    }
}
