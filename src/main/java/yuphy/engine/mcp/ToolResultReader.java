// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Base64;

/** Turns the result of a tool into a text and a picture. */
final class ToolResultReader {
    private ToolResultReader() {}

    static McpReply of(JsonObject r) {
        StringBuilder sb = new StringBuilder();
        byte[] image = null;
        String mime = null;
        if (r.has("content") && r.get("content").isJsonArray()) {
            for (JsonElement e : r.getAsJsonArray("content")) {
                if (!e.isJsonObject()) continue;
                JsonObject c = e.getAsJsonObject();
                String piece =
                        switch (McpMessages.text(c, "type")) {
                            case "text" -> McpMessages.text(c, "text");
                            case "image" -> {
                                if (image == null) {
                                    try {
                                        image =
                                                Base64.getMimeDecoder()
                                                        .decode(McpMessages.text(c, "data"));
                                        mime = McpMessages.text(c, "mimeType");
                                        yield "";
                                    } catch (IllegalArgumentException x) {
                                        yield "[a damaged image]";
                                    }
                                }
                                yield "[one more image, " + McpMessages.text(c, "mimeType") + "]";
                            }
                            case "resource" -> {
                                JsonObject res = McpMessages.object(c, "resource");
                                yield McpMessages.text(res, "uri")
                                        + "\n"
                                        + (res.has("text")
                                                ? McpMessages.text(res, "text")
                                                : "[binary data, "
                                                        + McpMessages.text(res, "mimeType")
                                                        + "]");
                            }
                            case "resource_link" ->
                                    McpMessages.text(c, "uri")
                                            + (McpMessages.text(c, "description").isEmpty()
                                                    ? ""
                                                    : " — " + McpMessages.text(c, "description"));
                            default -> "[" + McpMessages.text(c, "type") + "]";
                        };
                if (!piece.isEmpty()) sb.append(sb.length() == 0 ? "" : "\n").append(piece);
            }
        }
        if (sb.length() == 0 && r.has("structuredContent")) sb.append(r.get("structuredContent"));
        boolean error =
                r.has("isError")
                        && r.get("isError").isJsonPrimitive()
                        && r.get("isError").getAsBoolean();
        return new McpReply(sb.toString(), error, image, mime);
    }
}
