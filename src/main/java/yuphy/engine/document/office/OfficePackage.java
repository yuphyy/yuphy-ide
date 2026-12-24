// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipFile;

import javax.xml.stream.XMLStreamReader;

/** Keep active content and remote resources out of automatic external previews. */
public final class OfficePackage {
    private static final long MAX_EXPANDED = 150_000_000;
    private static final int MAX_PARTS = 10_000;

    private OfficePackage() {}

    public static boolean canPreview(Path file, String extension) throws IOException {
        String main =
                switch (extension) {
                    case "docx", "docm" -> "word/document.xml";
                    case "pptx", "pptm" -> "ppt/presentation.xml";
                    case "xlsx", "xlsm" -> "xl/workbook.xml";
                    case "odt", "odp", "ods" -> "content.xml";
                    default -> null;
                };
        if (main == null) return false;
        try (var zip = new ZipFile(file.toFile())) {
            if (zip.size() > MAX_PARTS || zip.getEntry(main) == null) return false;
            var names = new HashSet<String>();
            long left = MAX_EXPANDED;
            for (var entry : java.util.Collections.list(zip.entries())) {
                if (entry.getSize() < 0 || entry.getSize() > left) return false;
                left -= entry.getSize();
                String name = entry.getName().toLowerCase(Locale.ROOT);
                if (!names.add(name) || blocked(name)) return false;
                if (name.endsWith(".rels") || name.endsWith(".xml")) {
                    var check = new Resources();
                    check.scan(zip, entry.getName());
                    if (check.unsafe) return false;
                }
            }
            return true;
        }
    }

    private static boolean blocked(String name) {
        return name.contains("vbaproject")
                || name.contains("/activex/")
                || name.contains("/embeddings/")
                || name.contains("/externallinks/")
                || name.contains("/macrosheets/")
                || name.startsWith("basic/")
                || name.startsWith("scripts/")
                || name.endsWith("connections.xml")
                || name.contains("../")
                || name.contains("\\")
                || name.startsWith("/");
    }

    private static final class Resources extends XmlScanner {
        private static final Set<String> ACTIVE =
                Set.of(
                        "oleObject",
                        "externalData",
                        "attachedTemplate",
                        "ddeLink",
                        "ddeSource",
                        "altChunk",
                        "event-listener",
                        "script",
                        "object-ole");
        private boolean unsafe;
        private final StringBuilder field = new StringBuilder();
        private boolean instruction;

        @Override
        void begin(String name, XMLStreamReader element) {
            if (ACTIVE.contains(name)) unsafe = true;
            if (name.equals("Relationship")
                    && "External".equalsIgnoreCase(element.getAttributeValue(null, "TargetMode"))) {
                String type = element.getAttributeValue(null, "Type");
                if (type == null || !type.endsWith("/hyperlink")) unsafe = true;
            }
            instruction =
                    name.equals("instrText") || name.equals("f") || name.equals("delInstrText");
            for (int index = 0; index < element.getAttributeCount(); index++) {
                String key = element.getAttributeLocalName(index);
                String value = element.getAttributeValue(index);
                if (key.equals("href")
                        && !name.equals("a")
                        && (value.contains(":") || value.startsWith("/") || value.contains("../")))
                    unsafe = true;
                if (key.equals("instr") || key.equals("formula")) check(value);
                if (key.equals("ContentType")
                        && value.toLowerCase(Locale.ROOT).contains("vbaproject")) unsafe = true;
            }
        }

        @Override
        void text(String value) {
            if (instruction) field.append(value);
        }

        @Override
        void end(String name) {
            instruction = false;
            // Word can split the instruction across many runs within the same paragraph.
            if ((name.equals("p") || name.equals("f")) && !field.isEmpty()) {
                check(field.toString());
                field.setLength(0);
            }
        }

        private void check(String value) {
            String upper = value.toUpperCase(Locale.ROOT);
            if (upper.contains("DDE")
                    || upper.contains("INCLUDETEXT")
                    || upper.contains("INCLUDEPICTURE")
                    || upper.contains("WEBSERVICE")
                    || upper.contains("RTD(")
                    || upper.contains("://")
                    || upper.stripLeading().startsWith("LINK ")) unsafe = true;
        }

        @Override
        boolean enough() {
            return unsafe;
        }
    }
}
