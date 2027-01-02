// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.material;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.document.Documents;
import yuphy.engine.document.office.*;
import yuphy.engine.llm.MaterialRoute.*;

import java.io.IOException;
import java.util.function.BooleanSupplier;

public final class TableRead {
    private TableRead() {}

    public static boolean supported(String name) {
        return switch (Documents.extension(name)) {
            case "csv", "tsv", "xlsx", "xlsm" -> true;
            default -> false;
        };
    }

    private static boolean workbook(SourceRef source) {
        return Documents.extension(source.name()).startsWith("xls");
    }

    public static Part part(SourceRef source, TableRequest request) throws IOException {
        var area = request.area(workbook(source));
        return new Part(
                source.address(),
                Location.SHEET,
                request.address()
                        + "|"
                        + request.operation()
                        + "|"
                        + request.header()
                        + "|"
                        + request.unit(),
                area.top(),
                area.bottom(),
                false);
    }

    public static TableResult selected(
            SourceRef source, TableRequest request, Selection grant, Cancel cancel)
            throws IOException {
        Part part = part(source, request);
        if (!source.owner().recipient().equals(grant.recipient().connection())
                || !grant.permits(part)) throw SourceRef.denied();
        return read(source, request, () -> grant.permits(part), cancel);
    }

    public static String local(
            SourceRef source, TableRequest request, BooleanSupplier current, Cancel cancel)
            throws IOException {
        if (!request.calculation()) throw SourceRef.denied();
        return read(source, request, current, cancel).text();
    }

    private static TableResult read(
            SourceRef source, TableRequest request, BooleanSupplier current, Cancel cancel)
            throws IOException {
        if (!supported(source.name())
                || source.fingerprint().isEmpty()
                || source.origin() == SourceRef.Origin.PROFILE
                || source.origin() == SourceRef.Origin.SKILL) throw SourceRef.denied();
        BooleanSupplier allowed =
                () -> {
                    cancel.check();
                    return current.getAsBoolean();
                };
        return MaterialWork.run(
                cancel,
                0,
                () -> {
                    if (!allowed.getAsBoolean()) throw SourceRef.denied();
                    source.verify();
                    TableResult result;
                    try {
                        if (workbook(source))
                            result = TableReader.workbook(source.target(), request, allowed);
                        else
                            try (var in = source.open(cancel, allowed)) {
                                result =
                                        TableReader.delimited(
                                                in,
                                                Documents.extension(source.name()).equals("tsv"),
                                                request,
                                                allowed);
                            }
                    } catch (IOException | RuntimeException e) {
                        if (!allowed.getAsBoolean()) throw SourceRef.denied();
                        source.verify();
                        if (e instanceof TableRequest.InputException error) throw error;
                        throw new IOException(
                                Lang.t(
                                        "Check the file format, UTF-8 and selected cells.",
                                        "Проверьте формат файла, UTF-8 и выбранные ячейки."));
                    }
                    source.pin(cancel);
                    if (!allowed.getAsBoolean()) throw SourceRef.denied();
                    return result;
                });
    }
}
