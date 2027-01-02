// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import com.google.gson.JsonPrimitive;

import yuphy.engine.agent.CheckedAnswer.*;
import yuphy.engine.agent.EvidencePlan.*;
import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;
import yuphy.engine.llm.LlmException;

import java.util.*;
import java.util.regex.Pattern;

/** Only source data in the current request can supply a quote, version or address. */
final class AnswerEvidence {
    private static final Pattern CLAIM = Pattern.compile("\\[(F[0-9]{2,})] (.+)");
    private static final Pattern QUOTE = Pattern.compile("[\"«“]([^\"»”\\n]{3,})[\"»”]");
    private static final Pattern NUMBER =
            Pattern.compile("(?<![\\p{L}\\p{N}])[-+]?\\d+(?:[.,:]\\d+)*(?![\\p{L}\\p{N}])");
    private final String part = UUID.randomUUID().toString();
    private final List<AnalysisSource> files;
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final String target, subject;
    private final boolean json;
    private final Format format;

    private record Entry(String source, AnalysisSource file, Fragment fragment) {
        String address() {
            String ref = fragment.line();
            if (Lang.russian() && ref.startsWith("p. "))
                ref = Lang.t("p. ", "стр. ") + ref.substring(3);
            return file.name()
                    + " · "
                    + ref
                    + (fragment.clause().isEmpty()
                            ? ""
                            : Lang.t(" · § ", " · п. ") + fragment.clause());
        }

        String quote() {
            var value = fragment.text().strip();
            if (!fragment.clause().isEmpty())
                value =
                        value.replaceFirst(
                                "^" + Pattern.quote(fragment.clause()) + "[.)]?\\s+", "");
            return "«" + value + "»\n" + address() + " · " + source;
        }
    }

    AnswerEvidence(List<AnalysisSource> files, String question, boolean json) throws LlmException {
        this.files = files;
        this.json = json;
        if (json && files.stream().anyMatch(f -> f.calculation != null))
            throw new LlmException(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                            "Turn off JSON to compare totals.",
                            "Снимите JSON для сопоставления итогов."));
        subject = question.toLowerCase(Locale.ROOT);
        target = EvidenceSearch.target(subject);
        var first = files.getFirst().evidence();
        format = first == null ? Format.FREE : first.format();
        if (format == Format.SUMMARY && json)
            throw new LlmException(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                            "Choose either a cited summary or JSON.",
                            "Выберите сводку с источниками или JSON."));
        int number = 0;
        for (var file : files) {
            String name = "S" + (++number);
            var selection = file.evidence();
            if (selection == null && first == null) continue;
            if (selection == null
                    || selection.format() != format
                    || !selection.request().equals(question)) throw invalid();
            for (var f : selection.fragments())
                if (entries.put(f.id(), new Entry(name, file, f)) != null) throw invalid();
        }
    }

    Format format() {
        return format;
    }

    boolean strict() {
        return format != Format.FREE;
    }

    String rule() {
        if (!strict()) return "";
        if (format == Format.SUMMARY)
            return "Return only lines of the form [F02] Exact excerpt. Copy the relevant sentences"
                    + " verbatim. Preserve conflicting clauses and exceptions. Use only supplied"
                    + " IDs.";
        return "Match the requested subject and exact location. "
                + (json
                        ? "Return only {\"status\":\"found\",\"sourceId\":\"F02\"} with an actual"
                                + " ID or {\"status\":\"not_found\",\"sourceId\":null}."
                        : "Return just one supplied fragment ID, or NONE if no fragment supports"
                                + " the answer.");
    }

    static LlmException invalid() {
        return new LlmException(
                LlmException.Kind.BAD_REQUEST,
                Lang.t(
                        "Could not verify the model’s answer. Inspect the excerpts.",
                        "Не удалось проверить ответ модели. Посмотрите найденные фрагменты."));
    }

    private String parse(String value) throws LlmException {
        if (!json) return value.strip();
        if (!Json.uniqueObject(value)) throw invalid();
        var object = Json.parse(value);
        if (object == null || !object.keySet().equals(Set.of("status", "sourceId")))
            throw invalid();
        var id = object.get("sourceId");
        if (new JsonPrimitive("not_found").equals(object.get("status")) && id.isJsonNull())
            return "NONE";
        if (new JsonPrimitive("found").equals(object.get("status"))
                && id instanceof JsonPrimitive p
                && p.isString()
                && entries.containsKey(p.getAsString())) return p.getAsString();
        throw invalid();
    }

    CheckedAnswer verify(String value, Set<String> sent) throws LlmException {
        var answer = TableAnalysis.verify(checked(value, sent), files, sent, part);
        for (int i = 0; i < files.size(); i++) {
            var file = files.get(i);
            if (file.office()
                    && !file.image()
                    && sent.contains("S" + (i + 1))
                    && (!json || strict())) {
                return new CheckedAnswer(
                        answer.kind(),
                        answer.text()
                                + "\n"
                                + Lang.t(
                                        "Office graphics were not checked.",
                                        "Рисунки Office не проверялись."),
                        answer.links());
            }
        }
        return answer;
    }

    private CheckedAnswer checked(String value, Set<String> sent) throws LlmException {
        if (!strict()) return free(value, sent);
        if (format == Format.SUMMARY) return summary(value, sent);
        String id = parse(value);
        if (id.equals("NONE"))
            return new CheckedAnswer(
                    Kind.NONE,
                    Lang.t(
                            "The model found no supporting excerpt in the submitted data.",
                            "Модель не нашла подтверждения в переданных фрагментах."),
                    List.of());
        Entry entry = entries.get(id);
        if (entry == null || !sent.contains(entry.source)) throw invalid();
        var found = entry.fragment;
        boolean same = !target.isEmpty() && found.clause().equals(target);
        boolean uncertain =
                entry.file.evidence().missingException()
                        || found.context()
                        || !same
                        || !matchesSubject(found.text());
        var references = new ArrayList<Link>();
        references.add(link(entry, uncertain ? Match.ASSUMPTION : Match.COORDINATE));
        String title =
                uncertain
                        ? Lang.t("Fragment selected by the model", "Фрагмент, выбранный моделью")
                        : Lang.t(
                                "Matching section · check the meaning",
                                "Пункт совпадает · проверьте смысл");
        if (!same && !target.isEmpty() && !found.clause().isEmpty() && target.matches("[\\d.]+"))
            title += Lang.t(" · section differs", " · номер пункта отличается");
        if (entry.file.evidence().missingException()) title += missing();
        StringBuilder text = new StringBuilder(title + "\n" + entry.quote());
        for (var other : entries.values()) {
            if (other == entry || !sent.contains(other.source)) continue;
            if ((!found.clause().isEmpty() && found.clause().equals(other.fragment.clause()))
                    || other.fragment.exception()) {
                text.append(Lang.t("\n\nCompare with\n", "\n\nСопоставьте с\n"))
                        .append(other.quote());
                references.add(link(other, Match.TEXT));
            }
        }
        return new CheckedAnswer(
                uncertain ? Kind.SELECTED : Kind.EXACT, text.toString(), references);
    }

    private boolean matchesSubject(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        boolean askingReply =
                Lang.contains(Lang.both("reply", "ответ"), subject) || subject.contains("response");
        if (askingReply)
            return Lang.contains(Lang.both("repl", "ответ"), lower)
                    || lower.contains("respond")
                    || lower.contains("response");
        if (Lang.contains(Lang.both("regist", "регистрац"), subject))
            return Lang.contains(Lang.both("regist", "регистр"), lower);
        return false;
    }

    private Link link(Entry entry, Match match) {
        boolean gap = entry.file.evidence().missingException();
        return new Link(
                part,
                entry.fragment.id(),
                entry.source,
                entry.file.version(),
                entry.address(),
                match,
                gap,
                gap
                        ? missing()
                        : match == Match.ASSUMPTION
                                ? Lang.t("Check the selection.", "Проверьте выбор.")
                                : "");
    }

    private static String missing() {
        return Lang.t(
                " · some data is missing. Check exceptions.",
                " · часть данных отсутствует. Проверьте исключения.");
    }

    private CheckedAnswer summary(String result, Set<String> sent) throws LlmException {
        var accepted = new LinkedHashSet<Entry>();
        boolean incomplete = files.stream().anyMatch(AnalysisSource::partial);
        for (var line : result.strip().lines().toList()) {
            var m = CLAIM.matcher(line.strip());
            if (!m.matches()) {
                incomplete = true;
                continue;
            }
            Entry e = entries.get(m.group(1));
            if (e == null
                    || !sent.contains(e.source)
                    || e.file.evidence().missingException()
                    || !e.fragment.text().strip().equals(m.group(2).strip())) {
                incomplete = true;
                continue;
            }
            accepted.add(e);
        }
        if (accepted.isEmpty()) throw invalid();
        Set<String> clauses = new HashSet<>();
        for (var entry : accepted)
            if (!entry.fragment.clause().isEmpty()) clauses.add(entry.fragment.clause());
        for (var e : entries.values()) {
            if (sent.contains(e.source)
                    && !e.file.evidence().missingException()
                    && (e.fragment.exception() || clauses.contains(e.fragment.clause())))
                accepted.add(e);
        }
        String text = String.join("\n\n", accepted.stream().map(Entry::quote).toList());
        if (incomplete)
            text =
                    Lang.t(
                                    "Partial summary. Only matching excerpts are shown.",
                                    "Неполная сводка. Показаны только совпавшие выдержки.")
                            + "\n"
                            + text;
        return new CheckedAnswer(
                Kind.SUMMARY, text, accepted.stream().map(e -> link(e, Match.TEXT)).toList());
    }

    private CheckedAnswer free(String value, Set<String> sent) {
        List<String> pictures = new ArrayList<>();
        List<Link> references = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            String id = "S" + (i + 1);
            if (!sent.contains(id)) continue;
            var file = files.get(i);
            if (file.image() || file.originalPdf()) {
                pictures.add(
                        id
                                + " · "
                                + file.name()
                                + (file.visualPage() == 0 && !file.office()
                                        ? ""
                                        : " · " + file.address()));
                if (file.office()) {
                    references.add(
                            new Link(
                                    part,
                                    "embedded-" + id,
                                    id,
                                    file.version(),
                                    file.name() + " · " + file.address(),
                                    Match.ASSUMPTION,
                                    true,
                                    Lang.t("Embedded picture only", "Только встроенный рисунок")));
                } else if (file.originalPdf()) {
                    for (int page : file.pages())
                        references.add(
                                new Link(
                                        part,
                                        "page-" + page,
                                        id,
                                        file.version(),
                                        file.name() + " · " + PdfAnalysis.page(page),
                                        Match.ASSUMPTION,
                                        false,
                                        Lang.t(
                                                "Page in the question. Check the original.",
                                                "Страница из вопроса. Сверьте с оригиналом.")));
                } else if (file.visualPage() != 0) {
                    references.add(
                            new Link(
                                    part,
                                    "image-" + file.visualPage(),
                                    id,
                                    file.version(),
                                    file.name() + " · " + PdfAnalysis.page(file.visualPage()),
                                    Match.ASSUMPTION,
                                    false,
                                    Lang.t("Visual interpretation", "Визуальная интерпретация")));
                    for (int page : file.pages())
                        references.add(
                                new Link(
                                        part,
                                        "text-" + page,
                                        id,
                                        file.version(),
                                        file.name() + " · " + PdfAnalysis.page(page),
                                        Match.TEXT,
                                        false,
                                        ""));
                }
            } else texts.add(file.preview());
        }
        if (!pictures.isEmpty())
            return new CheckedAnswer(
                    Kind.INTERPRETATION,
                    Lang.t("Model interpretation", "Интерпретация модели")
                            + " · "
                            + String.join(", ", pictures)
                            + "\n"
                            + value,
                    List.copyOf(references));
        if (!json && !supported(value, texts))
            value =
                    Lang.t(
                                    "Check the quotes or numbers against the sources.",
                                    "Сверьте цитаты или числа с источниками.")
                            + "\n"
                            + value;
        return new CheckedAnswer(Kind.FREE, value, List.of());
    }

    private static boolean supported(String value, List<String> sources) {
        var quotes = QUOTE.matcher(value);
        int count = 0;
        while (quotes.find()) {
            if (++count > 32 || sources.stream().noneMatch(s -> s.contains(quotes.group(1))))
                return false;
        }
        Set<String> wanted = new HashSet<>();
        var numbers = NUMBER.matcher(value);
        while (numbers.find()) {
            if (wanted.size() >= 128) return false;
            wanted.add(numbers.group());
        }
        for (var source : sources) {
            var found = NUMBER.matcher(source);
            while (!wanted.isEmpty() && found.find()) wanted.remove(found.group());
        }
        return wanted.isEmpty();
    }
}
