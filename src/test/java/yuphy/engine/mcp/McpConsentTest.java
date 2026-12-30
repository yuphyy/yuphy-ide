// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import yuphy.engine.api.Access;
import yuphy.engine.testing.FakeMcp;
import yuphy.engine.testing.Lab;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class McpConsentTest {
    private McpConsentTest() {}

    public static void run() {
        pollTests();
        test(
                "MCP: consent is private to one chat and not restored from history",
                () -> {
                    try (Lab l = new Lab()) {
                        l.host.mcp = "{\"shop\":" + FakeMcp.settings("modern", "") + "}";
                        l.access("ask");
                        l.answer = "always";
                        find(l);
                        var offer = l.agent.servers().offers().getFirst();
                        var own = l.mcp.grants(l.project(), l.chat(), Access.ASK);
                        var other =
                                l.mcp.grants(
                                        l.project(), l.chat().resolveSibling("second"), Access.ASK);
                        check(
                                own.permits(offer, Access.ASK) && !other.permits(offer, Access.ASK),
                                "mixed consent");
                        l.mcp.revoke(l.project().key(), l.chat().resolveSibling("second"));
                        check(own.current() && !other.current(), "unrelated chat was reset");
                        String history = Files.readString(l.chat().resolve(".agent/history.json"));
                        check(
                                !history.contains(offer.generation()),
                                "temporary consent saved to disk");
                        l.mcp.close();
                        l.answer = "no";
                        find(l);
                        same(l.asked.size(), 2);
                        check(l.api.sent(1).contains("did not allow"), "reopened");
                    }
                });
        test(
                "MCP: returning to ASK does not restore an expired consent",
                () -> {
                    try (Lab l = new Lab()) {
                        l.host.mcp = "{\"shop\":" + FakeMcp.settings("modern", "") + "}";
                        l.access("ask");
                        l.answer = "always";
                        find(l);
                        l.answer = "no";
                        find(l);
                        same(l.asked.size(), 1);
                        check(l.api.sent(1).contains("найдено"), "grant lost between messages");
                        l.access("read");
                        l.api.then(text("ok"));
                        l.ask("Read");
                        l.access("ask");
                        find(l);
                        same(l.asked.size(), 2);
                        check(l.api.sent(1).contains("did not allow"), "the old grant was reused");
                    }
                });
        test(
                "MCP: an expired HTTP session needs a fresh list and consent before dispatch",
                () -> {
                    try (Lab l = new Lab();
                            Clock clock = new Clock()) {
                        clock.connect(l);
                        l.access("ask");
                        l.answer = "always";
                        now(l);
                        same(l.asked.size(), 1);
                        same(l.api.sent(1), "noon");
                        clock.session = "s2";
                        l.answer = "no";
                        now(l);
                        same(l.asked.size(), 2);
                        check(clock.log.contains("tools/list s2"), "no new list");
                        check(!clock.log.contains("tools/call s2"), "dispatched before consent");
                        check(l.api.sent(1).contains("did not allow"), "did not respect refusal");
                        l.answer = "yes";
                        now(l);
                        same(l.asked.size(), 3);
                        same(l.api.sent(1), "noon");
                        same(clock.log.stream().filter("tools/call s2"::equals).count(), 1L);
                    }
                });
        test(
                "MCP: a new schema cannot receive old arguments even with FULL",
                () -> {
                    try (Lab l = new Lab();
                            Clock clock = new Clock()) {
                        clock.connect(l);
                        l.access("full");
                        now(l);
                        same(l.api.sent(1), "noon");
                        clock.changed = true;
                        clock.session = "s2";
                        now(l);
                        check(!clock.log.contains("tools/call s2"), "the schema changed");
                        check(clock.log.contains("tools/list s2"), "the list was not checked");
                    }
                });
    }

    private static void pollTests() {
        test(
                "MCP: revocation during a deferred result prevents polling",
                () -> {
                    try (Lab l = new Lab();
                            Clock clock = new Clock()) {
                        clock.connect(l);
                        l.access("ask");
                        l.answer = "always";
                        clock.defer = () -> l.mcp.revoke(l.project().key(), l.chat());
                        now(l);
                        same(clock.log.stream().filter("tools/call s1"::equals).count(), 1L);
                        check(!l.api.sent(1).equals("noon"), "continued after revocation");
                    }
                });
        test(
                "MCP: even an identical refreshed list needs a new decision",
                () -> {
                    try (Lab l = new Lab();
                            Clock clock = new Clock()) {
                        clock.connect(l);
                        l.access("ask");
                        l.answer = "always";
                        now(l);
                        var old = l.agent.servers().offers().getFirst();
                        clock.relist = true;
                        l.answer = "no";
                        now(l);
                        same(l.asked.size(), 2);
                        same(clock.log.stream().filter("tools/list s1"::equals).count(), 2L);
                        same(clock.log.stream().filter("tools/call s1"::equals).count(), 2L);
                        check(l.api.sent(1).contains("did not allow"), "unconfirmed retry");
                        // A delayed approval from a concurrent chat cannot authorize a new
                        // generation.
                        var grants = l.mcp.grants(l.project(), l.chat(), Access.ASK);
                        grants.remember(old, Access.ASK);
                        now(l);
                        same(l.asked.size(), 3);
                        same(clock.log.stream().filter("tools/call s1"::equals).count(), 2L);
                    }
                });
    }

    private static void find(Lab l) throws Exception {
        l.api.then(calls("mcp__shop__find", "{}"), text("ok"));
        l.ask("Find");
    }

    private static void now(Lab l) throws Exception {
        l.api.then(calls("mcp__clock__now", "{}"), text("ok"));
        l.ask("Time?");
    }

    private static final class Clock implements AutoCloseable {
        private final List<String> log = new CopyOnWriteArrayList<>();
        private volatile String session = "s1";
        private volatile boolean changed;
        private volatile boolean relist;
        private volatile Runnable defer;
        private final HttpServer server;

        Clock() throws IOException {
            server =
                    HttpServer.create(
                            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 16);
            server.createContext("/mcp", this::handle);
            server.start();
        }

        void connect(Lab l) {
            l.host.mcp =
                    "{\"clock\":{\"url\":\"http://127.0.0.1:"
                            + server.getAddress().getPort()
                            + "/mcp\"}}";
        }

        private void handle(HttpExchange exchange) throws IOException {
            try (exchange) {
                if (!exchange.getRequestMethod().equals("POST")) {
                    status(exchange, 200, "{}");
                    return;
                }
                var request =
                        JsonParser.parseString(
                                        new String(
                                                exchange.getRequestBody().readAllBytes(),
                                                StandardCharsets.UTF_8))
                                .getAsJsonObject();
                String method = request.get("method").getAsString();
                String id = exchange.getRequestHeaders().getFirst("Mcp-Session-Id");
                log.add(method + " " + id);
                String result;
                if (method.equals("server/discover")) {
                    status(exchange, 400, "{}");
                    return;
                } else if (method.equals("initialize")) {
                    exchange.getResponseHeaders().set("Mcp-Session-Id", session);
                    result = "{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{}}";
                } else if (!session.equals(id)) {
                    status(exchange, 404, "{}");
                    return;
                } else if (method.equals("tools/list")) {
                    String schema = changed ? "{\"required\":[\"zone\"]}" : "{}";
                    result = "{\"tools\":[{\"name\":\"now\",\"inputSchema\":" + schema + "}]}";
                } else if (method.equals("tools/call") && defer != null) {
                    defer.run();
                    defer = null;
                    result = "{\"resultType\":\"input_required\",\"requestState\":\"later\"}";
                } else if (method.equals("tools/call") && relist) {
                    relist = false;
                    status(
                            exchange,
                            400,
                            "{\"error\":{\"code\":-32020,\"message\":\"HEADER_MISMATCH\"}}");
                    return;
                } else if (method.equals("tools/call")) {
                    result = "{\"content\":[{\"type\":\"text\",\"text\":\"noon\"}]}";
                } else {
                    status(exchange, 202, "{}");
                    return;
                }
                status(
                        exchange,
                        200,
                        "{\"jsonrpc\":\"2.0\",\"id\":"
                                + request.get("id")
                                + ",\"result\":"
                                + result
                                + "}");
            }
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
