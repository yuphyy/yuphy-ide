// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Lang;
import yuphy.engine.mcp.McpOffers;
import yuphy.engine.mcp.McpStatus;

/** The answer to /mcp: the model is not asked. */
final class ServerList {
    private ServerList() {}

    static String of(McpOffers offers) {
        if (!offers.status().isEmpty())
            return String.join("\n\n", offers.status().stream().map(ServerList::line).toList());
        return offers.notices().isEmpty()
                ? Lang.t(
                        "There are no MCP servers yet. Add them in the settings, section MCP"
                                + " servers.",
                        "MCP-серверы не настроены. Добавьте их в настройках, раздел «MCP-серверы».")
                : String.join("\n\n", offers.notices());
    }

    private static String line(McpStatus s) {
        String state;
        if (!s.enabled()) state = Lang.t("off", "выключен");
        else if (s.connecting()) state = Lang.t("starting", "запускается");
        else if (s.error() != null)
            state = Lang.t("not connected: ", "не подключился: ") + s.error();
        else
            state =
                    Lang.t("connected, tools: ", "подключён, инструментов: ")
                            + s.tools().size()
                            + (s.tools().isEmpty()
                                    ? ""
                                    : "\n\n`" + String.join("`, `", s.tools()) + "`");
        return "**" + s.name() + "** — " + state;
    }
}
