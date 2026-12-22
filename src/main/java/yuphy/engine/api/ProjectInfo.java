package yuphy.engine.api;

import java.nio.file.Path;

/** An open project. */
public record ProjectInfo(String key, String name, Path base) {
    /**
     * Key of the "project" of ordinary conversations: it has no files of the user, and nothing is
     * run in it.
     */
    public static final String TALK = "chat";

    public ProjectInfo {
        base = base.toAbsolutePath().normalize();
    }

    public boolean talk() {
        return key.equals(TALK);
    }
}
