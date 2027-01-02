// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;

import java.io.IOException;
import java.util.Locale;
import java.util.regex.Pattern;

/** Supplied by the user, never inferred from a prompt or a sheet dimension. */
public record TableRequest(
        String sheet, String range, boolean header, Operation operation, String unit) {
    public static final class InputException extends IOException {
        InputException(String message) {
            super(message);
        }
    }

    public enum Operation {
        READ,
        SUM,
        COMPARE
    }

    private static final Pattern RECTANGLE =
            Pattern.compile("([A-Z]{1,3})([1-9][0-9]{0,6})(?::([A-Z]{1,3})([1-9][0-9]{0,6}))?");

    public TableRequest {
        range = range.strip().toUpperCase(Locale.ROOT);
        unit = unit.strip();
    }

    public String address() {
        return sheet.isEmpty() ? range : sheet + "!" + range;
    }

    public boolean calculation() {
        return operation != Operation.READ;
    }

    public record Area(int left, int top, int right, int bottom) {
        boolean includes(int row, int col) {
            return row >= top && row <= bottom && col >= left && col <= right;
        }

        int width() {
            return right - left + 1;
        }

        int height() {
            return bottom - top + 1;
        }
    }

    public Area area(boolean workbook) throws IOException {
        if (workbook == sheet.isBlank()
                || sheet.length() > 31
                || sheet.matches("(?s).*[!\\p{Cntrl}].*")
                || !Secrecy.mask(sheet).equals(sheet))
            throw new InputException(
                    Lang.t(
                            "Enter the exact visible sheet name for Excel only.",
                            "Укажите точное имя видимого листа только для Excel."));
        var m = RECTANGLE.matcher(range);
        if (!m.matches()) throw invalid();
        int x = Columns.number(m.group(1)), y = Integer.parseInt(m.group(2));
        int right = m.group(3) == null ? x : Columns.number(m.group(3));
        int end = m.group(4) == null ? y : Integer.parseInt(m.group(4));
        if (right < x || end < y || right > 16384 || end > 1048576) throw invalid();
        Area a = new Area(x, y, right, end);
        if (operation == null
                || calculation()
                        && (a.width() != (operation == Operation.SUM ? 1 : 2)
                                || header && y == end))
            throw new InputException(
                    Lang.t(
                            "Select one column for a sum or two adjacent columns to compare totals."
                                    + " Include data rows.",
                            "Выберите один столбец для суммы или два соседних для сравнения итогов."
                                    + " Включите строки данных."));
        if (calculation()
                && (!unit.matches("[\\p{L}0-9₽$€£¥%²³/._-]{1,20}")
                        || !Secrecy.mask(unit).equals(unit)))
            throw new InputException(
                    Lang.t(
                            "Specify one unit for all values, e.g. RUB or kg.",
                            "Укажите общую единицу для всех значений, например RUB или кг."));
        if (!calculation() && (long) a.width() * a.height() > 65536) throw tooLarge();
        return a;
    }

    static IOException invalid() {
        return new InputException(
                Lang.t(
                        "Check the file, visible sheet and range, e.g. B2:D20.",
                        "Проверьте файл, видимый лист и диапазон, например B2:D20."));
    }

    static IOException tooLarge() {
        return new InputException(
                Lang.t(
                        "This selection is too large. Narrow the range or choose a calculation.",
                        "Выборка слишком велика. Уменьшите диапазон или выберите расчёт."));
    }

    static IOException unclear() {
        return new InputException(
                Lang.t(
                        "Select plain numbers in one unit. Check headers, currencies, dates, errors"
                                + " and formulas.",
                        "Выберите числа в одной единице. Проверьте заголовки, валюты, даты, ошибки"
                                + " и формулы."));
    }

    static IOException hidden() {
        return new InputException(
                Lang.t(
                        "This selection includes hidden data. Choose a visible range.",
                        "Выборка включает скрытые данные. Выберите видимый диапазон."));
    }
}
