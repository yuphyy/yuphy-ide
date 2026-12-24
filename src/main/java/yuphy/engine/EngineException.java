// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine;

import java.io.IOException;

/** The engine cannot do what was asked; the message is for the user. */
public final class EngineException extends IOException {
    EngineException(String message) {
        super(message);
    }
}
