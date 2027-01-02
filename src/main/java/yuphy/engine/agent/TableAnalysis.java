// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.document.office.TableRequest;
import yuphy.engine.document.office.TableResult;
import yuphy.engine.llm.MaterialRoute.*;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.material.SourceRef;
import yuphy.engine.material.TableRead;

import java.io.IOException;
import java.util.*;
import java.util.function.BooleanSupplier;

/** The model can comment on a local total. It cannot supply or replace it. */
final class TableAnalysis {
    private TableAnalysis() {}

    static void requirePlainSource(String name, String extension) throws IOException {
        if (TableRead.supported(name))
            throw new IOException(
                    Lang.t("Choose an explicit cell range.", "Укажите диапазон ячеек."));
        if (Set.of("xls", "ods").contains(extension))
            throw new IOException(
                    Lang.t(
                            "Export the permitted cells to text first.",
                            "Сначала сохраните разрешённые ячейки в текст."));
        if (yuphy.engine.document.Documents.isForeign(name))
            throw new IOException(
                    Lang.t(
                            "Unsupported format. Export to DOCX or PPTX first.",
                            "Формат не поддерживается. Сначала сохраните в DOCX или PPTX."));
    }

    static AnalysisSource prepare(
            SourceRef source,
            ProviderProfile profile,
            Mode requested,
            String question,
            TableRequest request,
            BooleanSupplier current,
            Cancel cancel,
            EvidencePlan plan)
            throws IOException {
        if (requested == Mode.NATIVE)
            throw new IOException(
                    Lang.t(
                            "Original tables cannot be shared. Select a range and Auto, Hybrid or"
                                    + " Assisted.",
                            "Таблицу целиком передавать нельзя. Выберите диапазон и Auto, Hybrid"
                                    + " или Assisted."));
        var intent = AnalysisIntent.of(question);
        if (intent.visual())
            throw new IOException(
                    Lang.t(
                            "Cells cannot verify a chart. Attach the chart as a separate image.",
                            "По ячейкам нельзя проверить диаграмму. Приложите её отдельным"
                                    + " изображением."));
        if (!request.calculation() && intent.compute())
            throw new IOException(
                    Lang.t(
                            "Choose a sum or compare two column totals and specify units.",
                            "Выберите сумму или сравнение итогов двух столбцов и укажите"
                                    + " единицу."));
        var part = TableRead.part(source, request);
        var grant =
                new Selection(
                        profile.identity(),
                        source.address(),
                        Set.of(part),
                        Set.of(part),
                        false,
                        current);
        var format = plan.resolve(requested);
        boolean excerpt = format != EvidencePlan.Format.FREE;
        if (excerpt && (request.calculation() || requested == Mode.HYBRID))
            throw new IOException(
                    Lang.t(
                            "Choose a free answer for this calculation or Hybrid.",
                            "Для этого расчёта или Hybrid выберите свободный ответ."));
        TableResult table = TableRead.selected(source, request, grant, cancel);
        Mode mode =
                requested != Mode.AUTO
                        ? requested
                        : excerpt || request.calculation() ? Mode.ASSISTED : Mode.HYBRID;
        var search = excerpt ? plan.search(format) : null;
        StringBuilder text = new StringBuilder(table.text());
        String prefix = request.sheet().isEmpty() ? "" : request.sheet() + "!";
        for (var line : table.lines()) {
            cancel.check();
            if (search != null)
                search.office(prefix + line.address(), line.value(), false, false, cancel);
            else text.append('\n').append(line.address()).append(" · ").append(line.value());
        }
        var selected = search == null ? null : plan.finish(search, false);
        if (selected != null) text = new StringBuilder(selected.data());
        if (!AnalysisWindow.space(text.length() * 2L)) throw AnalysisSource.narrow();
        String notice =
                Lang.t(
                        "Selected cells only · charts not checked",
                        "Только выбранные ячейки · диаграммы не проверялись");
        var prepared =
                new AnalysisSource(
                        source,
                        grant,
                        part,
                        requested,
                        mode,
                        text.toString(),
                        table.address(),
                        notice,
                        true,
                        false,
                        ProviderProfile.Feature.SHEET_ROWS,
                        profile,
                        null);
        prepared.evidence = selected;
        prepared.tableQuestion = question;
        if (request.calculation()) prepared.calculation = table;
        return prepared;
    }

    static CheckedAnswer verify(
            CheckedAnswer answer, List<AnalysisSource> files, Set<String> sent, String part) {
        var text = new StringBuilder();
        List<CheckedAnswer.Link> links = new ArrayList<>(answer.links());
        boolean difference = false;
        for (int i = 0; i < files.size(); i++) {
            var file = files.get(i);
            var result = file.calculation;
            if (result == null) continue;
            String id = "S" + (i + 1);
            String address = file.name() + " · " + result.address();
            text.append(Lang.t("IDE calculation · ", "Расчёт IDE · "))
                    .append(address)
                    .append('\n')
                    .append(result.summary())
                    .append('\n');
            if (!sent.contains(id))
                text.append(
                                Lang.t(
                                        "Result not shared with the model.",
                                        "Результат не передавался модели."))
                        .append('\n');
            else difference |= result.differs(answer.text());
            links.add(
                    new CheckedAnswer.Link(
                            part,
                            "total-" + id,
                            id,
                            file.version(),
                            address,
                            CheckedAnswer.Match.COORDINATE,
                            true,
                            Lang.t("Selected cells only", "Только выбранные ячейки")));
        }
        if (text.isEmpty()) return answer;
        if (difference)
            text.append(
                            Lang.t(
                                    "Some numbers in the reply differ from the IDE totals. Check"
                                            + " the explanation.",
                                    "Часть чисел в ответе отличается от итогов IDE. Проверьте"
                                            + " объяснение."))
                    .append('\n');
        text.append(
                        Lang.t(
                                "\nModel explanation · unverified\n",
                                "\nОбъяснение модели · не проверено\n"))
                .append(answer.text());
        return new CheckedAnswer(answer.kind(), text.toString(), links);
    }
}
