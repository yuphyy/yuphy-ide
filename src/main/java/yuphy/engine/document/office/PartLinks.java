// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipFile;

import javax.xml.stream.XMLStreamReader;

/** Which other parts of a file a part refers to. */
final class PartLinks {
    private final Map<String, String> names = new LinkedHashMap<>();

    static PartLinks of(ZipFile zip, String part) throws IOException {
        PartLinks links = new PartLinks();
        new XmlScanner() {
            @Override
            void begin(String name, XMLStreamReader e) {
                if (!name.equals("Relationship")
                        || "External".equals(e.getAttributeValue(null, "TargetMode"))) return;
                String target = String.valueOf(e.getAttributeValue(null, "Target"));
                links.names.put(e.getAttributeValue(null, "Id"), OfficeFile.resolve(part, target));
            }
        }.scan(zip, OfficeFile.relationsOf(part));
        return links;
    }

    /** The full name of the part an element refers to with its "r:id"; null when there is none. */
    String target(XMLStreamReader element) {
        return names.get(element.getAttributeValue(Xml.RELATIONSHIPS, "id"));
    }

    Collection<String> all() {
        return names.values();
    }

    String target(String id) {
        return names.get(id);
    }
}
