// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import yuphy.engine.common.Lang;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Collects the tools of the servers for one answer and says what is wrong with the ones that gave
 * none.
 */
final class OfferCollector {
    /** Providers accept at most 128 tools together with our own. */
    static final int MAX_TOOLS = 110;

    private final boolean readOnly;
    private final List<McpOffer> offers = new ArrayList<>();
    private final List<String> notices = new ArrayList<>();
    private final Map<String, String> instructions = new LinkedHashMap<>();
    private final List<McpStatus> all = new ArrayList<>();
    private final Set<String> used = new HashSet<>();
    private int skipped;

    /**
     * @param readOnly only tools that change nothing
     */
    OfferCollector(boolean readOnly) {
        this.readOnly = readOnly;
    }

    McpOffers collect(List<McpConfig.Server> servers, Map<String, McpLink> links) {
        for (McpConfig.Server s : servers) add(s, links.get(s.name()));
        if (skipped > 0)
            notices.add(
                    Lang.t("Too many MCP tools: ", "Инструментов MCP слишком много: ")
                            + skipped
                            + Lang.t(
                                    " are not shown to the model. Turn off the needless ones in"
                                            + " disabledTools.",
                                    " не показаны модели. Лишние можно выключить в"
                                            + " disabledTools."));
        return new McpOffers(List.copyOf(offers), notices, instructions, all);
    }

    private void add(McpConfig.Server s, McpLink link) {
        String name = s.name();
        if (link == null) {
            all.add(new McpStatus(name, false, false, null, "", List.of()));
        } else if (link.pending()) {
            notices.add(
                    Lang.t("The MCP server “", "MCP-сервер «")
                            + name
                            + Lang.t(
                                    "” is still starting. It will be ready for the next message.",
                                    "» ещё запускается. Он подключится к следующему сообщению."));
            all.add(new McpStatus(name, true, true, null, "", List.of()));
        } else if (link.error() != null) {
            if (!link.told)
                notices.add(
                        Lang.t("The MCP server “", "MCP-сервер «")
                                + name
                                + Lang.t("” is not connected: ", "» не подключился: ")
                                + link.error());
            link.told = true;
            all.add(new McpStatus(name, true, false, link.error(), "", List.of()));
        } else {
            addTools(s, link.client());
        }
    }

    private void addTools(McpConfig.Server s, McpClient client) {
        List<String> names = new ArrayList<>();
        for (McpTool t : client.tools()) {
            if (s.disabledTools().contains(t.name())) continue;
            names.add(t.name());
            if (readOnly && !t.readOnly()) continue;
            if (offers.size() >= MAX_TOOLS) skipped++;
            else
                offers.add(
                        new McpOffer(
                                function(s.name(), t.name(), used),
                                s.name() + "/" + t.name(),
                                s,
                                client,
                                t));
        }
        if (!client.instructions().isBlank() && offers.stream().anyMatch(o -> o.client() == client))
            instructions.put(s.name(), client.instructions().strip());
        all.add(new McpStatus(s.name(), true, false, null, client.version(), names));
    }

    /**
     * "context7" + "query-docs" → "mcp__context7__query-docs": at most 64 letters, digits, "_" and
     * "-".
     */
    static String function(String server, String tool, Set<String> used) {
        String full =
                "mcp__"
                        + server.replaceAll("[^A-Za-z0-9_-]+", "_")
                        + "__"
                        + tool.replaceAll("[^A-Za-z0-9_-]+", "_");
        String name =
                full.length() > 64 ? full.substring(0, 57) + "_" + hash(server + "/" + tool) : full;
        if (!used.add(name.toLowerCase(Locale.ROOT))) {
            name = full.substring(0, Math.min(57, full.length())) + "_" + hash(server + "/" + tool);
            used.add(name.toLowerCase(Locale.ROOT));
        }
        return name;
    }

    private static String hash(String s) {
        return String.format("%06x", s.hashCode() & 0xFFFFFF);
    }
}
