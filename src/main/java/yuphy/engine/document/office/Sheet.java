// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.util.List;

/**
 * A sheet of a new workbook. The first row is the header.
 *
 * @param name may be empty
 */
record Sheet(String name, List<List<String>> rows) {
    int columns() {
        return rows.stream().mapToInt(List::size).max().orElse(1);
    }
}
