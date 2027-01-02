// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Lang;

import java.util.Locale;

/** Local hints only. No model probe and no inference of permissions from the question. */
record AnalysisIntent(boolean simple, boolean compute, boolean complete, boolean visual) {
    private static final java.util.regex.Pattern GRAPH =
            java.util.regex.Pattern.compile(
                    "(?<!\\p{L})(?:" + Lang.both("graph", "график").replace('\u0001', '|') + ")");

    static AnalysisIntent of(String question) {
        String q = question.toLowerCase(Locale.ROOT);

        boolean simple =
                contains(
                        q,
                        Lang.both("find ", "найд"),
                        Lang.both("look up", "найти"),
                        Lang.both("where ", "где "),
                        Lang.both("show line", "покажи строк"));
        boolean compute =
                contains(
                        q,
                        Lang.both("sum ", "сумм"),
                        Lang.both("calculate", "посчита"),
                        Lang.both("compare", "сравни"),
                        Lang.both("compute", "вычисл"));
        boolean complete =
                contains(
                        q,
                        Lang.both("entire", "целиком"),
                        Lang.both("all ", "все "),
                        Lang.both("exception", "исключен"),
                        Lang.both("unit", "единиц"),
                        Lang.both("every ", "весь "),
                        Lang.both("whole", "полност"),
                        Lang.both("time", "время"),
                        Lang.both("exact", "точн"));
        boolean visual =
                GRAPH.matcher(q).find()
                        || contains(
                                q,
                                Lang.both("diagram", "диаграмм"),
                                Lang.both("arrow", "стрел"),
                                Lang.both("chart", "схем"),
                                Lang.both("picture", "рисун"));
        return new AnalysisIntent(simple, compute, complete, visual);
    }

    static boolean hasEvidence(String value) {
        return value.lines()
                .anyMatch(line ->
                        !line.isBlank()
                                && !line.matches("=== Page [0-9]+ ===")
                                && !line.equals("=== Form fields ===")
                                && !line.startsWith("(There is almost no text in this PDF:"));
    }

    private static boolean contains(String question, String... terms) {
        for (String term : terms) if (Lang.contains(term, question)) return true;
        return false;
    }
}
