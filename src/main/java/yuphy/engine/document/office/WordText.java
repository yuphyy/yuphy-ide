// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.io.IOException;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Text of a Word document with its notes, headers and footers. */
final class WordText {
    static final String MAIN = "word/document.xml";

    private WordText() {}

    static String of(ZipFile zip) throws IOException {
        StringBuilder out = new StringBuilder(MarkupText.of(zip, MAIN));
        for (String notes : List.of("footnotes", "endnotes")) {
            String part = "word/" + notes + ".xml";
            if (zip.getEntry(part) == null || out.length() > OfficeText.MAX_TEXT) continue;
            out.append("\n=== ").append(notes).append(" ===\n").append(MarkupText.of(zip, part));
        }
        edges(zip).forEach(out::append);
        return out.toString();
    }

    /** Headers and footers; most sections repeat the same one. */
    private static Set<String> edges(ZipFile zip) throws IOException {
        List<String> parts =
                zip.stream()
                        .map(ZipEntry::getName)
                        .filter(name -> name.matches("word/(header|footer)\\d*\\.xml"))
                        .sorted(Comparator.reverseOrder())
                        .toList();
        Set<String> out = new LinkedHashSet<>();
        for (String part : parts) {
            String text = MarkupText.of(zip, part).strip();
            boolean onlyPageNumber = text.matches("\\d+");
            if (!text.isEmpty() && !onlyPageNumber)
                out.add(
                        "\n=== %s ===\n%s\n"
                                .formatted(part.contains("header") ? "header" : "footer", text));
        }
        return out;
    }
}
