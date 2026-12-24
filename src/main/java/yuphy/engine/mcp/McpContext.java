// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import yuphy.engine.api.Host;

import java.nio.file.Path;

/** A server of the settings in a project: what every part of the connection needs to know. */
record McpContext(McpConfig.Server server, Host host, Path base) {
    /** Values of the settings may name the folder of the project. */
    String expand(String s) {
        return s.replace("${workspaceFolder}", base.toString());
    }

    void log(String what) {
        host.log("MCP " + server.name() + ": " + what, null);
    }

    Thread start(String what, Runnable work) {
        Thread t = new Thread(work, "MCP " + server.name() + " " + what);
        t.setDaemon(true);
        t.start();
        return t;
    }
}
