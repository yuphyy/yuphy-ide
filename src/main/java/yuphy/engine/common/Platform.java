package yuphy.engine.common;

import java.util.Locale;

/** The system the program runs on. */
public final class Platform {
    public static final boolean WINDOWS =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");

    private Platform() {}
}
