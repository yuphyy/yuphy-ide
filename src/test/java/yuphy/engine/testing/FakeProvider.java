// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.testing;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import yuphy.engine.common.Json;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** An OpenAI-compatible provider that answers with prepared replies, one per request. */
public final class FakeProvider implements AutoCloseable {
    public interface Answer {
        void send(HttpExchange ex, JsonObject request) throws IOException;
    }

    public final HttpServer server;
    public final List<JsonObject> requests = new CopyOnWriteArrayList<>();
    public final List<com.sun.net.httpserver.Headers> headers = new CopyOnWriteArrayList<>();
    private final Deque<Answer> script = new ArrayDeque<>();

    /** Used when the script is over. */
    public volatile Answer fallback =
            (ex, r) -> status(ex, 500, "{\"error\":{\"message\":\"script is over\"}}");

    public FakeProvider(int port) throws IOException {
        this(port, "/v1/chat/completions");
    }

    public FakeProvider(int port, String expectedPath) throws IOException {
        server =
                HttpServer.create(
                        new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 16);
        server.setExecutor(
                Executors.newCachedThreadPool(r -> {
                    Thread t = new Thread(r);
                    t.setDaemon(true);
                    return t;
                }));
        server.createContext(
                "/",
                ex -> {
                    try (ex) {
                        String path = ex.getRequestURI().getPath();
                        if (path.endsWith("/models")) {
                            status(
                                    ex,
                                    200,
                                    "{\"data\":[{\"id\":\"b-model\"},{\"id\":\"gpt://folder/a-model/latest\"}]}");
                            return;
                        }
                        if (!path.equals(expectedPath)) {
                            status(ex, 404, "<html><body>Not Found</body></html>");
                            return;
                        }
                        JsonObject req =
                                JsonParser.parseString(
                                                new String(
                                                        ex.getRequestBody().readAllBytes(),
                                                        StandardCharsets.UTF_8))
                                        .getAsJsonObject();
                        requests.add(req);
                        headers.add(ex.getRequestHeaders());
                        Answer a;
                        synchronized (script) {
                            a = script.isEmpty() ? fallback : script.removeFirst();
                        }
                        a.send(ex, req);
                    } catch (IOException ignored) {
                        // the client has gone
                    }
                });
        server.start();
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    public FakeProvider then(Answer... answers) {
        synchronized (script) {
            script.addAll(List.of(answers));
        }
        return this;
    }

    public JsonObject last() {
        return requests.get(requests.size() - 1);
    }

    @Override
    public void close() {
        server.stop(0);
    }

    // ------------------------------------------------------------- replies --

    public static void status(HttpExchange ex, int code, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders()
                .set("Content-Type", body.startsWith("{") ? "application/json" : "text/html");
        ex.sendResponseHeaders(code, b.length);
        ex.getResponseBody().write(b);
    }

    public static Answer error(int code, String message) {
        return (ex, r) -> status(ex, code, "{\"error\":{\"message\":\"" + message + "\"}}");
    }

    /** Sends the given chunks (the inside of "choices[0]") as a stream that ends with [DONE]. */
    public static Answer chunks(String... choices) {
        return (ex, r) -> {
            OutputStream out = open(ex);
            for (String c : choices) event(out, "{\"choices\":[" + c + "]}");
            event(
                    out,
                    "{\"choices\":[],\"usage\":{\"prompt_tokens\":1200,\"completion_tokens\":34}}");
            event(out, "[DONE]");
        };
    }

    public static OutputStream open(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().set("Content-Type", "text/event-stream");
        ex.sendResponseHeaders(200, 0);
        return ex.getResponseBody();
    }

    public static void event(OutputStream out, String data) throws IOException {
        out.write(("data: " + data + "\n\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static String q(String s) {
        return Json.GSON.toJson(s);
    }

    /** A streamed text in several pieces. */
    public static Answer text(String s) {
        int half = s.length() / 2;
        return chunks(
                "{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"\"}}",
                "{\"index\":0,\"delta\":{\"content\":" + q(s.substring(0, half)) + "}}",
                "{\"index\":0,\"delta\":{\"content\":" + q(s.substring(half)) + "}}",
                "{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}");
    }

    /** Streamed tool calls: name, arguments, name, arguments… Arguments come in pieces. */
    public static Answer calls(String... nameArgs) {
        return say("", nameArgs);
    }

    public static Answer say(String text, String... nameArgs) {
        String[] c = new String[nameArgs.length / 2 * 3 + 2];
        int n = 0;
        c[n++] =
                "{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":"
                        + (text.isEmpty() ? "null" : q(text))
                        + "}}";
        for (int i = 0; i + 1 < nameArgs.length; i += 2) {
            String args = nameArgs[i + 1];
            int half = args.length() / 2, idx = i / 2;
            c[n++] =
                    "{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":"
                            + idx
                            + ",\"id\":\"call_"
                            + Math.abs(args.hashCode())
                            + "_"
                            + idx
                            + "_"
                            + System.nanoTime()
                            + "\",\"type\":\"function\",\"function\":{\"name\":\""
                            + nameArgs[i]
                            + "\",\"arguments\":\"\"}}]}}";
            c[n++] =
                    "{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":"
                            + idx
                            + ",\"function\":{\"arguments\":"
                            + q(args.substring(0, half))
                            + "}}]}}";
            c[n++] =
                    "{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":"
                            + idx
                            + ",\"function\":{\"arguments\":"
                            + q(args.substring(half))
                            + "}}]}}";
        }
        c[n] = "{\"index\":0,\"delta\":{},\"finish_reason\":\"tool_calls\"}";
        return chunks(c);
    }

    public static String args(Object... kv) {
        JsonObject o = new JsonObject();
        for (int i = 0; i < kv.length; i += 2) {
            Object v = kv[i + 1];
            if (v instanceof Number n) o.addProperty((String) kv[i], n);
            else if (v instanceof Boolean b) o.addProperty((String) kv[i], b);
            else if (v instanceof JsonArray a) o.add((String) kv[i], a);
            else o.addProperty((String) kv[i], String.valueOf(v));
        }
        return Json.GSON.toJson(o);
    }

    /** Content of the n-th message from the end of the last request. */
    public String sent(int fromEnd) {
        JsonArray m = last().getAsJsonArray("messages");
        JsonObject o = m.get(m.size() - fromEnd).getAsJsonObject();
        return o.get("content").isJsonNull()
                ? null
                : o.get("content").isJsonPrimitive()
                        ? o.get("content").getAsString()
                        : o.get("content").toString();
    }
}
