// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonObject;

import yuphy.engine.common.Product;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** An open connection: the channel and what was agreed on during the greeting. */
final class McpSession implements McpChannel.Listener {
    static final String MODERN = "2026-07-28";
    static final String LEGACY = "2025-11-25";
    private static final String META = "io.modelcontextprotocol/";

    final McpContext context;
    private final AtomicLong ids = new AtomicLong();
    private volatile McpChannel channel;
    private volatile boolean closed;
    private volatile boolean toolsChanged;
    private boolean modern;
    private String version = MODERN;
    private String implementation;
    private String instructions = "";

    McpSession(McpContext context) {
        this.context = context;
    }

    /** The connection goes on through this channel. */
    <C extends McpChannel> C use(C c) {
        channel = c;
        return c;
    }

    McpChannel channel() {
        return channel;
    }

    void agreed(String version, boolean modern, String instructions, String implementation)
            throws McpException {
        if (this.implementation != null
                && (!this.implementation.equals(implementation) || !version.equals(this.version))) {
            toolsChanged = true;
            throw new McpException(McpOffers.changed());
        }
        this.implementation = implementation;
        this.version = version;
        this.modern = modern;
        this.instructions = instructions;
        channel.agreed(version, modern);
    }

    boolean modern() {
        return modern;
    }

    String version() {
        return version;
    }

    String instructions() {
        return instructions;
    }

    boolean closed() {
        return closed;
    }

    boolean alive() {
        McpChannel c = channel;
        return !closed && c != null && c.alive();
    }

    void close() {
        closed = true;
        McpChannel c = channel;
        if (c != null) c.close();
    }

    boolean sameServer(McpSession other) {
        return version.equals(other.version)
                && modern == other.modern
                && java.util.Objects.equals(implementation, other.implementation)
                && instructions.equals(other.instructions);
    }

    void invalidateTools() {
        toolsChanged = true;
    }

    boolean toolsChanged() {
        return toolsChanged;
    }

    /** True once after the server has said that its list of tools is another one now. */
    boolean takeToolsChanged() {
        boolean changed = toolsChanged;
        toolsChanged = false;
        return changed;
    }

    JsonObject request(String method, JsonObject params) {
        return request(method, params, modern);
    }

    JsonObject request(String method, JsonObject params, boolean modern) {
        if (modern) {
            JsonObject meta = new JsonObject();
            meta.addProperty(META + "protocolVersion", MODERN);
            meta.add(META + "clientInfo", clientInfo());
            meta.add(META + "clientCapabilities", new JsonObject());
            params.add("_meta", meta);
        }
        return McpMessages.request(ids.incrementAndGet(), method, params);
    }

    static JsonObject clientInfo() {
        JsonObject o = new JsonObject();
        o.addProperty("name", Product.ID);
        o.addProperty("title", Product.NAME);
        o.addProperty("version", "1");
        return o;
    }

    /**
     * Headers the new protocol repeats from the body; a local server and the old protocol have none
     * of them.
     */
    Map<String, String> headers(JsonObject request, Map<String, List<String>> marked) {
        return context.server().url() == null ? Map.of() : ToolHeaders.of(request, marked);
    }

    JsonObject answer(JsonObject request, long millis) throws IOException {
        context.verify();
        return channel.answer(request, headers(request, Map.of()), millis);
    }

    @Override
    public void incoming(JsonObject message, McpChannel from) {
        if (McpMessages.text(message, "method").equals("notifications/tools/list_changed"))
            toolsChanged = true;
        if (!message.has("id") || message.get("id").isJsonNull()) return;
        try {
            from.tell(McpMessages.answerTo(message));
        } catch (IOException ignored) {
            // the channel is broken; the next request will tell
        }
    }
}
