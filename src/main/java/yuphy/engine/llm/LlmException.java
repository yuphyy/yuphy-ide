// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

/** A request to the model failed; the message is ready to be shown to the user. */
public final class LlmException extends Exception {
    public enum Kind {
        AUTH,
        NOT_FOUND,
        CONTEXT,
        RATE,
        SERVER,
        NETWORK,
        BAD_REQUEST,
        CONFIG
    }

    private final transient Kind kind;
    private final int status;

    /** The provider or the model does not know tool calling. */
    boolean noTools;

    boolean refusedToolsField;

    public boolean refusedToolsField() {
        return refusedToolsField;
    }

    /** Seconds to wait from the Retry-After header, or -1. */
    private final long retryAfter;

    public LlmException(Kind kind, int status, String message, long retryAfter) {
        super(message);
        this.kind = kind;
        this.status = status;
        this.retryAfter = retryAfter;
    }

    public LlmException(Kind kind, String message) {
        this(kind, 0, message, -1);
    }

    public Kind kind() {
        return kind;
    }

    public int status() {
        return status;
    }

    long retryAfter() {
        return retryAfter;
    }

    boolean retryable() {
        return kind == Kind.RATE || kind == Kind.SERVER || kind == Kind.NETWORK;
    }

    /** The provider or the model does not know tool calling. */
    public boolean noTools() {
        return noTools;
    }

    /** The user can correct the mistake in the settings of the connection. */
    public boolean settingsMayHelp() {
        return kind == Kind.CONFIG
                || kind == Kind.AUTH
                || kind == Kind.NOT_FOUND
                || kind == Kind.BAD_REQUEST;
    }
}
