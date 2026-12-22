package yuphy.engine.api;

import java.util.function.Supplier;

/**
 * A provider with its settings and key.
 *
 * @param key may be slow; it belongs to the address in {@code config} and to no other
 */
public record ModelConnection(AgentConfig config, Supplier<String> key) {}
