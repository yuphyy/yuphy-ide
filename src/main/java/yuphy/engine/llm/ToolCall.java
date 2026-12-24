// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonObject;

/**
 * A call of a tool requested by the model. {@code raw} is the call as it goes back into the
 * history.
 */
public record ToolCall(String id, String name, String arguments, JsonObject raw) {}
