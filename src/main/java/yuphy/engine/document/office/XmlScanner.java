// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/** Goes through a part of an Office file once, without keeping it in memory. */
abstract class XmlScanner {
    /**
     * @param element gives the attributes
     */
    abstract void begin(String name, XMLStreamReader element) throws IOException;

    void end(String name) throws IOException {}

    void text(String letters) throws IOException {}

    void characters(XMLStreamReader reader) throws IOException {
        text(reader.getText());
    }

    /** Nothing more is needed. */
    boolean enough() {
        return false;
    }

    /** Does nothing when there is no such part. */
    final void scan(ZipFile zip, String part) throws IOException {
        ZipEntry entry = zip.getEntry(part);
        if (entry == null) {
            if (zip instanceof OfficeArchive) throw new IOException();
            return;
        }
        try (InputStream in = zip.getInputStream(entry)) {
            XMLStreamReader r = reader(in, zip instanceof OfficeArchive);
            try {
                while (r.hasNext() && !enough()) take(r, r.next());
            } finally {
                r.close();
            }
        } catch (XMLStreamException e) {
            throw new IOException("could not read the document: " + e.getMessage(), e);
        }
    }

    private void take(XMLStreamReader r, int event) throws IOException {
        switch (event) {
            case XMLStreamConstants.DTD, XMLStreamConstants.ENTITY_REFERENCE ->
                    throw new IOException("Unsupported XML");
            case XMLStreamConstants.START_ELEMENT -> begin(r.getLocalName(), r);
            case XMLStreamConstants.END_ELEMENT -> end(r.getLocalName());
            case XMLStreamConstants.CHARACTERS,
                    XMLStreamConstants.SPACE,
                    XMLStreamConstants.CDATA ->
                    characters(r);
            default -> {}
        }
    }

    private static XMLStreamReader reader(InputStream in, boolean bounded)
            throws XMLStreamException {
        XMLInputFactory f = XMLInputFactory.newDefaultFactory();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        if (bounded) {
            f.setProperty("jdk.xml.maxElementDepth", "128");
            f.setProperty("jdk.xml.elementAttributeLimit", "128");
            f.setProperty("jdk.xml.maxXMLNameLimit", "512");
        }
        return f.createXMLStreamReader(in);
    }
}
