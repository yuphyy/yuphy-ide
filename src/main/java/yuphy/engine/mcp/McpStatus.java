package yuphy.engine.mcp;

import java.util.List;

/**
 * @param error why there is no connection, or null
 */
public record McpStatus(
        String name,
        boolean enabled,
        boolean connecting,
        String error,
        String version,
        List<String> tools) {}
