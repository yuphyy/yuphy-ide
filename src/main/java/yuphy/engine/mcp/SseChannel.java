// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** The transport of 2024-11-05: answers come through one long GET request. */
final class SseChannel extends DuplexChannel {
    static boolean sameOrigin(URI from, URI to) {
        return from.getScheme().equalsIgnoreCase(to.getScheme())
                && from.getHost() != null
                && from.getHost().equalsIgnoreCase(to.getHost())
                && from.getPort() == to.getPort()
                && to.getRawUserInfo() == null
                && to.getFragment() == null;
    }

    private final CompletableFuture<URI> endpoint = new CompletableFuture<>();
    private final McpHttp http;
    private volatile InputStream in;
    private volatile boolean closed;

    SseChannel(McpContext context, Listener listener, long millis) throws IOException {
        super(listener);
        http = new McpHttp(context);
        URI uri = http.address();
        HttpRequest.Builder b =
                HttpRequest.newBuilder(uri).header("Accept", "text/event-stream").GET();
        http.addHeaders(b);
        context.start(
                "events",
                () -> {
                    try {
                        HttpResponse<InputStream> resp =
                                http.client()
                                        .send(b.build(), HttpResponse.BodyHandlers.ofInputStream());
                        in = resp.body();
                        if (resp.statusCode() / 100 != 2)
                            throw http.refused(
                                    resp.statusCode(),
                                    new String(in.readNBytes(4096), StandardCharsets.UTF_8));
                        McpHttp.events(
                                in,
                                (name, data) -> {
                                    if (name.equals("endpoint")) {
                                        URI to = uri.resolve(data.trim());
                                        // the token must not go to another host
                                        if (sameOrigin(uri, to)) endpoint.complete(to);
                                        else
                                            endpoint.completeExceptionally(
                                                    new McpException(
                                                            Lang.t(
                                                                    "The server requested a"
                                                                            + " different address.",
                                                                    "Сервер запросил другой"
                                                                            + " адрес.")));
                                    } else {
                                        receive(data);
                                    }
                                    return !closed;
                                });
                        fail(
                                new McpException(
                                        Lang.t(
                                                "the server closed the connection",
                                                "сервер закрыл соединение")));
                    } catch (IOException | RuntimeException e) {
                        fail(
                                e instanceof McpException m
                                        ? m
                                        : new McpException(
                                                Lang.t("no connection to ", "нет связи с ")
                                                        + uri.getHost()
                                                        + ": "
                                                        + e.getMessage()));
                    } catch (InterruptedException ignored) {
                        fail(new McpException(Lang.t("interrupted", "прервано")));
                    } finally {
                        endpoint.completeExceptionally(
                                broken == null
                                        ? new McpException(
                                                Lang.t(
                                                        "the server closed the connection",
                                                        "сервер закрыл соединение"))
                                        : broken);
                        McpHttp.closeQuietly(in);
                    }
                });
        try {
            endpoint.get(Math.min(millis, 30_000), TimeUnit.MILLISECONDS);
        } catch (ExecutionException e) {
            close();
            throw e.getCause() instanceof IOException x
                    ? x
                    : new McpException(e.getCause().getMessage());
        } catch (TimeoutException | InterruptedException e) {
            close();
            throw McpMessages.late("");
        }
    }

    @Override
    void tell(JsonObject message) throws IOException {
        http.client()
                .sendAsync(
                        http.post(endpoint.join(), message.toString(), 30_000).build(),
                        HttpResponse.BodyHandlers.ofString())
                .whenComplete((r, e) -> {
                    if (e == null && r.statusCode() / 100 == 2 || !message.has("id")) return;
                    CompletableFuture<JsonObject> f =
                            waiting.remove(message.get("id").getAsString());
                    if (f != null)
                        f.completeExceptionally(
                                e != null
                                        ? new McpException(
                                                Lang.t("no connection: ", "нет связи: ")
                                                        + e.getMessage())
                                        : http.refused(r.statusCode(), r.body()));
                });
    }

    @Override
    void close() {
        closed = true;
        McpHttp.closeQuietly(in);
    }
}
