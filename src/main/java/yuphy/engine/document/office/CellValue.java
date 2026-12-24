// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import com.google.gson.JsonPrimitive;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What stands in a cell.
 *
 * @param text a formula without "=", a number as Excel writes it, "1" or "0", or a text
 */
record CellValue(Kind kind, String text, CellStyle style) {
    enum Kind {
        FORMULA,
        NUMBER,
        BOOLEAN,
        TEXT
    }

    /** Excel counts days from here. */
    static final LocalDate DAY_ZERO = LocalDate.of(1899, 12, 30);

    static final int SECONDS_IN_DAY = 86400;

    private static final Pattern NUMBER = Pattern.compile("[-+]?(0|[1-9]\\d{0,14})(\\.\\d+)?");
    private static final Pattern PERCENT = Pattern.compile("([-+]?\\d{1,9}(\\.\\d+)?)\\s?%");
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Pattern DATE_TIME =
            Pattern.compile("\\d{4}-\\d{2}-\\d{2}[ T]\\d{2}:\\d{2}(:\\d{2})?");

    /** 3 214 500: a number as people write it. */
    private static final Pattern GROUPED =
            Pattern.compile("[-+−]?\\d{1,3}(?:[ \u00A0\u202F]\\d{3})+([.,]\\d+)?");

    static CellValue text(String text, CellStyle style) {
        return new CellValue(Kind.TEXT, text, style);
    }

    static CellValue of(JsonPrimitive json) {
        if (json.isNumber()) return number(new BigDecimal(json.getAsString()).toPlainString());
        if (json.isBoolean()) return bool(json.getAsBoolean());
        return of(json.getAsString());
    }

    /** Finds out what is meant by a text, as Excel does when it is typed in. */
    static CellValue of(String typed) {
        String s = typed.strip();
        if (s.length() > 1 && s.startsWith("="))
            return new CellValue(Kind.FORMULA, s.substring(1), CellStyle.ORDINARY);
        if (s.length() > 1 && s.startsWith("'")) return text(s.substring(1), CellStyle.ORDINARY);
        if (NUMBER.matcher(s).matches()) return number(s.startsWith("+") ? s.substring(1) : s);
        if (s.equals("TRUE") || s.equals("FALSE")) return bool(s.equals("TRUE"));
        CellValue value = grouped(s);
        if (value == null) value = percent(s);
        if (value == null) value = date(s);
        return value == null ? text(s, CellStyle.ORDINARY) : value;
    }

    private static CellValue number(String number) {
        return number(number, CellStyle.ORDINARY);
    }

    private static CellValue number(String number, CellStyle style) {
        return new CellValue(Kind.NUMBER, number, style);
    }

    private static CellValue bool(boolean value) {
        return new CellValue(Kind.BOOLEAN, value ? "1" : "0", CellStyle.ORDINARY);
    }

    private static CellValue grouped(String s) {
        Matcher m = GROUPED.matcher(s);
        if (!m.matches()) return null;
        String digits = s.replaceAll("[ \u00A0\u202F+]", "").replace('−', '-').replace(',', '.');
        return number(digits, m.group(1) == null ? CellStyle.GROUPED : CellStyle.EXACT_GROUPED);
    }

    private static CellValue percent(String s) {
        Matcher m = PERCENT.matcher(s);
        if (!m.matches()) return null;
        BigDecimal part = new BigDecimal(m.group(1)).movePointLeft(2).stripTrailingZeros();
        return number(
                part.toPlainString(),
                m.group(2) == null ? CellStyle.PERCENT : CellStyle.EXACT_PERCENT);
    }

    /** Null also for 2026-02-31: it stays a text. */
    private static CellValue date(String s) {
        try {
            if (DATE.matcher(s).matches())
                return number(String.valueOf(serial(LocalDate.parse(s))), CellStyle.DAY);
            if (!DATE_TIME.matcher(s).matches()) return null;
            LocalDateTime t = LocalDateTime.parse(s.replace(' ', 'T'));
            double part = t.toLocalTime().toSecondOfDay() / (double) SECONDS_IN_DAY;
            return number(String.valueOf(serial(t.toLocalDate()) + part), CellStyle.TIME);
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static long serial(LocalDate day) {
        return ChronoUnit.DAYS.between(DAY_ZERO, day);
    }
}
