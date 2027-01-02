// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import yuphy.engine.common.Lang;

import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;

public record TableResult(
        String address,
        String summary,
        List<Line> lines,
        List<BigDecimal> totals,
        String unit,
        List<Integer> counts,
        List<Integer> blanks) {
    public record Line(String address, String value) {}

    public TableResult {
        lines = List.copyOf(lines);
        totals = List.copyOf(totals);
        counts = List.copyOf(counts);
        blanks = List.copyOf(blanks);
    }

    public String text() {
        return address + "\n" + summary;
    }

    private static final String RUB = Lang.both("RUB", "руб");
    private static final String USD = Lang.both("USD", "долл");
    private static final String EUR = Lang.both("EUR", "евро");
    private static final String TOKEN =
            ("[a-z]{3}|" + RUB + "|" + USD + "|" + EUR + "|[\\p{Sc}%]").replace('\u0001', '|');
    private static final Pattern CURRENCY =
            Pattern.compile("(?iu)(?<!\\p{L})(" + TOKEN + ")(?!\\p{L})");
    private static final Set<String> CODES = new HashSet<>();

    static {
        for (var c : Currency.getAvailableCurrencies()) CODES.add(c.getCurrencyCode());
    }

    private static String currency(String name) {
        if (Lang.matches(RUB, name)) return "RUB";
        if (Lang.matches(USD, name)) return "USD";
        if (Lang.matches(EUR, name)) return "EUR";
        return switch (name.toUpperCase(Locale.ROOT)) {
            case "₽" -> "RUB";
            case "$" -> "USD";
            case "€" -> "EUR";
            case "£" -> "GBP";
            case "₹" -> "INR";
            default -> name.toUpperCase(Locale.ROOT);
        };
    }

    static boolean consistent(String text, String unit) {
        if (text.isEmpty()) return true;
        var m = CURRENCY.matcher(text);
        while (m.find()) {
            var code = currency(m.group());
            if ((code.equals("ALL") || code.equals("TRY") || code.equals("MAD"))
                    && !code.equals(m.group())
                    && m.end() < text.length()
                    && !text.strip().equals(m.group())) continue;
            if ((code.length() == 1 || CODES.contains(code)) && !code.equals(currency(unit)))
                return false;
        }
        return true;
    }

    // Recognise explicit counters separately. Matching amounts still do not verify prose.
    private static final String COUNT =
            Lang.both("numbers?", "чисел|числ[оа]").replace('\u0001', '|');
    private static final String EMPTY =
            Lang.both("blanks?", "пропуск(?:а|ов)?").replace('\u0001', '|');
    private static final Pattern VALUE =
            Pattern.compile(
                    "(?iu)(?<!\\p{N})([-+]?\\d+(?:[.,]\\d+)?)(?:\\h*(?:("
                            + COUNT
                            + ")|("
                            + EMPTY
                            + "))(?!\\p{L}))?");
    private static final Pattern PREFIX = Pattern.compile("(?iu)(" + TOKEN + ")\\h*$");
    private static final Pattern SUFFIX = Pattern.compile("(?iu)\\h*(" + TOKEN + ")(?!\\p{L})");

    public boolean differs(String answer) {
        var m = VALUE.matcher(answer.replace('−', '-'));
        while (m.find()) {
            var before = PREFIX.matcher(answer).region(Math.max(0, m.start(1) - 12), m.start(1));
            boolean prefix =
                    before.find()
                            && (before.start() == 0
                                    || !Character.isLetter(answer.charAt(before.start() - 1)));
            // A letter followed by digits may be a coordinate such as B2.
            if (m.start() > 0
                    && Character.isLetter(answer.charAt(m.start() - 1))
                    && (!prefix || !CODES.contains(currency(before.group(1))))) continue;
            if (prefix && !consistent(before.group(1), unit)) return true;
            if (m.end(1) - m.start(1) > 256) return true;
            var after = SUFFIX.matcher(answer).region(m.end(1), answer.length());
            if (after.lookingAt() && !consistent(after.group(1), unit)) return true;
            var number = new BigDecimal(m.group(1).replace(',', '.'));
            if (m.group(2) != null || m.group(3) != null) {
                var counters = m.group(2) != null ? counts : blanks;
                if (counters.stream().noneMatch(n -> number.compareTo(BigDecimal.valueOf(n)) == 0))
                    return true;
            } else if (totals.stream().noneMatch(n -> n.compareTo(number) == 0)) return true;
        }
        return false;
    }
}
