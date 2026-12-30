// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import yuphy.engine.common.Lang;
import yuphy.engine.process.ProgramFinder;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MCP servers from the settings, in the format most programs use: {@code {"mcpServers": {"name":
 * {"command": "npx", "args": ["-y", "package"], "env": {}}, "other": {"url": "https://…",
 * "headers": {}}}}}.
 */
public final class McpConfig {
    /** In seconds. */
    static final int DEFAULT_TIMEOUT = 120;

    private static final int MAX_TIMEOUT = 3600;
    private static final Pattern VARIABLE =
            Pattern.compile("\\$\\{(?:env:)?([A-Za-z_][A-Za-z0-9_()]*)(?::-([^}]*))?}");

    /**
     * @param command program and arguments of a local server, empty for a remote one
     * @param url address of a remote server, or null
     * @param sse the address belongs to the old HTTP+SSE transport
     * @param allowed tools that need no permission; "*" means all of them
     * @param disabledTools tools the model does not see
     * @param timeout seconds one call may take
     * @param source everything above as text: a server is started again when it changes
     */
    public record Server(
            String name,
            List<String> command,
            Map<String, String> env,
            String cwd,
            String url,
            Map<String, String> headers,
            boolean sse,
            boolean enabled,
            Set<String> allowed,
            Set<String> disabledTools,
            int timeout,
            String source) {
        public Server {
            command = List.copyOf(command);
            env = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(env));
            headers = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(headers));
            allowed = Set.copyOf(allowed);
            disabledTools = Set.copyOf(disabledTools);
        }
    }

    private McpConfig() {}

    /**
     * @throws IllegalArgumentException with a message for the user
     */
    public static List<Server> parse(String text, Map<String, String> env) {
        return parse(text, env, null);
    }

    public static List<String> names(String text) {
        return List.copyOf(entries(text).keySet());
    }

    private static JsonObject entries(String text) {
        if (text == null || text.isBlank()) return new JsonObject();
        JsonObject root;
        try {
            root = JsonParser.parseString(text).getAsJsonObject();
        } catch (RuntimeException e) {
            String m = String.valueOf(e.getMessage()).replaceAll("(?s).*Exception: |\\n.*", "");
            throw new IllegalArgumentException(
                    Lang.t("This is not a JSON object: ", "Это не JSON-объект: ") + m);
        }
        JsonElement in =
                root.has("mcpServers")
                        ? root.get("mcpServers")
                        : root.has("servers") ? root.get("servers") : root;
        if (!in.isJsonObject())
            throw new IllegalArgumentException(
                    Lang.t(
                            "mcpServers must be an object: server name → settings.",
                            "mcpServers должен быть объектом: имя сервера → настройки."));
        return in.getAsJsonObject();
    }

    static List<Server> parse(String text, Map<String, String> env, String selected) {
        List<Server> out = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : entries(text).entrySet()) {
            if (selected != null && !e.getKey().equals(selected)) continue;
            if (!e.getValue().isJsonObject())
                throw new IllegalArgumentException(
                        Lang.t("Server “", "Сервер «")
                                + e.getKey()
                                + Lang.t(
                                        "”: the settings must be an object with command or url.",
                                        "»: настройки должны быть объектом с command или url."));
            try {
                out.add(server(e.getKey(), e.getValue().getAsJsonObject(), env));
            } catch (IllegalArgumentException x) {
                throw new IllegalArgumentException(
                        Lang.t("Server “", "Сервер «") + e.getKey() + "»: " + x.getMessage());
            } catch (RuntimeException x) {
                throw new IllegalArgumentException(
                        Lang.t("Server “", "Сервер «")
                                + e.getKey()
                                + Lang.t(
                                        "”: a value has a wrong type.",
                                        "»: неверный тип значения."));
            }
        }
        return out;
    }

    private static Server server(String name, JsonObject o, Map<String, String> variables) {
        boolean enabled = !isTrue(o, "disabled", false) && isTrue(o, "enabled", true);
        Map<String, String> env = enabled ? variables : null; // one that is off may lack them
        String command = text(o, env, "command"), url = text(o, env, "url", "serverUrl", "httpUrl");
        if (command == null && url == null)
            throw new IllegalArgumentException(
                    Lang.t(
                            "command (a local server) or url (a remote one) is needed.",
                            "нужен command (локальный сервер) или url (удалённый)."));
        if (url != null && enabled) checkAddress(url);
        List<String> call = url == null ? call(command, list(o, env, "args")) : List.of();
        boolean sse = url != null && isSse(url, text(o, null, "type", "transport"));
        Set<String> allowed = new LinkedHashSet<>(list(o, null, "alwaysAllow"));
        allowed.addAll(list(o, null, "autoApprove"));
        Map<String, String> vars = map(o, env, "env"), headers = map(o, env, "headers");
        String cwd = text(o, env, "cwd");
        Set<String> off = new LinkedHashSet<>(list(o, null, "disabledTools"));
        String source = call + "|" + vars + "|" + cwd + "|" + url + "|" + headers + "|" + sse;
        return new Server(
                name,
                call,
                vars,
                cwd,
                url,
                headers,
                sse,
                enabled,
                allowed,
                off,
                timeout(o),
                source);
    }

    private static boolean isTrue(JsonObject o, String field, boolean otherwise) {
        return o.has(field) ? o.get(field).getAsBoolean() : otherwise;
    }

    /** Some people write the program and its arguments in one line. */
    private static List<String> call(String command, List<String> args) {
        if (args.isEmpty() && command.contains(" ") && !exists(command))
            return List.of(command.trim().split("\\s+"));
        List<String> call = new ArrayList<>(List.of(command));
        call.addAll(args);
        return List.copyOf(call);
    }

    private static void checkAddress(String url) {
        URI address;
        try {
            address = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(Lang.t("wrong address ", "неверный адрес ") + url);
        }
        boolean web =
                "https".equalsIgnoreCase(address.getScheme())
                        || "http".equalsIgnoreCase(address.getScheme());
        if (!web || address.getHost() == null)
            throw new IllegalArgumentException(
                    Lang.t(
                            "the address must start with https:// or http://",
                            "адрес должен начинаться с https:// или http://"));
    }

    /**
     * @param type as it is written in the settings, or null
     */
    private static boolean isSse(String url, String type) {
        return type != null
                ? type.equalsIgnoreCase("sse")
                : url.replaceAll("[?#].*", "").endsWith("/sse");
    }

    private static int timeout(JsonObject o) {
        if (!o.has("timeout")) return DEFAULT_TIMEOUT;
        double t = o.get("timeout").getAsDouble();
        if (t > MAX_TIMEOUT) t /= 1000; // some programs count in milliseconds
        return (int) Math.max(1, Math.min(MAX_TIMEOUT, t));
    }

    private static boolean exists(String path) {
        try {
            return Files.exists(Path.of(path));
        } catch (InvalidPathException e) {
            return false;
        }
    }

    private static String text(JsonObject o, Map<String, String> env, String... names) {
        for (String n : names) {
            JsonElement e = o.get(n);
            if (e != null && e.isJsonPrimitive() && !e.getAsString().isBlank())
                return expand(e.getAsString().trim(), env);
        }
        return null;
    }

    private static List<String> list(JsonObject o, Map<String, String> env, String name) {
        List<String> out = new ArrayList<>();
        JsonElement e = o.get(name);
        if (e == null || e.isJsonNull()) return out;
        JsonArray a = e.getAsJsonArray();
        for (JsonElement x : a) out.add(expand(x.getAsString(), env));
        return out;
    }

    private static Map<String, String> map(JsonObject o, Map<String, String> env, String name) {
        Map<String, String> out = new LinkedHashMap<>();
        JsonElement e = o.get(name);
        if (e == null || e.isJsonNull()) return out;
        for (Map.Entry<String, JsonElement> x : e.getAsJsonObject().entrySet())
            out.put(x.getKey(), expand(x.getValue().getAsString(), env));
        return out;
    }

    /**
     * ${NAME}, ${env:NAME} and ${NAME:-default}; ${workspaceFolder} is replaced later, when the
     * project is known.
     */
    private static String expand(String s, Map<String, String> env) {
        if (env == null || !s.contains("${")) return s;
        Matcher m = VARIABLE.matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String name = m.group(1), v = ProgramFinder.variable(env, name);
            if (v == null) v = m.group(2);
            if (v == null && name.equals("workspaceFolder")) v = m.group();
            if (v == null)
                throw new IllegalArgumentException(
                        Lang.t("there is no environment variable ", "нет переменной окружения ")
                                + name
                                + ".");
            m.appendReplacement(sb, Matcher.quoteReplacement(v));
        }
        return m.appendTail(sb).toString();
    }
}
