// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

// ------------------------------------------------------------- channels --

/** One stream for all the messages: answers find their requests by id. */
abstract class DuplexChannel extends McpChannel {
    final Map<String, CompletableFuture<JsonObject>> waiting = new ConcurrentHashMap<>();
    volatile IOException broken;
    private final Listener listener;

    DuplexChannel(Listener listener) {
        this.listener = listener;
    }

    @Override
    CompletableFuture<JsonObject> ask(
            JsonObject request, Map<String, String> headers, long millis) {
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        String id = request.get("id").getAsString();
        waiting.put(id, f);
        f.whenComplete((r, e) -> waiting.remove(id));
        try {
            if (broken != null) throw broken;
            tell(request);
        } catch (IOException e) {
            f.completeExceptionally(broken != null ? broken : e);
        }
        return f;
    }

    void receive(String text) {
        for (JsonObject m : McpMessages.parse(text)) {
            if (m.has("method")) {
                listener.incoming(m, this);
            } else if (m.has("id") && m.get("id").isJsonPrimitive()) {
                CompletableFuture<JsonObject> f = waiting.remove(m.get("id").getAsString());
                if (f != null) f.complete(m);
            }
        }
    }

    void fail(IOException e) {
        broken = e;
        for (CompletableFuture<JsonObject> f : List.copyOf(waiting.values()))
            f.completeExceptionally(e);
    }

    @Override
    void forget(JsonObject request) {
        waiting.remove(request.get("id").getAsString());
        JsonObject p = new JsonObject();
        p.add("requestId", request.get("id"));
        try {
            tell(McpMessages.message("notifications/cancelled", p));
        } catch (IOException ignored) {
            // nobody waits for the answer any more
        }
    }

    @Override
    boolean alive() {
        return broken == null;
    }
}
