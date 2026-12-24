// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

/** How a call is shown in the chat: "Edit" + "src/App.java". */
public record CallView(String label, String target, String tool) {}
