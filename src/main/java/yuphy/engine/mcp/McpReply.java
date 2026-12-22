package yuphy.engine.mcp;

/** What a tool has returned. {@code image} is the first picture or null. */
public record McpReply(String text, boolean error, byte[] image, String mime) {}
