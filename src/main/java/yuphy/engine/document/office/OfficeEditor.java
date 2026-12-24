// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Changes text in Word and PowerPoint files; the look of the text and everything around it stay as
 * they were.
 */
public final class OfficeEditor {
    /** Which file is changed: the parts with its text and the namespace of its paragraphs. */
    private enum Kind {
        WORD("word/(document|header\\d*|footer\\d*|footnotes|endnotes)\\.xml", Xml.WORD),
        SLIDES("ppt/(slides/slide|notesSlides/notesSlide)\\d+\\.xml", Xml.DRAWING);
        final String parts, namespace;

        Kind(String parts, String namespace) {
            this.parts = parts;
            this.namespace = namespace;
        }
    }

    private static final String WORD_STYLES = "word/styles.xml";
    private static final Pattern HEADING = Pattern.compile("(#{1,6})\\s+(.+)");

    /**
     * @param data null when nothing was replaced: the text was not found, or was found more than
     *     once and only one place was allowed
     * @param count of the places
     */
    public record Replaced(byte[] data, int count) {}

    private final OfficeFile file;
    private final Kind kind;
    private final Map<String, Document> documents = new LinkedHashMap<>();

    /** Ids of the styles of headings by their level. */
    private final Map<Integer, String> headings;

    private OfficeEditor(OfficeFile file, Kind kind) throws IOException {
        this.file = file;
        this.kind = kind;
        this.headings = kind == Kind.WORD ? headings(file) : Map.of();
        for (String part :
                file.names().stream().filter(p -> p.matches(kind.parts)).sorted().toList())
            documents.put(part, file.read(part));
    }

    /**
     * Replaces text in .docx or .pptx. {@code old} may take several paragraphs, one per line; so
     * may the new text.
     *
     * @param word it is a Word document and not a presentation
     */
    public static Replaced replace(
            byte[] file, boolean word, String old, String fresh, boolean everywhere)
            throws IOException {
        OfficeEditor editor = new OfficeEditor(OfficeFile.of(file), word ? Kind.WORD : Kind.SLIDES);
        List<FoundText> found = editor.find(old.strip().split("\n", -1));
        // Word keeps a second copy of a text box for old programs: it changes too, but is not
        // another place
        int count = (int) found.stream().filter(p -> !isCopy(p.begin().element())).count();
        if (count == 0 || count > 1 && !everywhere) return new Replaced(null, count);
        // from the end: earlier places in the same paragraph keep their offsets
        for (int i = found.size() - 1; i >= 0; i--) {
            if (fresh.isEmpty()) found.get(i).remove();
            else editor.put(found.get(i), fresh.strip().split("\n", -1));
        }
        return new Replaced(editor.save(found), count);
    }

    private static boolean isCopy(Node node) {
        for (Node n = node; n != null; n = n.getParentNode())
            if ("Fallback".equals(n.getLocalName())) return true;
        return false;
    }

    private List<FoundText> find(String[] lines) {
        List<FoundText> found = new ArrayList<>();
        documents.forEach((part, document) -> {
            for (List<Paragraph> group : groups(document))
                found.addAll(FoundText.find(part, group, lines));
        });
        return found;
    }

    /** Paragraphs that follow each other in the text, in a cell of a table or in a shape. */
    private List<List<Paragraph>> groups(Document document) {
        Map<Node, List<Paragraph>> byParent = new LinkedHashMap<>();
        for (Element p : Xml.all(document, kind.namespace, "p"))
            byParent.computeIfAbsent(p.getParentNode(), k -> new ArrayList<>())
                    .add(new Paragraph(p));
        return List.copyOf(byParent.values());
    }

    private byte[] save(List<FoundText> found) throws IOException {
        for (String part : found.stream().map(FoundText::part).distinct().toList())
            file.put(part, documents.get(part));
        return file.zip();
    }

    // ------------------------------------------------------------ new text --

    private void put(FoundText place, String[] lines) {
        Paragraph first = place.begin();
        String tail = place.joinParagraphs();
        Element piece = place.cut();
        // an empty paragraph cannot be found, but a formula or a field may stand here
        if (piece == null) piece = first.addPiece();
        if (lines.length == 1) {
            int cut = first.offsetIn(piece, place.from());
            String now = piece.getTextContent();
            Paragraph.set(piece, now.substring(0, cut) + lines[0] + now.substring(cut) + tail);
            return;
        }
        // the rest of the paragraph moves to the end of the last new one
        String text = first.text();
        String rest = text.substring(Math.min(place.from(), text.length())) + tail;
        first.cut(place.from(), Integer.MAX_VALUE);
        Paragraph.append(piece, asHeading(first, lines[0]));
        Paragraph last = first;
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].isBlank()) continue;
            Paragraph next = first.emptyCopy(piece);
            last.insertAfter(next);
            Element letters = next.lastPiece();
            Paragraph.set(letters, asHeading(next, lines[i]));
            last = next;
        }
        if (!rest.isEmpty()) Paragraph.append(last.lastPiece(), rest);
    }

    /**
     * "## Title" becomes a heading when the document has such a style. Returns the text without the
     * marks.
     */
    private String asHeading(Paragraph p, String line) {
        Matcher m = HEADING.matcher(line);
        String style = m.matches() ? headings.get(m.group(1).length()) : null;
        if (style == null) return line;
        p.becomeStyled(style);
        return m.group(2);
    }

    /** Word translates the ids of styles, but not their names. */
    private static Map<Integer, String> headings(OfficeFile file) throws IOException {
        Map<Integer, String> out = new HashMap<>();
        if (!file.has(WORD_STYLES)) return out;
        for (Element style : Xml.all(file.read(WORD_STYLES), Xml.WORD, "style")) {
            Element name = Xml.first(style, Xml.WORD, "name");
            if (name == null) continue;
            String s = name.getAttributeNS(Xml.WORD, "val").toLowerCase(Locale.ROOT);
            if (s.matches("heading [1-6]"))
                out.put(
                        Integer.parseInt(s.substring(s.length() - 1)),
                        style.getAttributeNS(Xml.WORD, "styleId"));
        }
        return out;
    }
}
