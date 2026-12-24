// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import yuphy.engine.common.Lang;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.BiPredicate;

/** What both transports over HTTP have in common. */
final class McpHttp {
    static final int MAX_BODY = 32 * 1024 * 1024;

    private final McpContext context;

    McpHttp(McpContext context) {
        this.context = context;
    }

    URI address() {
        return URI.create(context.expand(context.server().url()));
    }

    HttpClient client() {
        return context.host().httpClient();
    }

    HttpRequest.Builder post(URI uri, String body, long millis) {
        HttpRequest.Builder b =
                HttpRequest.newBuilder(uri)
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json, text/event-stream")
                        .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (millis > 0) b.timeout(Duration.ofMillis(millis));
        addHeaders(b);
        return b;
    }

    HttpRefusal refused(int status, String body) {
        String m = "";
        int code = 0;
        JsonElement data = null;
        try {
            JsonObject e =
                    McpMessages.object(JsonParser.parseString(body).getAsJsonObject(), "error");
            m = McpMessages.text(e, "message");
            code = McpMessages.code(e);
            data = e.get("data");
        } catch (RuntimeException ignored) {
            // the body is not JSON: the status tells enough
        }
        String what =
                status == 401 || status == 403
                        ? Lang.t("the server refuses access (", "сервер не пускает (")
                                + status
                                + Lang.t(
                                        "): a token is needed in headers. If it only allows a login"
                                                + " in the browser, ",
                                        "): нужен токен в headers. Если вход только через браузер,"
                                                + " ")
                                + Lang.t(
                                        "connect it through mcp-remote: \"command\": \"npx\","
                                                + " \"args\": [\"-y\", \"mcp-remote\", \"",
                                        "подключите сервер через mcp-remote: \"command\": \"npx\","
                                                + " \"args\": [\"-y\", \"mcp-remote\", \"")
                                + context.server().url()
                                + "\"]"
                        : status / 100 == 3
                                ? Lang.t("the server has moved (", "сервер переехал (")
                                        + status
                                        + Lang.t(
                                                "): give its new address", "): укажите новый адрес")
                                : "HTTP " + status + (m.isEmpty() ? "" : ": " + m);
        return new HttpRefusal(status, what, code, data);
    }

    /** Headers from the settings, usually a token. */
    void addHeaders(HttpRequest.Builder b) {
        context.server()
                .headers()
                .forEach((k, v) -> {
                    try {
                        b.setHeader(k, v);
                    } catch (IllegalArgumentException e) {
                        context.log("header " + k + " is not allowed");
                    }
                });
    }

    /** Reads events until {@code each} returns false. */
    static void events(InputStream in, BiPredicate<String, String> each) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder data = new StringBuilder();
        String name = "message";
        for (String l; (l = r.readLine()) != null; ) {
            if (l.isEmpty()) {
                if (data.length() > 0 && !each.test(name, data.substring(0, data.length() - 1)))
                    return;
                data.setLength(0);
                name = "message";
            } else if (l.startsWith("data:")) {
                data.append(l, l.startsWith("data: ") ? 6 : 5, l.length()).append('\n');
                if (data.length() > MAX_BODY)
                    throw new McpException(
                            Lang.t("the answer is too big", "слишком большой ответ"));
            } else if (l.startsWith("event:")) {
                name = l.substring(6).trim();
            }
        }
        if (data.length() > 0) each.test(name, data.substring(0, data.length() - 1));
    }

    static void closeQuietly(InputStream in) {
        if (in == null) return;
        try {
            in.close();
        } catch (IOException ignored) {
            // the answer has been read or is not needed
        }
    }
}
