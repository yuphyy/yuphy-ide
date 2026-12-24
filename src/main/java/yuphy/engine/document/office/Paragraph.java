// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.util.ArrayList;
import java.util.List;

import javax.xml.XMLConstants;

/** A paragraph of a Word document or of a slide. Its text lies in pieces of different looks. */
record Paragraph(Element element) {
    private static final String WORD_2010 = "http://schemas.microsoft.com/office/word/2010/wordml";

    private String namespace() {
        return element.getNamespaceURI();
    }

    private boolean is(Node node, String name) {
        return Xml.is(node, namespace(), name);
    }

    private Element child(Node parent, String name) {
        return Xml.first(parent, namespace(), name);
    }

    // ------------------------------------------------------------- reading --

    /**
     * Pieces of the text, also inside links; the text of a nested shape is not a part of the
     * paragraph.
     */
    private List<Element> pieces() {
        List<Element> out = new ArrayList<>();
        collect(element, out);
        return out;
    }

    private void collect(Node node, List<Element> out) {
        for (Node c = node.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c.getNodeType() != Node.ELEMENT_NODE || is(c, "p") || is(c, "del")) continue;
            if (isPiece(c)) out.add((Element) c);
            else if (!is(c, "pPr")) collect(c, out);
        }
    }

    /** A tab outside a run is a setting and not a letter. */
    private boolean isPiece(Node n) {
        return is(n, "t")
                || is(n, "br")
                || is(n, "cr")
                || is(n, "tab") && is(n.getParentNode(), "r");
    }

    private static boolean hasLetters(Element piece) {
        return piece.getLocalName().equals("t");
    }

    private static String textOf(Element piece) {
        return switch (piece.getLocalName()) {
            case "t" -> piece.getTextContent();
            case "tab" -> "\t";
            default -> "\n";
        };
    }

    String text() {
        StringBuilder s = new StringBuilder();
        for (Element piece : pieces()) s.append(textOf(piece));
        return s.toString();
    }

    /** The last piece with letters, or null. */
    Element lastPiece() {
        List<Element> all = pieces().stream().filter(Paragraph::hasLetters).toList();
        return all.isEmpty() ? null : all.get(all.size() - 1);
    }

    /** Where in a piece the letter number {@code at} of the paragraph stands. */
    int offsetIn(Element piece, int at) {
        int before = 0;
        for (Element p : pieces()) {
            if (p == piece) break;
            before += textOf(p).length();
        }
        return Math.max(0, Math.min(piece.getTextContent().length(), at - before));
    }

    // ------------------------------------------------------------ changing --

    static void set(Element piece, String text) {
        piece.setTextContent(text);
        if (Xml.WORD.equals(piece.getNamespaceURI()))
            piece.setAttributeNS(XMLConstants.XML_NS_URI, "xml:space", "preserve");
    }

    static void append(Element piece, String text) {
        set(piece, piece.getTextContent() + text);
    }

    /**
     * Cuts letters out.
     *
     * @return the piece where they began, or null when the paragraph has no pieces
     */
    Element cut(int from, int to) {
        Element start = null;
        int at = 0;
        for (Element piece : pieces()) {
            String s = textOf(piece);
            int end = at + s.length();
            boolean begins = from >= at && (from < end || from == end && to == from);
            if (start == null && begins && hasLetters(piece)) start = piece;
            int a = Math.max(from, at) - at, b = Math.min(to, end) - at;
            if (a < b) {
                if (hasLetters(piece)) set(piece, s.substring(0, a) + s.substring(b));
                else Xml.remove(piece);
            }
            at = end;
        }
        return start == null ? lastPiece() : start;
    }

    /** An empty piece at the end. */
    Element addPiece() {
        Element run = Xml.create(element, "r"), piece = Xml.create(element, "t");
        run.appendChild(piece);
        element.insertBefore(run, child(element, "endParaRPr"));
        return piece;
    }

    void insertAfter(Paragraph next) {
        element.getParentNode().insertBefore(next.element, element.getNextSibling());
    }

    /** An empty paragraph that looks like this one, with letters like the ones of the piece. */
    Paragraph emptyCopy(Element piece) {
        Paragraph copy = new Paragraph((Element) element.cloneNode(false));
        for (String id : List.of("paraId", "textId")) copy.element.removeAttributeNS(WORD_2010, id);
        Element settings = child(element, "pPr");
        if (settings != null) {
            Element own = (Element) settings.cloneNode(true);
            Element section = child(own, "sectPr");
            if (section != null) own.removeChild(section);
            copy.element.appendChild(own);
        }
        Element letters = copy.addPiece();
        Element look = piece.getParentNode() == null ? null : child(piece.getParentNode(), "rPr");
        if (look != null) letters.getParentNode().insertBefore(look.cloneNode(true), letters);
        return copy;
    }

    /** Takes the look of a style instead of the one it has. */
    void becomeStyled(String styleId) {
        Element settings = Xml.create(element, "pPr"), style = Xml.create(element, "pStyle");
        String prefix = element.getPrefix() == null ? "" : element.getPrefix() + ":";
        style.setAttributeNS(namespace(), prefix + "val", styleId);
        settings.appendChild(style);
        Element old = child(element, "pPr");
        if (old != null) element.replaceChild(settings, old);
        else element.insertBefore(settings, element.getFirstChild());
        for (Element run : Xml.children(element, namespace(), "r")) {
            Element look = child(run, "rPr");
            if (look != null) run.removeChild(look);
        }
    }

    /** Its cell or shape has other paragraphs, and it does not hold the settings of a section. */
    boolean canBeRemoved() {
        Element settings = child(element, "pPr");
        boolean section = settings != null && child(settings, "sectPr") != null;
        return !section && Xml.children(element.getParentNode(), namespace(), "p").size() > 1;
    }
}
