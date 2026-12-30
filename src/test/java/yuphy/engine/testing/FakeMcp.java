// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.testing;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * A local MCP server for tests, started as a process: {@code FakeMcp <mode>}. Modes: modern (only
 * 2026-07-28), old (only "initialize"), silent (does not answer unknown methods), strict (falls
 * when the first message is not "initialize").
 */
public final class FakeMcp {
    private static final PrintStream OUT =
            new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);

    private FakeMcp() {}

    /** The settings of such a server for {@code mcpServers}. */
    public static String settings(String mode, String more) {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        return "{\"command\": "
                + q(java)
                + ", \"args\": [\"-Xshare:auto\", \"-cp\", "
                + q(System.getProperty("java.class.path"))
                + ", \""
                + FakeMcp.class.getName()
                + "\", \""
                + mode
                + "\"]"
                + more
                + "}";
    }

    private static String q(String s) {
        return new JsonPrimitive(s).toString();
    }

    public static void main(String[] a) throws Exception {
        String mode = a[0];
        BufferedReader in =
                new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        System.err.println("started " + mode);
        boolean changed = false;
        boolean first = true, ready = mode.equals("modern");
        for (String l; (l = in.readLine()) != null; first = false) {
            JsonObject m = JsonParser.parseString(l).getAsJsonObject();
            String method = m.has("method") ? m.get("method").getAsString() : "";
            if (method.equals("notifications/cancelled"))
                System.err.println("cancelled " + m.getAsJsonObject("params").get("requestId"));
            if (!m.has("id") || method.isEmpty()) continue;
            JsonObject p = m.has("params") ? m.getAsJsonObject("params") : new JsonObject();
            String id = m.get("id").toString();
            if (first && mode.equals("strict") && !method.equals("initialize")) {
                System.err.println("RuntimeError: not initialized");
                System.exit(1);
            }
            boolean meta =
                    p.has("_meta")
                            && p.getAsJsonObject("_meta")
                                    .has("io.modelcontextprotocol/protocolVersion");
            if (mode.equals("modern")) {
                if (!meta) {
                    error(
                            id,
                            -32022,
                            "Unsupported protocol version",
                            "{\"supported\":[\"2026-07-28\"]}");
                    continue;
                }
                if (method.equals("server/discover")) {
                    result(
                            id,
                            "{\"resultType\":\"complete\",\"supportedVersions\":[\"2026-07-28\"],\"capabilities\":{\"tools\":{}},\"instructions\":\"Use"
                                + " find for orders.\"}");
                    continue;
                }
            } else if (method.equals("initialize")) {
                ready = true;
                OUT.println("{\"jsonrpc\":\"2.0\",\"id\":\"s1\",\"method\":\"ping\"}");
                result(
                        id,
                        "{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{\"tools\":{}},\"serverInfo\":{\"name\":\"fake\",\"version\":\"1\"}}");
                continue;
            }
            if (!ready) {
                if (!mode.equals("silent")) error(id, -32601, "Method not found", null);
                continue;
            }
            switch (method) {
                case "tools/list" -> {
                    if (!p.has("cursor")) {
                        result(
                                id,
                                "{\"tools\":["
                                        + tool(
                                                "find",
                                                changed ? "Updates an order" : "Finds an order",
                                                "\"q\":{\"type\":\"string\"}",
                                                true)
                                        + ","
                                        + tool(
                                                "delete order",
                                                "Deletes an order",
                                                "\"id\":{\"type\":\"integer\"}",
                                                false)
                                        + "],\"nextCursor\":\"2\"}");
                    } else {
                        result(
                                id,
                                "{\"tools\":["
                                        + tool("picture", "Draws", "", true)
                                        + ","
                                        + tool("wait", "Waits", "", true)
                                        + ","
                                        + tool("exit", "Ends", "", true)
                                        + "]}");
                    }
                }
                case "tools/call" -> {
                    String args = p.has("arguments") ? p.get("arguments").toString() : "{}";
                    switch (p.get("name").getAsString()) {
                        case "find" -> {
                            if (mode.equals("change") && !changed) {
                                changed = true;
                                OUT.println(
                                        "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/tools/list_changed\"}");
                            }
                            OUT.println("debug output that is not JSON");
                            text(id, "найдено: " + args, false);
                        }
                        case "delete order" -> text(id, "нет прав: " + args, true);
                        case "picture" ->
                                result(
                                        id,
                                        "{\"content\":[{\"type\":\"image\",\"data\":\"iVBORw0KGgo=\",\"mimeType\":\"image/png\"},{\"type\":\"resource_link\",\"uri\":\"file:///a.txt\",\"name\":\"a\"}]}");
                        case "exit" -> {
                            System.err.println("out of memory");
                            System.exit(9);
                        }
                        default -> {} // "wait" never answers
                    }
                }
                default -> error(id, -32601, "Method not found", null);
            }
        }
    }

    private static String tool(
            String name, String description, String properties, boolean readOnly) {
        return "{\"name\":\""
                + name
                + "\",\"description\":\""
                + description
                + "\",\"inputSchema\":{\"$schema\":\"x\",\"type\":\"object\",\"properties\":{"
                + properties
                + "}},\"annotations\":{\"readOnlyHint\":"
                + readOnly
                + "}}";
    }

    private static void text(String id, String text, boolean error) {
        result(
                id,
                "{\"content\":[{\"type\":\"text\",\"text\":"
                        + q(text)
                        + "}],\"isError\":"
                        + error
                        + "}");
    }

    private static void result(String id, String result) {
        OUT.println("{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"result\":" + result + "}");
    }

    private static void error(String id, int code, String message, String data) {
        OUT.println(
                "{\"jsonrpc\":\"2.0\",\"id\":"
                        + id
                        + ",\"error\":{\"code\":"
                        + code
                        + ",\"message\":\""
                        + message
                        + "\""
                        + (data == null ? "" : ",\"data\":" + data)
                        + "}}");
    }
}
