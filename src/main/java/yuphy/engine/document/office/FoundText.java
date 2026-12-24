// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import org.w3c.dom.Element;

import java.util.ArrayList;
import java.util.List;

/**
 * A place in a document: from a letter of one paragraph to a letter of the same one or of one of
 * the next.
 *
 * @param part of the file
 * @param paragraphs from the first to the last
 * @param from in the first paragraph
 * @param to in the last paragraph
 */
record FoundText(String part, List<Paragraph> paragraphs, int from, int to) {
    static List<FoundText> find(String part, List<Paragraph> group, String[] lines) {
        List<String> texts = group.stream().map(Paragraph::text).toList();
        return lines.length == 1
                ? findLine(part, group, texts, lines[0])
                : findLines(part, group, texts, lines);
    }

    private static List<FoundText> findLine(
            String part, List<Paragraph> group, List<String> texts, String line) {
        List<FoundText> found = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            String text = texts.get(i);
            for (int at = text.indexOf(line); at >= 0; at = text.indexOf(line, at + line.length()))
                found.add(new FoundText(part, List.of(group.get(i)), at, at + line.length()));
        }
        return found;
    }

    /** The first line must end its paragraph, the last must begin its own. */
    private static List<FoundText> findLines(
            String part, List<Paragraph> group, List<String> texts, String[] lines) {
        List<FoundText> found = new ArrayList<>();
        String first = lines[0].stripTrailing();
        if (first.isEmpty()) return found;
        for (int i = 0; i < texts.size(); i++) {
            String text = texts.get(i).stripTrailing();
            int last = text.endsWith(first) ? endOfLines(texts, i, lines) : -1;
            if (last < 0) continue;
            found.add(
                    new FoundText(
                            part,
                            List.copyOf(group.subList(i, last + 1)),
                            text.length() - first.length(),
                            lines[lines.length - 1].stripLeading().length()));
            i = last;
        }
        return found;
    }

    /**
     * Empty paragraphs between the lines do not matter.
     *
     * @return the paragraph with the last line, or -1 when the text goes on in another way
     */
    private static int endOfLines(List<String> texts, int begin, String[] lines) {
        int at = begin;
        for (int k = 1; k < lines.length; k++) {
            if (lines[k].isBlank()) continue;
            do at++;
            while (at < texts.size() && texts.get(at).isBlank());
            if (at >= texts.size()) return -1;
            boolean last = k == lines.length - 1;
            boolean goesOn =
                    last
                            ? texts.get(at).startsWith(lines[k].stripLeading())
                            : texts.get(at).strip().equals(lines[k].strip());
            if (!goesOn) return -1;
        }
        return at;
    }

    Paragraph begin() {
        return paragraphs.get(0);
    }

    /**
     * Takes the text out of its first paragraph.
     *
     * @return the piece where it began, or null when the paragraph has no pieces
     */
    Element cut() {
        return begin().cut(from, paragraphs.size() == 1 ? to : Integer.MAX_VALUE);
    }

    /**
     * Removes the paragraphs after the first one.
     *
     * @return what stood in the last of them after the text
     */
    String joinParagraphs() {
        if (paragraphs.size() == 1) return "";
        String last = paragraphs.get(paragraphs.size() - 1).text();
        for (Paragraph p : paragraphs.subList(1, paragraphs.size())) Xml.remove(p.element());
        return last.substring(Math.min(to, last.length()));
    }

    /** Removes the text, and the paragraph too when nothing is left in it. */
    void remove() {
        String tail = joinParagraphs();
        Paragraph p = begin();
        Element piece = cut();
        if (!tail.isEmpty() && piece != null) Paragraph.append(piece, tail);
        if (p.text().isBlank() && p.canBeRemoved()) Xml.remove(p.element());
    }
}
