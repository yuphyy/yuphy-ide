// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.util.Locale;

/** Looks of cells, in the order in which workbook/styles.xml has them. */
enum CellStyle {
    ORDINARY(0),
    HEADER(0),
    DAY(14),
    TIME(22),
    PERCENT(9),
    EXACT_PERCENT(10),
    LONG_TEXT(0),
    HEADER_OF_NUMBERS(0),
    GROUPED(3),
    EXACT_GROUPED(4);

    /** The format Excel itself has for such values: any workbook knows it. */
    final int format;

    CellStyle(int format) {
        this.format = format;
    }

    boolean isDate() {
        return this == DAY || this == TIME;
    }

    boolean isPercent() {
        return this == PERCENT || this == EXACT_PERCENT;
    }

    /**
     * A cell with this format shows such a value well enough.
     *
     * @param pattern of the format when the workbook has made it itself, otherwise empty
     */
    boolean fits(int format, String pattern) {
        if (isDate())
            return format >= 14 && format <= 22
                    || format >= 45 && format <= 47
                    || pattern.matches(".*[ydhg].*")
                    || pattern.matches("m+");
        if (isPercent()) return format == 9 || format == 10 || pattern.contains("%");
        return format != 0 && format != 49;
    }

    /** A pattern without colors, conditions and quoted words, in small letters. */
    static String bare(String pattern) {
        return pattern.replaceAll("\"[^\"]*\"|\\[[^]]*]|\\\\.", "").toLowerCase(Locale.ROOT);
    }
}
