// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** A remote server: every message is a POST request, the answer is JSON or a stream of events. */
final class HttpChannel extends McpChannel {
    /** Greets the server again when it has forgotten the session. */
    interface Renewal {
        void run(McpChannel channel) throws IOException;
    }

    private final McpContext context;
    private final McpHttp http;
    private final Listener listener;
    private final Renewal renewal;
    private final URI uri;
    private final Map<String, InputStream> open = new ConcurrentHashMap<>();
    private volatile boolean modern = true;
    private volatile String version = McpSession.MODERN;
    private volatile String session;

    HttpChannel(McpContext context, Listener listener, Renewal renewal) {
        this.context = context;
        this.http = new McpHttp(context);
        this.listener = listener;
        this.renewal = renewal;
        this.uri = http.address();
    }

    @Override
    void agreed(String version, boolean modern) {
        this.version = version;
        this.modern = modern;
    }

    @Override
    CompletableFuture<JsonObject> ask(
            JsonObject request, Map<String, String> headers, long millis) {
        if (!context.current())
            return CompletableFuture.failedFuture(new McpException(McpOffers.changed()));
        CompletableFuture<JsonObject> f = new CompletableFuture<>();
        HttpRequest.Builder b = message(request, millis);
        headers.forEach(b::setHeader);
        String id = request.get("id").getAsString();
        CompletableFuture<HttpResponse<InputStream>> sent =
                http.client().sendAsync(b.build(), HttpResponse.BodyHandlers.ofInputStream());
        f.whenComplete((r, e) -> {
            sent.cancel(true);
            McpHttp.closeQuietly(open.remove(id));
        });
        context.start(
                id,
                () -> {
                    try {
                        HttpResponse<InputStream> resp = sent.get();
                        try (InputStream in = resp.body()) {
                            open.put(id, in);
                            if (f.isDone()) return;
                            f.complete(read(resp, in, id, request));
                        }
                    } catch (ExecutionException e) {
                        Throwable c = e.getCause();
                        f.completeExceptionally(
                                new McpException(
                                        Lang.t("no connection to ", "нет связи с ")
                                                + uri.getHost()
                                                + ": "
                                                + McpMessages.reason(c)));
                    } catch (IOException | RuntimeException | InterruptedException e) {
                        f.completeExceptionally(
                                e instanceof McpException
                                        ? e
                                        : new McpException(
                                                Lang.t(
                                                                "the server's answer broke off: ",
                                                                "ответ сервера оборвался: ")
                                                        + e.getMessage()));
                    }
                });
        return f;
    }

    private HttpRequest.Builder message(JsonObject message, long millis) {
        HttpRequest.Builder b = http.post(uri, message.toString(), millis);
        if (modern) b.setHeader("MCP-Protocol-Version", McpSession.MODERN);
        else if (!McpMessages.text(message, "method").equals("initialize")) {
            b.setHeader("MCP-Protocol-Version", version);
            if (session != null) b.setHeader("Mcp-Session-Id", session);
        }
        return b;
    }

    private JsonObject read(
            HttpResponse<InputStream> resp, InputStream in, String id, JsonObject request)
            throws IOException {
        int status = resp.statusCode();
        if (status / 100 != 2) {
            String body = new String(in.readNBytes(64 * 1024), StandardCharsets.UTF_8);
            if (status == 404
                    && !modern
                    && session != null) { // the session is over: the call goes to a new one
                session = null;
                String original = version;
                renewal.run(this);
                if (!version.equals(original)) throw new McpException(McpOffers.changed());
                return answer(request, Map.of(), context.server().timeout() * 1000L);
            }
            throw http.refused(status, body);
        }
        if (!modern && McpMessages.text(request, "method").equals("initialize"))
            session = resp.headers().firstValue("Mcp-Session-Id").orElse(null);
        String type = resp.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
        JsonObject[] found = {null};
        if (type.startsWith("text/event-stream")) {
            McpHttp.events(
                    in,
                    (name, data) -> {
                        take(data, id, found);
                        return found[0] == null;
                    });
        } else {
            take(new String(in.readNBytes(McpHttp.MAX_BODY), StandardCharsets.UTF_8), id, found);
        }
        if (found[0] == null)
            throw new HttpRefusal(
                    200,
                    Lang.t(
                            "the answer has no MCP message: check the address",
                            "в ответе нет сообщения MCP: проверьте адрес"),
                    0,
                    null);
        return found[0];
    }

    private void take(String text, String id, JsonObject[] found) {
        for (JsonObject m : McpMessages.parse(text)) {
            if (m.has("method")) {
                listener.incoming(m, this);
            } else if (m.has("result") || m.has("error")) {
                JsonElement answered = m.has("id") ? m.get("id") : JsonNull.INSTANCE;
                if (answered.isJsonNull() || answered.getAsString().equals(id)) found[0] = m;
            }
        }
    }

    @Override
    void tell(JsonObject message) throws IOException {
        if (modern) return; // the new protocol has no such messages over HTTP
        try { // the next request must come after it
            http.client()
                    .sendAsync(
                            message(message, 15_000).build(),
                            HttpResponse.BodyHandlers.discarding())
                    .get(15, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException ignored) {
            // the next request will tell what is wrong
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    void forget(JsonObject request) {
        McpHttp.closeQuietly(
                open.remove(request.get("id").getAsString())); // a closed stream cancels the call
    }

    @Override
    boolean alive() {
        return true;
    }

    @Override
    void close() {
        for (InputStream in : open.values()) McpHttp.closeQuietly(in);
        if (session == null) return;
        HttpRequest.Builder b =
                HttpRequest.newBuilder(uri)
                        .DELETE()
                        .timeout(Duration.ofSeconds(5))
                        .header("Mcp-Session-Id", session)
                        .header("MCP-Protocol-Version", version);
        http.addHeaders(b);
        session = null;
        http.client().sendAsync(b.build(), HttpResponse.BodyHandlers.discarding());
    }
}
