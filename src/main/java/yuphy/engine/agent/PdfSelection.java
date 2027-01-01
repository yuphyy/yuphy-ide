// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Lang;
import yuphy.engine.llm.MaterialRoute.*;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.llm.ProviderProfile.Feature;
import yuphy.engine.material.SourceRef;

import java.io.IOException;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/** Question hints may narrow an attachment. They cannot widen an explicit selection. */
record PdfSelection(Selection grant, List<Part> parts, int image, boolean all) {
    private static final Pattern PAGE =
            Pattern.compile(
                    "(?iu)(?<!\\p{L})(?:"
                            + Lang.both("pages?|p\\.", "стр(?:аниц[а-я]*)?\\.?")
                                    .replace('\u0001', '|')
                            + ")\\s*(\\d{1,8})(?!\\d)");
    private static final Pattern NEXT =
            Pattern.compile(
                    "(?iu)\\G\\s*(?:,|"
                            + Lang.both("and", "и").replace('\u0001', '|')
                            + ")\\s*(\\d{1,8})(?!\\d)");

    static List<Integer> references(String question, int count) {
        var result = new LinkedHashSet<Integer>();
        var pages = PAGE.matcher(question);
        while (pages.find() && result.size() < 32) {
            int number = Integer.parseInt(pages.group(1));
            if (number > 0 && number <= count) result.add(number);
        }
        return List.copyOf(result);
    }

    static PdfSelection choose(
            SourceRef source,
            ProviderProfile profile,
            Mode mode,
            String question,
            String pages,
            int picture,
            BooleanSupplier current)
            throws IOException {
        if (mode == Mode.NATIVE)
            throw new IOException(
                    Lang.t(
                            "Direct PDF input is not confirmed. Choose Auto or Hybrid.",
                            "Приём PDF целиком не подтверждён. Выберите Auto или Hybrid."));
        if (picture < 0) throw range();
        boolean visual = picture > 0 || AnalysisIntent.of(question).visual();
        if (visual && (mode == Mode.ASSISTED || !profile.supports(Feature.VISION)))
            throw new IOException(
                    Lang.t(
                            "Text cannot establish arrow direction. Use Vision in Auto or Hybrid,"
                                    + " or ask separately about the exception.",
                            "По тексту нельзя определить направление стрелки. Нужен Vision в Auto"
                                    + " или Hybrid. Можно отдельно спросить об исключении."));
        var selected = new TreeSet<Integer>();
        boolean explicit = !pages.isBlank();
        if (explicit) {
            if (pages.length() > 4096) throw range();
            for (var entry : pages.split(",", -1)) {
                String[] ends = entry.strip().split("\\s*[-–]\\s*", -1);
                if (ends.length > 2) throw range();
                int first = number(ends[0]), last = number(ends[ends.length - 1]);
                if (first > last || last - first >= 4096) throw range();
                for (int page = first; page <= last; page++)
                    if (!selected.add(page) || selected.size() > 4096) throw range();
            }
        }
        if (visual) {
            var refs = PAGE.matcher(question);
            while (refs.find()) {
                int page = number(refs.group(1));
                if (picture == 0) picture = page;
                var list = NEXT.matcher(question).region(refs.end(), question.length());
                while (true) {
                    if (explicit && !selected.contains(page)) throw range();
                    selected.add(page);
                    if (selected.size() > 4096) throw range();
                    if (!list.find()) break;
                    page = number(list.group(1));
                }
            }
            if (picture == 0 && selected.size() == 1) picture = selected.first();
            if (picture == 0)
                throw new IOException(
                        Lang.t(
                                "Specify the page with the diagram.",
                                "Укажите страницу со схемой."));
            if (explicit && !selected.contains(picture)) throw range();
            selected.add(picture);
        }
        List<Part> parts = new ArrayList<>();
        var address = source.address();
        if (selected.isEmpty())
            parts.add(new Part(address, Location.PAGE, "text", 1, Integer.MAX_VALUE, false));
        for (int page : selected)
            parts.add(
                    new Part(
                            address,
                            Location.PAGE,
                            page == picture ? "image" : "text",
                            page,
                            page,
                            false));
        var permissions = Set.copyOf(parts);
        return new PdfSelection(
                new Selection(
                        profile.identity(), address, permissions, permissions, false, current),
                List.copyOf(parts),
                picture,
                selected.isEmpty());
    }

    private static int number(String value) throws IOException {
        if (!value.matches("[1-9][0-9]{0,7}")) throw range();
        return Integer.parseInt(value);
    }

    private static IOException range() {
        return new IOException(
                Lang.t(
                        "Check the PDF selection. Include only the required pages, for example"
                                + " 7,90.",
                        "Проверьте выбор страниц PDF. Укажите только нужные страницы, например"
                                + " 7,90."));
    }
}
