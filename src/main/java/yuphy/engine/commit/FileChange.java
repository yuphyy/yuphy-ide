// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.commit;

/**
 * A change that is going to be committed.
 *
 * @param path path for the model, relative to the project
 * @param before text before the change, null for a new file
 * @param after text after the change, null for a deleted file
 * @param binary the texts are not known
 */
public record FileChange(String path, String oldPath, String before, String after, boolean binary) {
    String what() {
        return binary
                ? "changed"
                : before == null
                        ? "new file"
                        : after == null
                                ? "deleted"
                                : oldPath != null && !oldPath.equals(path)
                                        ? "moved from " + oldPath
                                        : "changed";
    }
}
