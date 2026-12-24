// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import yuphy.engine.common.Cancel;
import yuphy.engine.process.ProgramFinder;
import yuphy.engine.testing.FakeMcp;
import yuphy.engine.testing.Lab;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;

/** MCP servers of the old and the new protocol. */
public final class McpTest {
    private McpTest() {}

    public static void run() {
        test(
                "MCP: settings",
                () -> {
                    Map<String, String> env = Map.of("TOKEN", "t$1", "PATH", "/x");
                    var s =
                            McpConfig.parse(
                                    """
                                    { // as in other programs
                                      "mcpServers": {
                                        "a": {"command": "npx", "args": ["-y", "pkg", "${workspaceFolder}"], "env": {"KEY": "${TOKEN}", "MODE": "${env:MODE:-test}"}, "alwaysAllow": ["x"], "disabledTools": ["y"], "timeout": 60000},
                                        "b": {"url": "https://host/sse", "headers": {"Authorization": "Bearer ${TOKEN}"}},
                                        "c": {"command": "uvx some-server --flag", "disabled": true, "env": {"NO": "${MISSING}"}}
                                      }
                                    }\
                                    """,
                                    env);
                    same(
                            s.size()
                                    + ""
                                    + s.get(0).command()
                                    + s.get(0).env()
                                    + s.get(0).timeout()
                                    + s.get(0).allowed()
                                    + s.get(0).disabledTools(),
                            "3[npx, -y, pkg, ${workspaceFolder}]{KEY=t$1, MODE=test}60[x][y]");
                    same(
                            s.get(1).headers()
                                    + ""
                                    + s.get(1).sse()
                                    + s.get(2).enabled()
                                    + s.get(2).command(),
                            "{Authorization=Bearer t$1}truefalse[uvx, some-server, --flag]");
                    same(
                            McpConfig.parse(
                                                    "{\"servers\": {\"x\": {\"type\": \"http\","
                                                        + " \"url\": \"http://127.0.0.1:1/mcp\"}}}",
                                                    env)
                                            .get(0)
                                            .name()
                                    + McpConfig.parse("{\"x\": {\"command\": \"a\"}}", env).size()
                                    + McpConfig.parse("  ", env).size(),
                            "x10");
                    for (String bad :
                            List.of(
                                    "{",
                                    "[]",
                                    "{\"mcpServers\": []}",
                                    "{\"x\": 1}",
                                    "{\"x\": {}}",
                                    "{\"x\": {\"url\": \"ftp://a\"}}",
                                    "{\"x\": {\"command\": \"a\", \"args\": \"b\"}}",
                                    "{\"x\": {\"command\": \"${NOPE}\"}}")) {
                        try {
                            McpConfig.parse(bad, env);
                            throw new AssertionError("accepted " + bad);
                        } catch (IllegalArgumentException expected) {
                            check(
                                    expected.getMessage().matches("(?s).*[а-я].*"),
                                    expected.getMessage());
                        }
                    }
                    Path bin = Files.createDirectories(TMP.resolve("bin")),
                            exe = Files.writeString(bin.resolve("npx.cmd"), "x");
                    Files.writeString(bin.resolve("npx"), "#!/bin/sh");
                    Map<String, String> win =
                            Map.of("Path", "C:none;\"" + bin + "\"", "PATHEXT", ".EXE;.CMD");
                    same(ProgramFinder.find("npx", win, TMP, true), exe.toString());
                    same(ProgramFinder.find("npx.cmd", win, TMP, true), exe.toString());
                    same(ProgramFinder.find("bin/npx", win, TMP, true), exe.toString());
                    check(ProgramFinder.find("nothing", win, TMP, true) == null, "found nothing");
                    Map<String, String> spoiled = Map.of("PATH", "C:no\0ne;" + bin);
                    same(ProgramFinder.find("npx", spoiled, TMP, true), exe.toString());
                    Set<String> used = new HashSet<>();
                    same(
                            OfferCollector.function("мой сервер", "delete order", used),
                            "mcp_____delete_order");
                    check(
                            !OfferCollector.function("другой", "delete order", used)
                                    .equals("mcp_____delete_order"),
                            "the same name twice");
                    String l = OfferCollector.function("server", "x".repeat(100), used);
                    check(l.length() == 64 && l.matches("[A-Za-z0-9_-]+"), l);
                    same(
                            ToolHeaders.encode("us-west1")
                                    + ToolHeaders.encode("Hello, 世界")
                                    + ToolHeaders.encode(" padded ")
                                    + ToolHeaders.encode("=?base64?literal?="),
                            "us-west1=?base64?SGVsbG8sIOS4lueVjA==?==?base64?IHBhZGRlZCA=?==?base64?PT9iYXNlNjQ/bGl0ZXJhbD89?=");
                });

        test(
                "MCP: servers of every age",
                () -> {
                    for (String mode : List.of("modern", "old", "strict", "silent")) {
                        try (Lab l = new Lab()) {
                            l.host.mcp =
                                    "{\"mcpServers\": {\"shop\": "
                                            + FakeMcp.settings(mode, "")
                                            + "}}";
                            l.api.then(calls("mcp__shop__find", args("q", "42")), text("Есть"));
                            l.ask("Найди заказ");
                            same(l.shown(), "Есть");
                            same(l.api.sent(1), "найдено: {\"q\":\"42\"}");
                            same(
                                    l.servers().status().get(0).version(),
                                    mode.equals("modern") ? "2026-07-28" : "2025-06-18");
                            check(
                                    !mode.equals("modern")
                                            || l.api.sent(4).contains("Use find for orders."),
                                    "instructions");
                            check(
                                    l.api.last()
                                                    .get("tools")
                                                    .toString()
                                                    .contains("mcp__shop__delete_order")
                                            && !l.api.last()
                                                    .get("tools")
                                                    .toString()
                                                    .contains("$schema"),
                                    "tools");
                        }
                    }
                });

        test(
                "MCP: permissions",
                () -> {
                    try (Lab l = new Lab()) {
                        l.host.mcp =
                                "{\"mcpServers\": {\"shop\": "
                                        + FakeMcp.settings(
                                                "modern",
                                                ", \"alwaysAllow\": [\"picture\"],"
                                                        + " \"disabledTools\": [\"exit\"]")
                                        + "}}";
                        l.access("ask");
                        l.answer = "no";
                        l.api.then(calls("mcp__shop__delete_order", args("id", 7)), text("Хорошо"));
                        l.ask("Удали");
                        check(
                                l.api.sent(1).contains("did not allow") && l.asked.size() == 1,
                                l.api.sent(1));
                        JsonObject q = l.asked.get(0);
                        same(
                                q.get("kind").getAsString()
                                        + "|"
                                        + q.get("target").getAsString()
                                        + "|"
                                        + q.get("description").getAsString()
                                        + "|"
                                        + q.get("args").getAsString().replaceAll("\\s", ""),
                                "mcp|shop: delete order|Deletes an order|{\"id\":7}");
                        check(
                                !l.api.last().get("tools").toString().contains("mcp__shop__exit"),
                                "a disabled tool");

                        l.answer = "always";
                        l.api.then(
                                calls("mcp__shop__delete_order", args("id", 7)),
                                calls("mcp__shop__delete_order", args("id", 8)),
                                calls("mcp__shop__picture", "{}"),
                                text("Всё"));
                        l.ask("Удали два");
                        same(
                                l.asked.size(),
                                2); // the second call and the picture needed no question
                        check(
                                l.api.sent(5).equals("нет прав: {\"id\":7}")
                                        && l.api.sent(1)
                                                .startsWith("file:///a.txt\n[an image, saved to "),
                                l.api.sent(1));
                        check(
                                l.any(
                                        "step",
                                        e ->
                                                e.get("state").getAsString().equals("err")
                                                        && e.get("detail")
                                                                .getAsString()
                                                                .contains("нет прав")),
                                "an error of the tool is shown");

                        l.api.then(calls("mcp__shop__find", args("q", "1")), text("ок"));
                        l.ask("Найди");
                        same(l.asked.size(), 3); // another tool: another question

                        l.access("read");
                        l.api.then(text("ок"));
                        l.ask("Что есть?");
                        String t = l.api.last().get("tools").toString();
                        check(
                                t.contains("mcp__shop__find") && !t.contains("delete_order"),
                                "only reading");
                        l.access("full");
                        l.api.then(calls("mcp__shop__find", args("q", "1")), text("ок"));
                        l.ask("Найди");
                        same(l.asked.size(), 3);
                    }
                });

        test(
                "MCP: failures, new settings, stop, /mcp",
                () -> {
                    try (Lab l = new Lab()) {
                        l.access("full");
                        l.host.mcp =
                                "{\"mcpServers\": {\"shop\": "
                                        + FakeMcp.settings("old", ", \"timeout\": 1")
                                        + ", \"none\": {\"command\": \"no-such-program\"}, \"off\":"
                                        + " {\"command\": \"x\", \"disabled\": true}}}";
                        l.api.then(calls("mcp__shop__wait", "{}"), text("ок"));
                        l.ask("Жди");
                        check(l.api.sent(1).contains("did not answer in 1 s"), l.api.sent(1));
                        check(
                                l.any(
                                        "notice",
                                        e ->
                                                e.get("text")
                                                        .getAsString()
                                                        .contains(
                                                                "«none» не подключился: программа"
                                                                        + " «no-such-program» не"
                                                                        + " найдена")),
                                "notice");
                        l.ask("", "mcp");
                        check(
                                l.shown().contains("**shop** — подключён, инструментов: 5")
                                        && l.shown().contains("`delete order`")
                                        && l.shown().contains("**none** — не подключился")
                                        && l.shown().contains("**off** — выключен"),
                                l.shown());
                        check(!l.any("notice", e -> true), "the notice is not repeated");

                        l.api.then(
                                calls("mcp__shop__exit", "{}"),
                                calls("mcp__shop__find", args("q", "1")),
                                text("ок"));
                        l.ask("Упади");
                        check(
                                l.api.sent(3).contains("(код 9)")
                                        && l.api.sent(3).contains("out of memory")
                                        && l.api.sent(1).contains("has ended"),
                                l.api.sent(3) + l.api.sent(1));
                        l.api.then(calls("mcp__shop__find", args("q", "2")), text("ок"));
                        l.ask("Найди");
                        same(l.api.sent(1), "найдено: {\"q\":\"2\"}"); // it has been started again

                        long before =
                                l.host.calls.stream().filter(c -> c.startsWith("server ")).count();
                        l.api.then(text("ок"));
                        l.ask("Привет");
                        same(
                                l.host.calls.stream().filter(c -> c.startsWith("server ")).count(),
                                before);
                        l.host.mcp =
                                "{\"mcpServers\": {\"shop\": "
                                        + FakeMcp.settings("modern", "")
                                        + "}}";
                        l.api.then(calls("mcp__shop__find", args("q", "3")), text("ок"));
                        l.ask("Найди");
                        same(l.servers().status().get(0).version(), "2026-07-28");

                        l.api.then(calls("mcp__shop__wait", "{}"));
                        Cancel c = l.cancel;
                        new Thread(
                                        () -> {
                                            try {
                                                Thread.sleep(700);
                                            } catch (InterruptedException ignored) {
                                            }
                                            c.cancel();
                                        })
                                .start();
                        long t = System.currentTimeMillis();
                        try {
                            l.ask("Жди");
                            throw new AssertionError("not stopped");
                        } catch (Cancel.Cancelled expected) {
                        }
                        check(System.currentTimeMillis() - t < 3000, "stopped too late");
                        l.cancel = new Cancel();

                        l.host.mcp = "{oops";
                        l.api.then(text("ок"));
                        l.ask("Привет");
                        check(
                                l.any(
                                        "notice",
                                        e ->
                                                e.get("text")
                                                        .getAsString()
                                                        .startsWith("Настройки MCP не прочитаны.")),
                                "bad settings");
                        l.host.mcp = "";
                        l.ask("", "mcp");
                        check(l.shown().contains("не настроены"), l.shown());
                    }
                });

        test(
                "MCP over HTTP: sessions of the old protocol, errors, stop",
                () -> {
                    var api =
                            com.sun.net.httpserver.HttpServer.create(
                                    new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 16);
                    List<String> log = Collections.synchronizedList(new ArrayList<>());
                    String[] session = {"s1"};
                    api.setExecutor(Executors.newCachedThreadPool());
                    api.createContext(
                            "/mcp",
                            ex -> {
                                String
                                        body =
                                                new String(
                                                        ex.getRequestBody().readAllBytes(),
                                                        StandardCharsets.UTF_8),
                                        sid = ex.getRequestHeaders().getFirst("Mcp-Session-Id");
                                JsonObject m =
                                        body.isEmpty()
                                                ? new JsonObject()
                                                : JsonParser.parseString(body).getAsJsonObject();
                                String
                                        method =
                                                m.has("method")
                                                        ? m.get("method").getAsString()
                                                        : ex.getRequestMethod(),
                                        id = m.has("id") ? m.get("id").toString() : "null";
                                log.add(
                                        method
                                                + " "
                                                + sid
                                                + " "
                                                + ex.getRequestHeaders().getFirst("Authorization")
                                                + " "
                                                + ex.getRequestHeaders()
                                                        .getFirst("MCP-Protocol-Version"));
                                String out = null;
                                int code = 200;
                                if (method.equals("server/discover")) code = 400;
                                else if (method.equals("initialize")) {
                                    ex.getResponseHeaders().set("Mcp-Session-Id", session[0]);
                                    out =
                                            "{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{}}";
                                } else if (!session[0].equals(sid)) code = 404;
                                else if (method.equals("tools/list"))
                                    out =
                                            "{\"tools\":[{\"name\":\"now\",\"inputSchema\":{\"type\":\"object\"}},{\"name\":\"hang\",\"inputSchema\":{\"type\":\"object\"}}]}";
                                else if (method.equals("tools/call") && body.contains("hang")) {
                                    ex.getResponseHeaders()
                                            .set("Content-Type", "text/event-stream");
                                    ex.sendResponseHeaders(200, 0);
                                    ex.getResponseBody()
                                            .write(": wait\n\n".getBytes(StandardCharsets.UTF_8));
                                    ex.getResponseBody().flush();
                                    return;
                                } else if (method.equals("tools/call")) {
                                    ex.getResponseHeaders()
                                            .set("Content-Type", "text/event-stream");
                                    ex.sendResponseHeaders(200, 0);
                                    ex.getResponseBody()
                                            .write(
                                                    ("event: message\n"
                                                         + "data:"
                                                         + " {\"jsonrpc\":\"2.0\",\"method\":\"notifications/progress\"}\n\n"
                                                         + "data: {\"jsonrpc\":\"2.0\",\n"
                                                         + "data: \"id\":"
                                                                    + id
                                                                    + ",\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"полдень\"}]}}\n\n")
                                                            .getBytes(StandardCharsets.UTF_8));
                                    ex.close();
                                    return;
                                } else code = 202;
                                byte[] b =
                                        out == null
                                                ? new byte[0]
                                                : ("{\"jsonrpc\":\"2.0\",\"id\":"
                                                                + id
                                                                + ",\"result\":"
                                                                + out
                                                                + "}")
                                                        .getBytes(StandardCharsets.UTF_8);
                                ex.getResponseHeaders().set("Content-Type", "application/json");
                                ex.sendResponseHeaders(code, b.length == 0 ? -1 : b.length);
                                if (b.length > 0) ex.getResponseBody().write(b);
                                ex.close();
                            });
                    api.start();
                    try (Lab l = new Lab()) {
                        l.access("full");
                        l.host.mcp =
                                "{\"clock\": {\"url\": \"http://127.0.0.1:"
                                        + api.getAddress().getPort()
                                        + "/mcp\", \"headers\": {\"Authorization\": \"Bearer"
                                        + " k\"}}}";
                        l.api.then(calls("mcp__clock__now", "{}"), text("ок"));
                        l.ask("Который час?");
                        same(l.api.sent(1), "полдень");
                        same(
                                log.toString(),
                                "[server/discover null Bearer k 2026-07-28, initialize null Bearer"
                                    + " k null, notifications/initialized s1 Bearer k 2025-06-18,"
                                    + " tools/list s1 Bearer k 2025-06-18, tools/call s1 Bearer k"
                                    + " 2025-06-18]");
                        session[0] = "s2"; // the server has been restarted
                        l.api.then(calls("mcp__clock__now", "{}"), text("ок"));
                        l.ask("А теперь?");
                        same(l.api.sent(1), "полдень");
                        l.api.then(calls("mcp__clock__hang", "{}"));
                        Cancel c = l.cancel;
                        new Thread(
                                        () -> {
                                            try {
                                                Thread.sleep(500);
                                            } catch (InterruptedException ignored) {
                                            }
                                            c.cancel();
                                        })
                                .start();
                        try {
                            l.ask("Зависни");
                            throw new AssertionError("not stopped");
                        } catch (Cancel.Cancelled expected) {
                        }
                    } finally {
                        api.stop(0);
                    }
                });
    }
}
