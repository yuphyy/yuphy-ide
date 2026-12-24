// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

/** Reads, writes and searches XML. */
final class Xml {
    static final String RELATIONSHIPS =
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    static final String PACKAGE = "http://schemas.openxmlformats.org/package/2006/relationships";
    static final String WORD = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    static final String DRAWING = "http://schemas.openxmlformats.org/drawingml/2006/main";
    static final String WORKBOOK = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";

    private static final String DECLARATION =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";
    private static final Pattern BETWEEN_TAGS = Pattern.compile(">\\s+<");

    private Xml() {}

    /**
     * A part that is the same in every new file: it lies in the resources, laid out for people.
     *
     * @param name for example "word/styles.xml"
     */
    static String resource(String name) throws IOException {
        try (InputStream in = Xml.class.getResourceAsStream("/office/" + name)) {
            if (in == null) throw new IOException("the program has no part " + name);
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            String root = text.substring(text.indexOf("?>") + 2).strip();
            return BETWEEN_TAGS.matcher(root).replaceAll("><");
        }
    }

    /** The whole part of a file from its root element. */
    static byte[] bytes(String root) {
        return (DECLARATION + root).getBytes(StandardCharsets.UTF_8);
    }

    static byte[] bytes(Document document) throws IOException {
        try {
            document.setXmlStandalone(true);
            Transformer t = TransformerFactory.newDefaultInstance().newTransformer();
            t.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            t.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.writeBytes(DECLARATION.getBytes(StandardCharsets.UTF_8));
            t.transform(new DOMSource(document), new StreamResult(out));
            return out.toByteArray();
        } catch (TransformerException e) {
            throw new IOException(e);
        }
    }

    static Document parse(byte[] part) throws IOException {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newDefaultInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            return f.newDocumentBuilder().parse(new ByteArrayInputStream(part));
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("the file is damaged: " + e.getMessage(), e);
        }
    }

    /** A text for an element or an attribute; characters XML does not allow are dropped. */
    static String escape(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        s.codePoints()
                .forEach(c -> {
                    switch (c) {
                        case '&' -> b.append("&amp;");
                        case '<' -> b.append("&lt;");
                        case '>' -> b.append("&gt;");
                        case '"' -> b.append("&quot;");
                        default -> {
                            if (isAllowed(c)) b.appendCodePoint(c);
                        }
                    }
                });
        return b.toString();
    }

    private static boolean isAllowed(int c) {
        if (c == '\t' || c == '\n') return true;
        boolean halfOfPair = c >= 0xD800 && c <= 0xDFFF;
        return c >= 0x20 && c != 0xFFFE && c != 0xFFFF && !halfOfPair;
    }

    // -------------------------------------------------------------- search --

    static List<Element> all(Document document, String namespace, String name) {
        NodeList found = document.getElementsByTagNameNS(namespace, name);
        List<Element> out = new ArrayList<>();
        for (int i = 0; i < found.getLength(); i++) out.add((Element) found.item(i));
        return out;
    }

    static List<Element> children(Node parent, String namespace, String name) {
        List<Element> out = new ArrayList<>();
        for (Node c = parent.getFirstChild(); c != null; c = c.getNextSibling())
            if (is(c, namespace, name)) out.add((Element) c);
        return out;
    }

    static Element first(Node parent, String namespace, String name) {
        for (Node c = parent.getFirstChild(); c != null; c = c.getNextSibling())
            if (is(c, namespace, name)) return (Element) c;
        return null;
    }

    static boolean is(Node node, String namespace, String name) {
        return node.getNodeType() == Node.ELEMENT_NODE
                && name.equals(node.getLocalName())
                && namespace.equals(node.getNamespaceURI());
    }

    static void remove(Node node) {
        node.getParentNode().removeChild(node);
    }

    /** A new element of the same namespace and with the same prefix as {@code like}. */
    static Element create(Element like, String name) {
        String prefix = like.getPrefix() == null ? "" : like.getPrefix() + ":";
        return like.getOwnerDocument().createElementNS(like.getNamespaceURI(), prefix + name);
    }
}
