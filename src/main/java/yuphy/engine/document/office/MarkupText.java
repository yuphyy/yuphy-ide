// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.io.IOException;
import java.util.zip.ZipFile;

import javax.xml.stream.XMLStreamReader;

/**
 * Text of a Word or PowerPoint part: one paragraph per line, cells of a table separated by " | ".
 */
final class MarkupText extends XmlScanner {
    private final StringBuilder out = new StringBuilder();
    private boolean letters;
    private final OfficeExcerpt excerpt;

    MarkupText(OfficeExcerpt excerpt) {
        this.excerpt = excerpt;
    }

    private int runs, cells;

    /** Depth inside the second copy of a text box, which is there for old programs. */
    private int copy;

    static String of(ZipFile zip, String part) throws IOException {
        MarkupText text = new MarkupText(null);
        text.scan(zip, part);
        return text.out.toString();
    }

    @Override
    void begin(String name, XMLStreamReader element) throws IOException {
        if (copy > 0
                || name.equals("Fallback")
                || excerpt != null && !excerpt.begin(name, element)) {
            copy++;
            return;
        }
        switch (name) {
            case "t" -> letters = true;
            case "r" -> runs++;
            case "tab" -> {
                if (runs > 0) out.append('\t');
            }
            case "br", "cr" -> out.append('\n');
            case "tc" -> cells++;
            default -> {}
        }
    }

    @Override
    void end(String name) throws IOException {
        if (copy > 0) {
            copy--;
            return;
        }
        if (excerpt != null) {
            excerpt.end(name, out);
            if (name.equals("p") || name.equals("tc") || name.equals("tr")) return;
        }
        switch (name) {
            case "t" -> letters = false;
            case "r" -> runs--;
            case "p" -> out.append(cells > 0 ? ' ' : '\n');
            case "tc" -> {
                cells--;
                out.append(" | ");
            }
            case "tr" -> out.append('\n');
            default -> {}
        }
    }

    @Override
    void characters(XMLStreamReader reader) throws IOException {
        if (letters)
            out.append(reader.getTextCharacters(), reader.getTextStart(), reader.getTextLength());
        if (excerpt != null && out.length() > 65536) throw new IOException();
    }

    @Override
    boolean enough() {
        return excerpt == null && out.length() > OfficeText.MAX_TEXT;
    }
}
