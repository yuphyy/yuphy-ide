// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import yuphy.engine.api.Host;
import yuphy.engine.api.ProjectInfo;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Connections to MCP servers. They are opened with the first question in a project and stay open
 * for the next ones; a server is started again when its settings change or when it has ended.
 */
public final class McpServers {
    private static final long CONNECT_MILLIS = 120_000; // npx may download the server first
    private static final long WAIT_MILLIS = 30_000;

    private final Host host;
    private final Map<String, Map<String, McpLink>> links = new LinkedHashMap<>();

    public McpServers(Host host) {
        this.host = host;
    }

    /** Connects what is not connected yet and waits for it a little. */
    public McpOffers open(ProjectInfo p, boolean readOnly, Cancel cancel, Consumer<String> status) {
        List<McpConfig.Server> servers;
        try {
            servers = McpConfig.parse(host.mcpServers(), host.environment());
        } catch (IllegalArgumentException e) {
            return new McpOffers(
                    List.of(),
                    List.of(
                            Lang.t(
                                            "The MCP settings were not read. ",
                                            "Настройки MCP не прочитаны. ")
                                    + e.getMessage()),
                    Map.of(),
                    List.of());
        }
        Map<String, McpLink> now = sync(p, servers);
        if (now.isEmpty() && servers.isEmpty()) return McpOffers.EMPTY;
        await(now, WAIT_MILLIS, cancel, status);

        return new OfferCollector(readOnly).collect(servers, now);
    }

    private synchronized void arrived() {
        notifyAll();
    }

    /**
     * Links of the project as the settings want them; the ones that are not needed any more are
     * closed.
     */
    private synchronized Map<String, McpLink> sync(ProjectInfo p, List<McpConfig.Server> servers) {
        Map<String, McpLink> old = links.getOrDefault(p.key(), Map.of()),
                now = new LinkedHashMap<>();
        for (McpConfig.Server s : servers) {
            if (!s.enabled()) continue;
            McpLink l = old.get(s.name());
            if (l == null || !l.server().source().equals(s.source()) || l.expired())
                l = new McpLink(new McpContext(s, host, p.base()), CONNECT_MILLIS, this::arrived);
            now.put(s.name(), l);
        }
        for (McpLink l : old.values()) if (!now.containsValue(l)) l.close();
        if (now.isEmpty()) links.remove(p.key());
        else links.put(p.key(), now);
        return now;
    }

    private void await(
            Map<String, McpLink> now, long millis, Cancel cancel, Consumer<String> status) {
        long until = System.currentTimeMillis() + millis;
        boolean told = false;
        while (true) {
            List<String> pending = new ArrayList<>();
            for (McpLink l : now.values()) if (l.pending()) pending.add(l.server().name());
            long left = until - System.currentTimeMillis();
            if (pending.isEmpty() || left <= 0) return;
            if (!told)
                status.accept(
                        Lang.t("Connecting to MCP: ", "Подключает MCP: ")
                                + String.join(", ", pending)
                                + "…");
            told = true;
            cancel.check();
            synchronized (this) {
                try {
                    wait(Math.min(left, 200));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    /** Connects to every server of these settings once, for the "check" button. */
    public static List<McpStatus> check(Host host, String settings, Path base, Cancel cancel) {
        McpServers m = new McpServers(host);
        ProjectInfo p = new ProjectInfo("check", "check", base);
        try {
            List<McpConfig.Server> servers = McpConfig.parse(settings, host.environment());
            Map<String, McpLink> now = m.sync(p, servers);
            m.await(now, CONNECT_MILLIS, cancel, s -> {});
            List<McpStatus> out = new ArrayList<>();
            for (McpConfig.Server s : servers) {
                McpLink l = now.get(s.name());
                if (l == null) out.add(new McpStatus(s.name(), false, false, null, "", List.of()));
                else if (l.pending())
                    out.add(
                            new McpStatus(
                                    s.name(),
                                    true,
                                    false,
                                    Lang.t(
                                            "the server did not answer in time",
                                            "сервер не ответил за отведённое время"),
                                    "",
                                    List.of()));
                else if (l.error() != null)
                    out.add(new McpStatus(s.name(), true, false, l.error(), "", List.of()));
                else
                    out.add(
                            new McpStatus(
                                    s.name(),
                                    true,
                                    false,
                                    null,
                                    l.client().version(),
                                    l.client().tools().stream().map(McpTool::name).toList()));
            }
            return out;
        } finally {
            m.close();
        }
    }

    /** The project is closed: its servers are not needed. */
    public synchronized void close(String projectKey) {
        Map<String, McpLink> gone = links.remove(projectKey);
        if (gone != null) for (McpLink l : gone.values()) l.close();
    }

    public synchronized void close() {
        for (Map<String, McpLink> m : links.values()) for (McpLink l : m.values()) l.close();
        links.clear();
    }
}
