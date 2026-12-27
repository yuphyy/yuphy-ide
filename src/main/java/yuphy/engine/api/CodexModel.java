// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.api;

import java.util.List;

/** Public choices from the CLI catalog. Only the ID and a chosen effort go into commands. */
public record CodexModel(String id, String label, List<String> efforts, String standard) {}
