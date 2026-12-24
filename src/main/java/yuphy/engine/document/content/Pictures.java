// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.content;

/** Pictures by the paths that stand in the text. */
public interface Pictures {
    /** Null when there is no such picture. */
    Picture get(String path);
}
