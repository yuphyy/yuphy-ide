// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonObject;

import java.util.List;
import java.util.Map;

/**
 * @param readOnly the server says that the tool changes nothing
 * @param headers parameters to repeat in HTTP headers: name of the header → path in the arguments
 */
public record McpTool(
        String name,
        String description,
        JsonObject schema,
        boolean readOnly,
        Map<String, List<String>> headers) {}
