// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import static yuphy.engine.document.office.TableRequest.*;

import yuphy.engine.common.Lang;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

public final class TableReader {
    private TableReader() {}

    public static TableResult workbook(Path path, TableRequest request, BooleanSupplier current)
            throws IOException {
        var cells = new TableCells(request, request.area(true), current);
        WorkbookRange.read(path, cells);
        return cells.finish();
    }

    public static TableResult delimited(
            InputStream in, boolean tsv, TableRequest request, BooleanSupplier current)
            throws IOException {
        var cells = new TableCells(request, request.area(false), current);
        try (var reader =
                new BufferedReader(
                        new InputStreamReader(in, StandardCharsets.UTF_8.newDecoder()), 32768)) {
            parse(reader, tsv ? '\t' : ',', cells);
        }
        return cells.finish();
    }

    /** Count logical records, including empty ones. Only buffer explicitly selected fields. */
    private static void parse(Reader reader, char separator, TableCells cells) throws IOException {
        int row = 1, column = 1;
        boolean quoted = false, closed = false, start = true, cr = false;
        StringBuilder value = new StringBuilder();
        long position = 0;
        for (; ; ) {
            int c = reader.read();
            if (position++ == 0 && c == 0xfeff) continue;
            if ((position & 8191) == 0) cells.check();
            if (cr && c == '\n') {
                cr = false;
                continue;
            }
            cr = false;
            boolean keep = cells.area.includes(row, column);
            if (c == 0 || c == -1 && quoted) throw malformed();
            if (quoted) {
                if (c == '"') {
                    quoted = false;
                    closed = true;
                    continue;
                }
            } else if (c == '"') {
                if (!start && !closed) throw malformed();
                quoted = true;
                start = false;
                if (!closed) continue;
                closed = false;
            } else if (c == separator || c == '\n' || c == '\r' || c == -1) {
                if (c == -1 && start && column == 1) break;
                if (keep) add(cells, row, column, value.toString());
                value.setLength(0);
                start = true;
                closed = false;
                if (c == separator) {
                    if (++column > 16384) throw malformed();
                    continue;
                }
                cr = c == '\r';
                row++;
                column = 1;
                if (c == -1 || row > cells.area.bottom()) break;
                continue;
            } else if (closed) throw malformed();
            start = false;
            if (keep) {
                if (value.length() >= TableCells.FIELD_LIMIT) throw tooLarge();
                value.append((char) c);
            }
        }
        if (row <= cells.area.bottom()) throw invalid();
    }

    private static void add(TableCells cells, int row, int col, String text) throws IOException {
        String v = text.strip();
        if (v.isEmpty()) {
            cells.add(row, col, "empty", "", -1, "");
            return;
        }
        boolean number = v.length() <= 128 && TableCells.NUMBER.matcher(v).matches();
        if (!number && "=+-@".indexOf(v.charAt(0)) >= 0) {
            cells.add(row, col, "missing cache", "", -1, "");
            return;
        }
        cells.add(row, col, number ? "number" : "text", number ? v : text, -1, "");
    }

    private static IOException malformed() {
        return new InputException(
                Lang.t(
                        "Check UTF-8, separators and paired quotes.",
                        "Проверьте UTF-8, разделители и парные кавычки."));
    }
}
