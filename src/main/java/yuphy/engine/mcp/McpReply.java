// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

/** What a tool has returned. {@code image} is the first picture or null. */
public record McpReply(String text, boolean error, byte[] image, String mime) {}
