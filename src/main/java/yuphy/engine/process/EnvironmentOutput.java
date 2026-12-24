// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.process;

import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class EnvironmentOutput {
    private EnvironmentOutput() {}

    /** Reads an environment printed by {@code env -0}. */
    public static void parse(byte[] printed, Map<String, String> to) {
        for (String line : new String(printed, StandardCharsets.UTF_8).split("\0")) {
            int eq = line.indexOf('=');
            if (eq > 0 && !line.substring(0, eq).contains("\n"))
                to.put(line.substring(0, eq), line.substring(eq + 1));
        }
    }
}
