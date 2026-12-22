package yuphy.engine.api;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** What the agent may do, from the weakest right to the strongest. */
public enum Access {
    /** Only looks. */
    READ,
    /** Changes files, runs nothing. */
    EDIT,
    /** Runs commands when the user allows each of them. */
    ASK,
    /** Runs commands without asking. */
    FULL;

    /** The name in settings and chats. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Null for an unknown name. */
    public static Access of(String id) {
        for (Access a : values()) if (a.id().equals(id)) return a;
        return null;
    }

    public static List<String> ids() {
        return Stream.of(values()).map(Access::id).toList();
    }

    public boolean mayEdit() {
        return this != READ;
    }

    public boolean mayRun() {
        return this == ASK || this == FULL;
    }

    /** The weaker of the two; null stands for no limit. */
    public Access atMost(Access limit) {
        return limit == null || limit.compareTo(this) >= 0 ? this : limit;
    }
}
