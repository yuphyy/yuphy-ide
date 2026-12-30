// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import yuphy.engine.api.CapabilityPolicy;
import yuphy.engine.api.Host;
import yuphy.engine.api.ProjectInfo;
import yuphy.engine.common.Cancel;

import java.nio.file.Path;

/** A server of the settings in a project: what every part of the connection needs to know. */
record McpContext(McpConfig.Server server, Host host, ProjectInfo project, Cancel check) {
    boolean checking() {
        return check != null;
    }

    Path base() {
        return project.base();
    }

    boolean current() {
        if (!server.enabled() || !CapabilityPolicy.current(host, project).manualServers())
            return false;
        if (checking()) return !check.isCancelled();
        try {
            return McpConfig.parse(host.mcpServers(), host.environment()).contains(server);
        } catch (IllegalArgumentException invalid) {
            return false; // A malformed replacement invalidates the previous connection.
        }
    }

    void verify() throws McpException {
        if (!current()) throw new McpException(McpOffers.changed());
    }

    /** Values of the settings may name the folder of the project. */
    String expand(String s) {
        return s.replace("${workspaceFolder}", base().toString());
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
