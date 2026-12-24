// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.util.Locale;

/** Columns of a sheet: A is 1, Z is 26, AA is 27. */
final class Columns {
    private static final int LETTERS = 26;

    private Columns() {}

    static String name(int number) {
        StringBuilder s = new StringBuilder();
        for (int n = number; n > 0; n = (n - 1) / LETTERS)
            s.insert(0, (char) ('A' + (n - 1) % LETTERS));
        return s.toString();
    }

    /**
     * @param address "B3" or "B"
     */
    static int number(String address) {
        int n = 0;
        for (char c : address.toUpperCase(Locale.ROOT).toCharArray()) {
            if (c < 'A' || c > 'Z') break;
            n = n * LETTERS + c - 'A' + 1;
        }
        return n;
    }
}
