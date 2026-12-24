// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.process;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Starts programs with the environment that a terminal of the user has. */
public interface ProcessLauncher {
    /** Variables a terminal of the user has. */
    Map<String, String> environment();

    /** Starts a program; its errors go into the same stream as its output. */
    Process start(List<String> command, Path workDir) throws IOException;

    /**
     * Starts a program whose output and errors are separate; {@code env} is added to {@link
     * #environment()}.
     */
    Process startSeparate(List<String> command, Map<String, String> env, Path workDir)
            throws IOException;
}
