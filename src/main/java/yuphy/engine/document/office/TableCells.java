// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import static yuphy.engine.document.office.TableRequest.*;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * The range is a sparse map for reading. Arithmetic retains only column accumulators and headers.
 */
final class TableCells {
    private static final int INDEX_LIMIT = 2 * 1024 * 1024;
    static final int FIELD_LIMIT = 1024 * 1024;
    private static final Pattern CONTROLS = Pattern.compile("\\p{Cntrl}");
    static final Pattern NUMBER =
            Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[Ee][+-]?[0-9]{1,3})?");
    final TableRequest request;
    final Area area;
    final BooleanSupplier current;
    final Map<Integer, String> strings = new HashMap<>();
    private final Map<Integer, Cell> data = new HashMap<>();
    private int remaining = INDEX_LIMIT;
    private final BigDecimal[] sums = {BigDecimal.ZERO, BigDecimal.ZERO};
    private final int[] count = new int[2];
    private final Secrecy.Masker mask = new Secrecy.Masker();

    private record Cell(String type, String value, int shared) {}

    TableCells(TableRequest request, Area area, BooleanSupplier current) {
        this.request = request;
        this.area = area;
        this.current = current;
    }

    void check() throws IOException {
        if (!current.getAsBoolean()) throw invalid();
    }

    private void charge(int size) throws IOException {
        remaining -= size;
        if (remaining < 0) throw tooLarge();
    }

    void resolve(int index, String value) throws IOException {
        charge(value.length() * 2);
        strings.put(index, value);
    }

    private int key(int row, int col) {
        return (row - area.top()) * area.width() + col - area.left();
    }

    private InputException problem(int row, int col, String message) {
        return new InputException(Columns.name(col) + row + " · " + message);
    }

    private InputException unitProblem(int row, int col) {
        return problem(
                row,
                col,
                Lang.t(
                        "Currency does not match the unit. Check the range or unit.",
                        "Валюта не совпадает с единицей расчёта. Проверьте диапазон и единицу."));
    }

    void add(int row, int col, String kind, String value, int shared, String currency)
            throws IOException {
        if (!area.includes(row, col)) throw invalid();
        if (value.length() > FIELD_LIMIT) throw tooLarge();
        if (request.calculation() && (!request.header() || row != area.top())) {
            if (kind.equals("empty")) return;
            if (kind.contains("formula") || kind.equals("missing cache"))
                throw problem(
                        row,
                        col,
                        Lang.t(
                                "A formula cannot be summed. Select plain numbers or read the"
                                        + " cells.",
                                "В расчёт попала формула. Выберите числа без формул или режим"
                                        + " «Ячейки»."));
            if (!kind.equals("number")
                    || shared >= 0
                    || value.length() > 128
                    || !NUMBER.matcher(value).matches())
                throw problem(
                        row,
                        col,
                        type(kind)
                                + Lang.t(
                                        ". Select plain numbers or mark the header row.",
                                        ". Выберите обычные числа или отметьте строку"
                                                + " заголовков."));
            if (!TableResult.consistent(currency.replace("[$", "["), request.unit()))
                throw unitProblem(row, col);
            int i = col - area.left();
            BigDecimal amount = new BigDecimal(value);
            if (Math.abs(amount.scale()) > 128) throw unclear();
            sums[i] = sums[i].add(amount);
            count[i]++;
            return;
        }
        charge(64 + value.length() * 2);
        if (shared >= 0) strings.put(shared, null);
        if (data.put(key(row, col), new Cell(kind, value, shared)) != null) throw invalid();
    }

    private String safe(Cell cell) throws IOException {
        String v = cell.shared < 0 ? cell.value : strings.get(cell.shared);
        if (v == null) throw invalid();
        String safe = mask.mask(v);
        if (!safe.equals(v)) return Lang.t("[redacted]", "[скрыто]");
        return CONTROLS.matcher(
                        v.replace("\\", "\\\\")
                                .replace("\r", "\\r")
                                .replace("\n", "\\n")
                                .replace("\t", "\\t"))
                .replaceAll(" ");
    }

    private static String type(String kind) {
        return switch (kind) {
            case "empty" -> Lang.t("empty", "пусто");
            case "number" -> Lang.t("number", "число");
            case "boolean" -> Lang.t("boolean", "логическое");
            case "date" -> Lang.t("date", "дата");
            case "date serial" -> Lang.t("date serial", "код даты");
            case "formatted" -> Lang.t("formatted number", "число с форматом");
            case "percentage" -> Lang.t("percentage fraction", "доля процента");
            case "error" -> Lang.t("error", "ошибка");
            case "formula" ->
                    Lang.t(
                            "formula, cached value may be stale",
                            "формула, сохранённое значение могло устареть");
            case "missing cache" -> Lang.t("formula, no value", "формула, нет значения");
            case "formula error" ->
                    Lang.t("formula error, cache may be stale", "ошибка формулы, кеш мог устареть");
            default -> Lang.t("text", "текст");
        };
    }

    TableResult finish() throws IOException {
        check();
        if (request.calculation()) return totals();
        var lines = new ArrayList<TableResult.Line>();
        int missing = 0, errors = 0, length = 0;
        for (int row = area.top(); row <= area.bottom(); row++) {
            check();
            for (int col = area.left(); col <= area.right(); col++) {
                Cell cell = data.get(key(row, col));
                String kind = cell == null ? "empty" : cell.type;
                String text = cell == null ? "" : safe(cell);
                if (kind.equals("empty") || kind.equals("text") && text.isEmpty()) missing++;
                if (kind.endsWith("error")) errors++;
                String label =
                        (request.header() && row == area.top()
                                        ? Lang.t("header · ", "заголовок · ")
                                        : "")
                                + type(kind);
                String address = Columns.name(col) + row;
                for (int from = 0; from < text.length() || from == 0; ) {
                    int end = Math.min(from + 8192, text.length());
                    if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1)))
                        end--;
                    String line =
                            (from == 0 ? label : Lang.t("continued", "продолжение"))
                                    + " · "
                                    + text.substring(from, end);
                    length += address.length() + line.length() + 2;
                    if (length > INDEX_LIMIT) throw tooLarge();
                    lines.add(new TableResult.Line(address, line));
                    if (end == text.length()) break;
                    from = end;
                }
            }
        }
        String info =
                Lang.t("Cells ", "Ячеек ")
                        + area.width() * area.height()
                        + Lang.t(" · blanks ", " · пустых ")
                        + missing
                        + Lang.t(" · errors ", " · ошибок ")
                        + errors;
        return new TableResult(request.address(), info, lines, List.of(), "", List.of(), List.of());
    }

    private TableResult totals() throws IOException {
        int rows = area.height() - (request.header() ? 1 : 0);
        StringBuilder result =
                new StringBuilder(
                        Lang.t(
                                "Column sums · blanks skipped · no rounding",
                                "Суммы по столбцам · пропуски исключены · без округления"));
        var numbers = new ArrayList<BigDecimal>();
        var counts = new ArrayList<Integer>();
        var blanks = new ArrayList<Integer>();
        var headers = new HashSet<String>();
        for (int i = 0; i < area.width(); i++) {
            int col = area.left() + i;
            if (count[i] == 0)
                throw problem(
                        area.top(),
                        col,
                        Lang.t(
                                "No numbers in the column. Check the range.",
                                "В столбце нет чисел. Проверьте диапазон."));
            result.append('\n').append(Columns.name(col));
            if (request.header()) {
                Cell header = data.get(key(area.top(), col));
                if (header == null || !header.type.equals("text")) throw unclear();
                String value = safe(header);
                if (value.isBlank()
                        || value.length() > 160
                        || value.startsWith("[")
                        || NUMBER.matcher(value).matches()) throw unclear();
                if (!headers.add(value.strip().toLowerCase(Locale.ROOT)))
                    throw problem(
                            area.top(),
                            col,
                            Lang.t(
                                    "Duplicate header. Check the columns.",
                                    "Заголовок повторяется. Проверьте столбцы."));
                if (!TableResult.consistent(value, request.unit()))
                    throw unitProblem(area.top(), col);
                result.append(" · ").append(value);
            }
            result.append(" = ")
                    .append(sums[i].toPlainString())
                    .append(' ')
                    .append(request.unit())
                    .append(Lang.t(" · numbers ", " · чисел "))
                    .append(count[i])
                    .append(Lang.t(" · blanks ", " · пропусков "))
                    .append(rows - count[i]);
            numbers.add(sums[i]);
            counts.add(count[i]);
            blanks.add(rows - count[i]);
        }
        if (area.width() == 2) {
            BigDecimal delta = sums[0].subtract(sums[1]);
            result.append('\n')
                    .append(Columns.name(area.left()))
                    .append(" − ")
                    .append(Columns.name(area.right()))
                    .append(" = ")
                    .append(delta.toPlainString())
                    .append(' ')
                    .append(request.unit());
            numbers.add(delta);
        }
        return new TableResult(
                request.address(),
                result.toString(),
                List.of(),
                numbers,
                request.unit(),
                counts,
                blanks);
    }
}
