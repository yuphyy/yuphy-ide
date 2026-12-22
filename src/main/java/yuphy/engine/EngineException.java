package yuphy.engine;

import java.io.IOException;

/** The engine cannot do what was asked; the message is for the user. */
public final class EngineException extends IOException {
    EngineException(String message) {
        super(message);
    }
}
