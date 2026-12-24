// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import yuphy.engine.file.Diff;

import java.nio.file.Path;

/**
 * What a tool gives back.
 *
 * @param content what the model gets
 * @param note a few words for the chat: "+3 −1", "код 1"
 * @param detail what the chat shows when the step is opened: a diff, an output
 * @param image an image to show to the model after the result, or null
 * @param exitCode the actual process result, absent if no exit was observed
 * @param timedOut the shell stopped waiting for the command
 */
public record ToolResult(
        String content,
        boolean error,
        String note,
        String detail,
        Path image,
        Integer exitCode,
        boolean timedOut) {
    public ToolResult(String content, boolean error, String note, String detail, Path image) {
        this(content, error, note, detail, image, null, false);
    }

    public static ToolResult ok(String content, String note) {
        return new ToolResult(content, false, note, "", null);
    }

    public static ToolResult fail(String content) {
        return new ToolResult(content, true, "", "", null);
    }

    /** A changed file; the chat shows the difference. */
    static ToolResult changed(String content, Diff.Result diff) {
        return new ToolResult(
                content, false, "+" + diff.added() + " −" + diff.removed(), diff.text(), null);
    }
}
