// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import java.io.IOException;

/** One server of one project: it is being connected, works or has failed. */
final class McpLink {
    /** A server that did not start is tried again after this time. */
    private static final long RETRY_MILLIS = 60_000;

    private final McpContext context;
    private final long started = System.currentTimeMillis();
    private volatile McpClient client;
    private volatile boolean ready;
    private volatile String error;
    private volatile boolean closed;

    /** The user has been told about the failure. */
    volatile boolean told;

    /**
     * @param arrived is called when it is known whether the server works
     */
    McpLink(McpContext context, long millis, Runnable arrived) {
        this.context = context;
        context.start("connection", () -> connect(millis, arrived));
    }

    private void connect(long millis, Runnable arrived) {
        try {
            McpClient.connect(
                    context,
                    millis,
                    c -> {
                        client = c;
                        if (closed) c.close();
                    });
            ready = true;
        } catch (IOException | RuntimeException e) {
            error = e.getMessage() == null ? e.toString() : e.getMessage();
            if (!closed) context.log(error);
        }
        arrived.run();
    }

    McpConfig.Server server() {
        return context.server();
    }

    boolean matches(yuphy.engine.api.ProjectInfo project, McpConfig.Server server) {
        return context.project().equals(project) && context.server().equals(server);
    }

    McpClient client() {
        return client;
    }

    /** Why there is no connection, or null. */
    String error() {
        return error;
    }

    boolean pending() {
        return !ready && error == null;
    }

    /** Ended by itself, or has not started a while ago. */
    boolean expired() {
        return ready
                ? !client.alive()
                : error != null && System.currentTimeMillis() - started > RETRY_MILLIS;
    }

    void close() {
        closed = true;
        McpClient c = client;
        if (c != null) c.close();
    }
}
